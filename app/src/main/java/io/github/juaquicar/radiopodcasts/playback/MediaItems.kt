package io.github.juaquicar.radiopodcasts.playback

import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.github.juaquicar.radiopodcasts.data.Episode
import io.github.juaquicar.radiopodcasts.data.Station

/** Media ids of podcast episodes carry this prefix; radio stations use their bare uuid. */
const val EPISODE_PREFIX = "ep:"
const val PODCAST_PREFIX = "pod:"

fun String.isEpisodeId(): Boolean = startsWith(EPISODE_PREFIX)

fun Station.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(uuid)
        .setUri(url)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(name)
                .setStation(name)
                .setArtist(subtitle)
                .setArtworkUri(favicon.takeIf { it.startsWith("http") }?.toUri())
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                .build(),
        )
        .build()

fun Episode.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(EPISODE_PREFIX + id)
        .setUri(audioUrl)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(podcastTitle)
                .setArtworkUri(artwork.takeIf { it.startsWith("http") }?.toUri())
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                .build(),
        )
        .build()

fun folderItem(
    id: String,
    title: String,
    mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS,
    artwork: String = "",
): MediaItem =
    MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtworkUri(artwork.takeIf { it.startsWith("http") }?.toUri())
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(mediaType)
                .build(),
        )
        .build()
