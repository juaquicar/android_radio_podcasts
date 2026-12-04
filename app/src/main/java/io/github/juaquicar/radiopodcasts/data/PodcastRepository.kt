package io.github.juaquicar.radiopodcasts.data

import kotlinx.coroutines.flow.Flow

class PodcastRepository(private val dao: PodcastDao, private val api: PodcastApi) {

    val subscriptions: Flow<List<Subscription>> = dao.observeSubscriptions()
    val inProgress: Flow<List<Episode>> = dao.observeInProgress()

    fun podcast(feedUrl: String): Flow<Podcast?> = dao.observePodcast(feedUrl)
    fun episodes(feedUrl: String): Flow<List<Episode>> = dao.observeEpisodes(feedUrl)

    suspend fun subscriptionsNow(): List<Podcast> = dao.subscriptions()
    suspend fun inProgressNow(): List<Episode> = dao.inProgress()
    suspend fun episodesNow(feedUrl: String): List<Episode> = dao.episodes(feedUrl)
    suspend fun episode(id: String): Episode? = dao.episode(id)

    /**
     * The directory matches words literally, so "terapia de pareja" misses "Terapia de Parejas".
     * When a search brings little back, close variants are tried too: singular/plural of the last
     * word and the query without filler words such as "podcast" or "ivoox".
     */
    suspend fun search(term: String): List<PodcastSummary> {
        // Filler words are dropped up front: "… ivoox" otherwise matches unrelated shows.
        val typed = term.trim().split(Regex("\\s+"))
        val query = typed.filter { it.lowercase() !in FILLER_WORDS }.ifEmpty { typed }.joinToString(" ")
        val found = LinkedHashMap<String, PodcastSummary>()
        api.search(query).forEach { found.putIfAbsent(it.feedUrl, it) }
        if (found.size < FEW_RESULTS) {
            for (variant in variants(query)) {
                runCatching { api.search(variant) }.getOrDefault(emptyList())
                    .forEach { found.putIfAbsent(it.feedUrl, it) }
            }
        }
        // Shows whose title holds every word of the query go first.
        val words = stems(query)
        return found.values.sortedByDescending { summary ->
            val title = stems(summary.title + " " + summary.author)
            words.count { it in title }
        }
    }

    private fun variants(query: String): List<String> {
        val words = query.split(' ')
        val cleaned = words.filter { it.lowercase() !in FILLER_WORDS }
        val base = cleaned.ifEmpty { words }
        val last = base.last()
        val toggled = if (last.endsWith("s", ignoreCase = true)) last.dropLast(1) else last + "s"
        return listOf(
            base.joinToString(" "),
            (base.dropLast(1) + toggled).joinToString(" "),
        ).filter { it.isNotBlank() && !it.equals(query, ignoreCase = true) }.distinct()
    }

    /** Words reduced for comparison: lower case, no accents, no plural "s", no filler. */
    private fun stems(text: String): Set<String> =
        java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length > 2 && it !in FILLER_WORDS }
            .map { it.removeSuffix("s") }
            .toSet()
    suspend fun top(genreId: Int? = null): List<PodcastSummary> = api.top(genreId)

    /** Shows what the directory already told us while the feed is being downloaded. */
    suspend fun remember(summary: PodcastSummary) {
        if (dao.podcast(summary.feedUrl) == null) {
            dao.upsertPodcast(Podcast(summary.feedUrl, summary.title, summary.author, summary.artwork, "", null, 0))
        }
    }

    /** Downloads the feed and merges it in, keeping the listening state of known episodes. */
    suspend fun refresh(feedUrl: String) {
        val feed = api.fetchFeed(feedUrl)
        val known = dao.podcast(feedUrl)
        dao.upsertPodcast(
            Podcast(
                feedUrl = feedUrl,
                title = feed.title,
                author = feed.author.ifBlank { known?.author.orEmpty() },
                artwork = feed.artwork.ifBlank { known?.artwork.orEmpty() },
                description = feed.description,
                subscribedAt = known?.subscribedAt,
                refreshedAt = System.currentTimeMillis(),
            ),
        )
        val state = dao.episodes(feedUrl).associateBy { it.id }
        dao.upsertEpisodes(
            feed.episodes.map { fresh ->
                val old = state[fresh.id] ?: return@map fresh
                fresh.copy(
                    positionMs = old.positionMs,
                    played = old.played,
                    lastPlayedAt = old.lastPlayedAt,
                    durationMs = if (fresh.durationMs > 0) fresh.durationMs else old.durationMs,
                )
            },
        )
    }

    /** Refreshes followed podcasts that have not been checked for [olderThanMs]. */
    suspend fun refreshSubscriptions(olderThanMs: Long = 60 * 60 * 1000L) {
        val limit = System.currentTimeMillis() - olderThanMs
        dao.subscriptions().filter { it.refreshedAt < limit }.forEach { runCatching { refresh(it.feedUrl) } }
    }

    suspend fun setSubscribed(feedUrl: String, subscribed: Boolean) =
        dao.setSubscribed(feedUrl, if (subscribed) System.currentTimeMillis() else null)

    suspend fun setPlayed(id: String, played: Boolean) = dao.setPlayed(id, played)

    /** Called by the player. An episode left within its last seconds counts as finished. */
    suspend fun saveProgress(id: String, positionMs: Long, durationMs: Long) {
        if (durationMs > 0 && durationMs - positionMs < FINISHED_MARGIN_MS) {
            dao.setPlayed(id, true)
        } else if (positionMs > 0) {
            dao.saveProgress(id, positionMs, durationMs, System.currentTimeMillis())
        }
    }

    private companion object {
        const val FINISHED_MARGIN_MS = 20_000L
        const val FEW_RESULTS = 8
        val FILLER_WORDS = setOf("podcast", "podcasts", "ivoox", "spotify", "programa")
    }
}
