package io.github.juaquicar.radiopodcasts.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** A podcast the user has opened. [subscribedAt] is null when the user does not follow it. */
@Entity(tableName = "podcast")
data class Podcast(
    @PrimaryKey val feedUrl: String,
    val title: String,
    val author: String,
    val artwork: String,
    val description: String,
    val subscribedAt: Long?,
    val refreshedAt: Long,
)

/**
 * One episode together with the listening state that answers "where was I?":
 * [positionMs] > 0 means started, [played] means finished.
 */
@Entity(tableName = "episode", indices = [Index("feedUrl")])
data class Episode(
    @PrimaryKey val id: String,
    val feedUrl: String,
    val podcastTitle: String,
    val title: String,
    val description: String,
    val audioUrl: String,
    val artwork: String,
    val publishedAt: Long,
    val durationMs: Long,
    val positionMs: Long = 0,
    val played: Boolean = false,
    val lastPlayedAt: Long = 0,
) {
    val inProgress: Boolean get() = !played && positionMs > 0
}

/** A followed podcast plus how many episodes published since following are still untouched. */
data class Subscription(@Embedded val podcast: Podcast, val newCount: Int)

/** A podcast as listed by a directory, before its feed has been read. */
data class PodcastSummary(val feedUrl: String, val title: String, val author: String, val artwork: String)

@Dao
interface PodcastDao {
    @Upsert
    suspend fun upsertPodcast(podcast: Podcast)

    @Query("SELECT * FROM podcast WHERE feedUrl = :feedUrl")
    suspend fun podcast(feedUrl: String): Podcast?

    @Query("SELECT * FROM podcast WHERE feedUrl = :feedUrl")
    fun observePodcast(feedUrl: String): Flow<Podcast?>

    @Query(
        "SELECT p.*, (SELECT COUNT(*) FROM episode e WHERE e.feedUrl = p.feedUrl AND e.played = 0 " +
            "AND e.positionMs = 0 AND e.publishedAt > p.subscribedAt) AS newCount " +
            "FROM podcast p WHERE p.subscribedAt IS NOT NULL ORDER BY p.title COLLATE NOCASE",
    )
    fun observeSubscriptions(): Flow<List<Subscription>>

    @Query("SELECT * FROM podcast WHERE subscribedAt IS NOT NULL ORDER BY title COLLATE NOCASE")
    suspend fun subscriptions(): List<Podcast>

    @Query("UPDATE podcast SET subscribedAt = :at WHERE feedUrl = :feedUrl")
    suspend fun setSubscribed(feedUrl: String, at: Long?)

    @Query("SELECT * FROM episode WHERE feedUrl = :feedUrl ORDER BY publishedAt DESC")
    fun observeEpisodes(feedUrl: String): Flow<List<Episode>>

    @Query("SELECT * FROM episode WHERE feedUrl = :feedUrl ORDER BY publishedAt DESC")
    suspend fun episodes(feedUrl: String): List<Episode>

    @Query("SELECT * FROM episode WHERE id = :id")
    suspend fun episode(id: String): Episode?

    @Upsert
    suspend fun upsertEpisodes(episodes: List<Episode>)

    @Query("SELECT * FROM episode WHERE played = 0 AND positionMs > 0 ORDER BY lastPlayedAt DESC LIMIT 20")
    fun observeInProgress(): Flow<List<Episode>>

    @Query("SELECT * FROM episode WHERE played = 0 AND positionMs > 0 ORDER BY lastPlayedAt DESC LIMIT 20")
    suspend fun inProgress(): List<Episode>

    @Query(
        "UPDATE episode SET positionMs = :positionMs, lastPlayedAt = :at, " +
            "durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END WHERE id = :id",
    )
    suspend fun saveProgress(id: String, positionMs: Long, durationMs: Long, at: Long)

    @Query("UPDATE episode SET played = :played, positionMs = 0 WHERE id = :id")
    suspend fun setPlayed(id: String, played: Boolean)
}

/** Kept in its own file so that adding podcasts never touches the radio favourites database. */
@Database(entities = [Podcast::class, Episode::class], version = 1, exportSchema = false)
abstract class PodcastDatabase : RoomDatabase() {
    abstract fun podcastDao(): PodcastDao

    companion object {
        fun create(context: Context): PodcastDatabase =
            Room.databaseBuilder(context.applicationContext, PodcastDatabase::class.java, "podcasts.db").build()
    }
}
