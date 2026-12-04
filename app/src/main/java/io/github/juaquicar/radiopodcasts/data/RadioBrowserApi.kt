package io.github.juaquicar.radiopodcasts.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

const val USER_AGENT = "JQRadioPodcasts/0.2 (Android; open source)"

/**
 * Client for the community Radio Browser directory (https://www.radio-browser.info).
 * No API key. Data is public domain (PDDL 1.0).
 */
class RadioBrowserApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    @Volatile
    private var server: String? = null

    @Serializable
    private data class ServerDto(val name: String = "")

    @Serializable
    private data class StationDto(
        val stationuuid: String,
        val name: String = "",
        val url: String = "",
        @SerialName("url_resolved") val urlResolved: String = "",
        val favicon: String = "",
        val tags: String = "",
        val country: String = "",
        val countrycode: String = "",
        val state: String = "",
        val codec: String = "",
        val bitrate: Int = 0,
        @SerialName("geo_lat") val geoLat: Double? = null,
        @SerialName("geo_long") val geoLong: Double? = null,
    )

    @Serializable
    private data class CountryDto(
        val name: String = "",
        @SerialName("iso_3166_1") val code: String = "",
        val stationcount: Int = 0,
    )

    @Serializable
    private data class StateDto(val name: String = "", val stationcount: Int = 0)

    suspend fun search(
        name: String = "",
        countryCode: String = "",
        state: String = "",
        tag: String = "",
        limit: Int = 100,
    ): List<Station> {
        val body = get("json/stations/search") {
            if (name.isNotBlank()) addQueryParameter("name", name.trim())
            if (countryCode.isNotBlank()) addQueryParameter("countrycode", countryCode)
            if (state.isNotBlank()) addQueryParameter("state", state)
            if (tag.isNotBlank()) addQueryParameter("tag", tag)
            addQueryParameter("order", "clickcount")
            addQueryParameter("reverse", "true")
            addQueryParameter("hidebroken", "true")
            addQueryParameter("limit", limit.toString())
        }
        return stations(body)
            // The directory holds duplicates of popular stations: keep the most listened one.
            .distinctBy { it.name.lowercase() }
            .toList()
    }

    /**
     * Stations that have coordinates, most listened first. With [lat]/[lon]/[radiusMeters] only
     * those around that point are returned; without them, the most listened in the world.
     */
    suspend fun searchGeo(
        lat: Double? = null,
        lon: Double? = null,
        radiusMeters: Int? = null,
        limit: Int,
    ): List<Station> {
        val body = get("json/stations/search") {
            addQueryParameter("has_geo_info", "true")
            if (lat != null && lon != null && radiusMeters != null) {
                addQueryParameter("geo_lat", lat.toString())
                addQueryParameter("geo_long", lon.toString())
                addQueryParameter("geo_distance", radiusMeters.toString())
            }
            addQueryParameter("order", "clickcount")
            addQueryParameter("reverse", "true")
            addQueryParameter("hidebroken", "true")
            addQueryParameter("limit", limit.toString())
        }
        return stations(body)
            .filter { it.lat != null && it.lon != null && !(it.lat == 0.0 && it.lon == 0.0) }
            // Here the same name in two places is two different stations.
            .distinctBy { Triple(it.name.lowercase(), it.lat, it.lon) }
            .toList()
    }

    private fun stations(body: String): Sequence<Station> =
        json.decodeFromString<List<StationDto>>(body)
            .asSequence()
            .map {
                Station(
                    uuid = it.stationuuid,
                    name = it.name.trim(),
                    url = it.urlResolved.ifBlank { it.url }.trim(),
                    favicon = it.favicon.trim(),
                    country = it.country,
                    countryCode = it.countrycode,
                    state = it.state.trim(),
                    tags = it.tags,
                    codec = it.codec,
                    bitrate = it.bitrate,
                    lat = it.geoLat,
                    lon = it.geoLong,
                )
            }
            .filter { it.name.isNotBlank() && it.url.startsWith("http") }

    suspend fun countries(): List<Country> {
        val body = get("json/countries") {
            addQueryParameter("order", "stationcount")
            addQueryParameter("reverse", "true")
            addQueryParameter("hidebroken", "true")
        }
        return json.decodeFromString<List<CountryDto>>(body)
            .filter { it.code.length == 2 && it.stationcount > 0 }
            .map { Country(it.code.uppercase(), it.name, it.stationcount) }
    }

    /** Regions of a country, most stations first. [countryEnglishName] as returned by [countries]. */
    suspend fun states(countryEnglishName: String): List<String> {
        val body = get("json/states", pathSegments = listOf(countryEnglishName, "")) {
            addQueryParameter("order", "stationcount")
            addQueryParameter("reverse", "true")
            addQueryParameter("hidebroken", "true")
        }
        return json.decodeFromString<List<StateDto>>(body)
            .filter { it.name.isNotBlank() && it.stationcount > 1 }
            .map { it.name }
    }

    /** Tells the directory a station was played; this is what keeps its popularity ranking alive. */
    suspend fun click(uuid: String) {
        runCatching { get("json/url", pathSegments = listOf(uuid)) {} }
    }

    private suspend fun get(
        path: String,
        pathSegments: List<String> = emptyList(),
        params: HttpUrl.Builder.() -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val url = "https://${pickServer()}/$path".toHttpUrl().newBuilder()
            .apply { pathSegments.forEach { addPathSegment(it) } }
            .apply(params)
            .build()
        try {
            fetch(url)
        } catch (e: IOException) {
            server = null // pick another mirror next time
            throw e
        }
    }

    private fun fetch(url: HttpUrl): String {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return response.body?.string() ?: throw IOException("Empty response")
        }
    }

    /** Radio Browser asks clients to discover its mirrors instead of hard-coding one. */
    private fun pickServer(): String {
        server?.let { return it }
        val discovered = runCatching {
            json.decodeFromString<List<ServerDto>>(
                fetch("https://all.api.radio-browser.info/json/servers".toHttpUrl()),
            ).map { it.name }.filter { it.isNotBlank() }.distinct()
        }.getOrDefault(emptyList())
        return (discovered.randomOrNull() ?: FALLBACK_SERVER).also { server = it }
    }

    private companion object {
        const val FALLBACK_SERVER = "de1.api.radio-browser.info"
    }
}
