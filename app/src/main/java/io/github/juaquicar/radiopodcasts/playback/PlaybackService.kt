package io.github.juaquicar.radiopodcasts.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.juaquicar.radiopodcasts.RadioApp
import io.github.juaquicar.radiopodcasts.data.Episode
import io.github.juaquicar.radiopodcasts.data.PodcastRepository
import io.github.juaquicar.radiopodcasts.data.RadioRepository
import io.github.juaquicar.radiopodcasts.data.Station
import io.github.juaquicar.radiopodcasts.data.USER_AGENT
import io.github.juaquicar.radiopodcasts.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch

/**
 * The single playback engine of the app. The phone UI, the notification, headsets and
 * Android Auto all talk to this service, so what is playing is the same everywhere.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var repository: RadioRepository
    private lateinit var podcasts: PodcastRepository
    private var progressTicker: Job? = null
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaLibrarySession

    override fun onCreate() {
        super.onCreate()
        repository = (application as RadioApp).repository
        podcasts = (application as RadioApp).podcasts

        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http)))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(30_000)
            .build()

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val id = mediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: return
                if (id.isEpisodeId()) return
                player.setPlaybackSpeed(1f) // speed is a podcast setting; live radio is always 1x
                scope.launch { runCatching { repository.markPlayed(id) } }
            }

            // Podcast progress: saved every few seconds while playing, and at every stop or change.
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                progressTicker?.cancel()
                if (isPlaying) {
                    progressTicker = scope.launch {
                        while (isActive) {
                            delay(PROGRESS_INTERVAL_MS)
                            saveCurrentProgress()
                        }
                    }
                } else {
                    saveCurrentProgress()
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                val oldId = oldPosition.mediaItem?.mediaId ?: return
                if (oldId != newPosition.mediaItem?.mediaId) saveProgress(oldId, oldPosition.positionMs, 0)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState != Player.STATE_ENDED) return
                val id = player.currentMediaItem?.mediaId?.takeIf { it.isEpisodeId() } ?: return
                scope.launch { podcasts.setPlayed(id.removePrefix(EPISODE_PREFIX), true) }
            }
        })

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(openApp)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = session

    private fun saveCurrentProgress() {
        val id = player.currentMediaItem?.mediaId ?: return
        if (player.playbackState == Player.STATE_ENDED) return
        saveProgress(id, player.currentPosition, player.duration.takeIf { it != C.TIME_UNSET } ?: 0)
    }

    private fun saveProgress(mediaId: String, positionMs: Long, durationMs: Long) {
        if (!mediaId.isEpisodeId()) return
        scope.launch { podcasts.saveProgress(mediaId.removePrefix(EPISODE_PREFIX), positionMs, durationMs) }
    }

    override fun onDestroy() {
        saveCurrentProgress()
        session.release()
        player.release()
        scope.cancel()
        super.onDestroy()
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(folderItem(ROOT, "Radio"), params))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            try {
                val items = when {
                    parentId == ROOT -> listOf(
                        folderItem(FAVORITES, "Favoritas"),
                        folderItem(SPAIN, "España"),
                        folderItem(CONTINUE, "Escuchando", MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS),
                        folderItem(PODCASTS, "Podcasts", MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS),
                    )
                    parentId == FAVORITES -> repository.favoritesNow().map(Station::toMediaItem)
                    parentId == RECENTS -> repository.recents().map(Station::toMediaItem)
                    parentId == SPAIN -> repository.topSpain().map(Station::toMediaItem)
                    parentId == CONTINUE -> podcasts.inProgressNow().map(Episode::toMediaItem)
                    parentId == PODCASTS -> podcasts.subscriptionsNow().map {
                        folderItem(PODCAST_PREFIX + it.feedUrl, it.title, MediaMetadata.MEDIA_TYPE_PODCAST, it.artwork)
                    }
                    parentId.startsWith(PODCAST_PREFIX) ->
                        podcasts.episodesNow(parentId.removePrefix(PODCAST_PREFIX))
                            // Unheard first, in the order the feed publishes them (newest on top).
                            .sortedBy { it.played }
                            .take(50)
                            .map(Episode::toMediaItem)
                    else -> emptyList()
                }
                LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
            } catch (e: Exception) {
                LibraryResult.ofError(SessionError.ERROR_IO)
            }
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
            val item = if (mediaId.isEpisodeId()) {
                podcasts.episode(mediaId.removePrefix(EPISODE_PREFIX))?.toMediaItem()
            } else {
                repository.station(mediaId)?.toMediaItem()
            }
            item?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> {
            scope.launch {
                val count = runCatching { searchStations(query).size }.getOrDefault(0)
                session.notifySearchResultChanged(browser, query, count, params)
            }
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            try {
                val items = searchStations(query).map(Station::toMediaItem)
                LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
            } catch (e: Exception) {
                LibraryResult.ofError(SessionError.ERROR_IO)
            }
        }

        /**
         * Controllers only send media ids (or a voice query), never stream URLs:
         * the playable items are rebuilt here from the local station cache.
         */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = scope.future {
            resolve(mediaItems).toMutableList()
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            // A single favourite (e.g. picked in Android Auto) becomes the whole favourites dial,
            // so "next" and "previous" on the steering wheel move between presets.
            val single = mediaItems.singleOrNull()?.mediaId
            if (single != null && single.isEpisodeId()) {
                // Episodes always resume where they were left, whoever asks for them.
                val episode = podcasts.episode(single.removePrefix(EPISODE_PREFIX))
                if (episode != null) {
                    return@future MediaSession.MediaItemsWithStartPosition(
                        listOf(episode.toMediaItem()), 0, if (episode.played) 0 else episode.positionMs,
                    )
                }
            }
            if (single != null) {
                val favorites = repository.favoritesNow()
                val index = favorites.indexOfFirst { it.uuid == single }
                if (index >= 0 && favorites.size > 1) {
                    return@future MediaSession.MediaItemsWithStartPosition(
                        favorites.map(Station::toMediaItem), index, C.TIME_UNSET,
                    )
                }
            }
            MediaSession.MediaItemsWithStartPosition(resolve(mediaItems), startIndex, startPositionMs)
        }

        private suspend fun resolve(mediaItems: List<MediaItem>): List<MediaItem> {
            val query = mediaItems.firstOrNull()?.requestMetadata?.searchQuery
            if (query != null && mediaItems.all { it.mediaId.isBlank() }) {
                // Voice: "play <something>". An empty query means "just play something".
                val found = runCatching { searchStations(query) }.getOrDefault(emptyList())
                    .ifEmpty { repository.favoritesNow() }
                    .ifEmpty { runCatching { repository.topSpain(20) }.getOrDefault(emptyList()) }
                return found.map(Station::toMediaItem)
            }
            return mediaItems.mapNotNull { item ->
                val id = item.mediaId
                val resolved = if (id.isEpisodeId()) {
                    podcasts.episode(id.removePrefix(EPISODE_PREFIX))?.toMediaItem()
                } else {
                    repository.station(id)?.toMediaItem()
                }
                resolved ?: item.takeIf { it.localConfiguration != null }
            }
        }

        /** Spanish stations first, then the rest of the world. */
        private suspend fun searchStations(query: String): List<Station> {
            if (query.isBlank()) return repository.favoritesNow()
            val spain = repository.search(name = query, countryCode = "ES", limit = 20)
            val world = if (spain.size < 5) repository.search(name = query, limit = 20) else emptyList()
            return (spain + world).distinctBy { it.uuid }
        }
    }

    private companion object {
        const val ROOT = "root"
        const val FAVORITES = "favorites"
        const val RECENTS = "recents"
        const val SPAIN = "spain"
        const val CONTINUE = "continue"
        const val PODCASTS = "podcasts"
        const val PROGRESS_INTERVAL_MS = 5_000L
    }
}
