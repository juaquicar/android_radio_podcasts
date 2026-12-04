package io.github.juaquicar.radiopodcasts.data

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

class ParsedFeed(
    val title: String,
    val author: String,
    val artwork: String,
    val description: String,
    val episodes: List<Episode>,
)

/**
 * Podcast sources, none of which needs a key or an account:
 * the iTunes directory to find shows, and each show's own RSS feed for its episodes.
 */
class PodcastApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Serializable
    private data class SearchDto(val results: List<ResultDto> = emptyList())

    @Serializable
    private data class ResultDto(
        val collectionId: Long = 0,
        val collectionName: String = "",
        val artistName: String = "",
        val feedUrl: String = "",
        val artworkUrl600: String = "",
        val artworkUrl100: String = "",
    )

    suspend fun search(term: String): List<PodcastSummary> = withContext(Dispatchers.IO) {
        val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("media", "podcast")
            .addQueryParameter("term", term.trim())
            .addQueryParameter("country", "ES")
            .addQueryParameter("limit", "40")
            .build().toString()
        summaries(get(url) { it.string() })
    }

    /** Most popular shows in Spain right now, overall or within one Apple genre ([genreId]). */
    suspend fun top(genreId: Int? = null): List<PodcastSummary> = withContext(Dispatchers.IO) {
        val genre = if (genreId != null) "/genre=$genreId" else ""
        val chart = get("https://itunes.apple.com/es/rss/toppodcasts/limit=40$genre/json") { it.string() }
        val entries = json.parseToJsonElement(chart).jsonObject["feed"]?.jsonObject?.get("entry")
        // A chart with a single show comes as an object instead of a list.
        val list = when (entries) {
            is JsonArray -> entries.toList()
            is JsonObject -> listOf(entries)
            else -> emptyList()
        }
        val ids = list.mapNotNull { entry ->
            runCatching {
                entry.jsonObject.getValue("id").jsonObject.getValue("attributes").jsonObject
                    .getValue("im:id").jsonPrimitive.content
            }.getOrNull()
        }
        if (ids.isEmpty()) return@withContext emptyList()
        // The chart has no feed addresses: one lookup resolves them all.
        val lookup = get("https://itunes.apple.com/lookup?entity=podcast&id=" + ids.joinToString(",")) { it.string() }
        val order = ids.withIndex().associate { (index, id) -> id to index }
        json.decodeFromString<SearchDto>(lookup).results
            .sortedBy { order[it.collectionId.toString()] ?: Int.MAX_VALUE }
            .let(::summaries)
    }

    private fun summaries(body: String): List<PodcastSummary> =
        summaries(json.decodeFromString<SearchDto>(body).results)

    private fun summaries(results: List<ResultDto>): List<PodcastSummary> =
        results
            .filter { it.feedUrl.startsWith("http") && it.collectionName.isNotBlank() }
            .map {
                PodcastSummary(
                    feedUrl = it.feedUrl,
                    title = it.collectionName.trim(),
                    author = it.artistName.trim(),
                    artwork = it.artworkUrl600.ifBlank { it.artworkUrl100 },
                )
            }
            .distinctBy { it.feedUrl }

    suspend fun fetchFeed(feedUrl: String): ParsedFeed = withContext(Dispatchers.IO) {
        get(feedUrl) { body -> body.byteStream().use { parseFeed(feedUrl, it) } }
    }

    private fun <T> get(url: String, read: (okhttp3.ResponseBody) -> T): T {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return read(response.body ?: throw IOException("Empty response"))
        }
    }

    private class Item {
        var title = ""
        var guid = ""
        var audio = ""
        var image = ""
        var description = ""
        var published = 0L
        var duration = 0L
    }

    private fun parseFeed(feedUrl: String, input: InputStream): ParsedFeed {
        val parser = Xml.newPullParser()
        parser.setInput(input, null)
        var title = ""
        var author = ""
        var image = ""
        var description = ""
        val items = ArrayList<Item>()
        var item: Item? = null
        var inImage = false

        var event = parser.eventType
        loop@ while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val name = parser.name.lowercase(Locale.ROOT)
                val current = item
                when {
                    name == "item" -> item = Item()
                    name == "itunes:image" -> {
                        val href = parser.getAttributeValue(null, "href").orEmpty()
                        if (current != null) current.image = href else if (image.isEmpty()) image = href
                    }
                    // RSS <image><url>…</url><title>…</title></image>
                    inImage -> if (name == "url" && image.isEmpty()) image = parser.readText()
                    name == "image" && current == null -> inImage = true
                    current != null -> when (name) {
                        "title" -> current.title = parser.readText()
                        "guid" -> current.guid = parser.readText()
                        "pubdate" -> current.published = parseDate(parser.readText())
                        "itunes:duration" -> current.duration = parseDuration(parser.readText())
                        "description" -> current.description = parser.readText()
                        "itunes:summary" -> if (current.description.isEmpty()) current.description = parser.readText()
                        "enclosure" -> {
                            val type = parser.getAttributeValue(null, "type").orEmpty()
                            val url = parser.getAttributeValue(null, "url").orEmpty()
                            if (current.audio.isEmpty() && url.startsWith("http") && !type.startsWith("image")) {
                                current.audio = url
                            }
                        }
                    }
                    else -> when (name) {
                        "title" -> if (title.isEmpty()) title = parser.readText()
                        "itunes:author" -> if (author.isEmpty()) author = parser.readText()
                        "description" -> if (description.isEmpty()) description = parser.readText()
                        "itunes:summary" -> if (description.isEmpty()) description = parser.readText()
                    }
                }
            } else if (event == XmlPullParser.END_TAG) {
                when (parser.name.lowercase(Locale.ROOT)) {
                    "image" -> inImage = false
                    "item" -> {
                        item?.takeIf { it.audio.isNotEmpty() && it.title.isNotEmpty() }?.let(items::add)
                        item = null
                        if (items.size >= MAX_EPISODES) break@loop
                    }
                }
            }
            event = parser.next()
        }
        if (title.isBlank()) throw IOException("Not a podcast feed")

        val episodes = items.map {
            Episode(
                id = sha1(feedUrl + "|" + it.guid.ifBlank { it.audio }),
                feedUrl = feedUrl,
                podcastTitle = title,
                title = it.title,
                description = plainText(it.description).take(1500),
                audioUrl = it.audio,
                artwork = it.image.ifBlank { image },
                publishedAt = it.published,
                durationMs = it.duration,
            )
        }.distinctBy { it.id }
        return ParsedFeed(title, author, image, plainText(description).take(2000), episodes)
    }

    /** Text of the current element, tolerating unexpected child elements. Ends on its end tag. */
    private fun XmlPullParser.readText(): String {
        val text = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (next()) {
                XmlPullParser.TEXT -> text.append(getText())
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return text.toString().trim()
    }

    private fun parseDate(text: String): Long {
        for (pattern in DATE_PATTERNS) {
            runCatching { SimpleDateFormat(pattern, Locale.US).parse(text)?.time }.getOrNull()?.let { return it }
        }
        return 0L
    }

    /** "3723", "62:03" or "1:02:03" → milliseconds. */
    private fun parseDuration(text: String): Long {
        val parts = text.trim().split(':').map { it.trim().toDoubleOrNull() ?: return 0L }
        val seconds = parts.fold(0.0) { total, part -> total * 60 + part }
        return (seconds * 1000).toLong()
    }

    private fun plainText(html: String): String =
        html.replace(Regex("(?i)<br\\s*/?>|</p>"), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"")
            .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n\\s*\\n+"), "\n")
            .trim()

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }.take(24)

    private companion object {
        /** Long-running shows have thousands of episodes; the newest ones are what matters. */
        const val MAX_EPISODES = 300
        val DATE_PATTERNS = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm Z",
            "dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
        )
    }
}
