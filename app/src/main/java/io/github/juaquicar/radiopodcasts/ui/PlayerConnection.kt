package io.github.juaquicar.radiopodcasts.ui

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import io.github.juaquicar.radiopodcasts.data.Episode
import io.github.juaquicar.radiopodcasts.data.Station
import io.github.juaquicar.radiopodcasts.playback.EPISODE_PREFIX
import io.github.juaquicar.radiopodcasts.playback.isEpisodeId
import io.github.juaquicar.radiopodcasts.playback.PlaybackService
import io.github.juaquicar.radiopodcasts.playback.toMediaItem

/** What the UI needs to know about playback, as observable Compose state. */
class PlayerConnection(context: Context) {
    private val appContext = context.applicationContext
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    /** Uuid of the station loaded in the player, or null. */
    var currentId by mutableStateOf<String?>(null)
        private set
    var stationName by mutableStateOf("")
        private set
    var artwork by mutableStateOf<String?>(null)
        private set

    /** Podcast name when an episode is loaded; empty for radio. */
    var podcastTitle by mutableStateOf("")
        private set
    var speed by mutableStateOf(1f)
        private set

    val isPodcast: Boolean get() = currentId?.isEpisodeId() == true

    /** Id of the loaded episode, without the media-id prefix. */
    val episodeId: String? get() = currentId?.takeIf { it.isEpisodeId() }?.removePrefix(EPISODE_PREFIX)

    /** Song or programme announced by the stream itself, when it differs from the station name. */
    var nowPlaying by mutableStateOf<String?>(null)
        private set

    /** True when the user wants sound (playing or still buffering). */
    var isPlaying by mutableStateOf(false)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var hasError by mutableStateOf(false)
        private set

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh(player)
        override fun onPlayerError(error: PlaybackException) {
            hasError = true
        }
    }

    fun connect() {
        if (future != null) return
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val pending = MediaController.Builder(appContext, token).buildAsync()
        future = pending
        pending.addListener({
            val connected = runCatching { pending.get() }.getOrNull() ?: return@addListener
            controller = connected
            connected.addListener(listener)
            refresh(connected)
        }, MoreExecutors.directExecutor())
    }

    fun release() {
        controller?.removeListener(listener)
        controller = null
        future?.let { MediaController.releaseFuture(it) }
        future = null
    }

    /** Plays [stations] as a dial starting at [index]; next/previous then move along the list. */
    fun play(stations: List<Station>, index: Int) {
        val player = controller ?: return
        if (index !in stations.indices) return
        hasError = false
        val sameDial = player.mediaItemCount == stations.size &&
            stations.indices.all { player.getMediaItemAt(it).mediaId == stations[it].uuid }
        if (sameDial) {
            player.seekToDefaultPosition(index)
        } else {
            player.setMediaItems(stations.map { it.toMediaItem() }, index, C.TIME_UNSET)
        }
        player.prepare()
        player.play()
    }

    /** Plays an episode from where it was left (the service knows the saved position), or pauses it. */
    fun playEpisode(episode: Episode) {
        val player = controller ?: return
        if (episodeId == episode.id) return toggle()
        hasError = false
        player.setMediaItem(episode.toMediaItem())
        player.prepare()
        player.play()
    }

    /** Current position and total length in milliseconds (0 when unknown). */
    fun position(): Pair<Long, Long> {
        val player = controller ?: return 0L to 0L
        return player.currentPosition.coerceAtLeast(0) to player.duration.coerceAtLeast(0)
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
    }

    fun seekBack() {
        controller?.seekBack()
    }

    fun seekForward() {
        controller?.seekForward()
    }

    fun cycleSpeed() {
        val next = SPEEDS[(SPEEDS.indexOf(speed) + 1).mod(SPEEDS.size)]
        controller?.setPlaybackSpeed(next)
    }

    fun toggle() {
        val player = controller ?: return
        if (player.mediaItemCount == 0) return
        if (isPlaying) {
            player.pause()
        } else if (isPodcast) {
            hasError = false
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.prepare()
            player.play()
        } else {
            hasError = false
            // Radio is live: resume at "now", not at the moment it was paused.
            player.seekToDefaultPosition()
            player.prepare()
            player.play()
        }
    }

    private fun refresh(player: Player) {
        val item = player.currentMediaItem
        currentId = item?.mediaId?.takeIf { it.isNotBlank() }
        stationName = item?.mediaMetadata?.title?.toString().orEmpty()
        artwork = item?.mediaMetadata?.artworkUri?.toString()
        podcastTitle = if (isPodcast) item?.mediaMetadata?.artist?.toString().orEmpty() else ""
        speed = player.playbackParameters.speed
        nowPlaying = player.mediaMetadata.title?.toString()
            ?.takeIf { it.isNotBlank() && it != stationName }
        val active = player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING
        isPlaying = player.playWhenReady && active
        isLoading = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING
        if (player.playbackState == Player.STATE_READY) hasError = false
    }

    private companion object {
        val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.8f)
    }
}
