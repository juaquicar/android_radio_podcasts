package io.github.juaquicar.radiopodcasts.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.Locale

/** A radio station. Every station the app has shown is cached here so playback can resolve it by id. */
@Entity(tableName = "station")
data class Station(
    @PrimaryKey val uuid: String,
    val name: String,
    val url: String,
    val favicon: String,
    val country: String,
    val countryCode: String,
    val state: String,
    val tags: String,
    val codec: String,
    val bitrate: Int,
    val lat: Double?,
    val lon: Double?,
) {
    /** Short human description: "Andalucía · España · news". */
    val subtitle: String
        get() = listOf(
            state,
            countryCode.takeIf { it.isNotBlank() }?.let { localizedCountry(it) } ?: country,
            tags.split(',').firstOrNull().orEmpty(),
        ).filter { it.isNotBlank() }.joinToString(" · ")
}

@Entity(tableName = "favorite")
data class Favorite(@PrimaryKey val uuid: String, val position: Int)

@Entity(tableName = "recent")
data class Recent(@PrimaryKey val uuid: String, val playedAt: Long)

data class Country(val code: String, val englishName: String, val stationCount: Int) {
    val displayName: String get() = localizedCountry(code).ifBlank { englishName }
}

fun localizedCountry(code: String): String =
    runCatching { Locale("", code).getDisplayCountry(Locale.getDefault()) }.getOrDefault("")
