package io.github.juaquicar.radiopodcasts.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface StationDao {
    @Upsert
    suspend fun upsertStations(stations: List<Station>)

    @Query("SELECT * FROM station WHERE uuid = :uuid")
    suspend fun station(uuid: String): Station?

    @Query("SELECT s.* FROM station s JOIN favorite f ON f.uuid = s.uuid ORDER BY f.position")
    fun observeFavorites(): Flow<List<Station>>

    @Query("SELECT s.* FROM station s JOIN favorite f ON f.uuid = s.uuid ORDER BY f.position")
    suspend fun favorites(): List<Station>

    @Query("SELECT * FROM favorite ORDER BY position")
    suspend fun favoriteRows(): List<Favorite>

    @Upsert
    suspend fun upsertFavorites(rows: List<Favorite>)

    @Query("DELETE FROM favorite WHERE uuid = :uuid")
    suspend fun deleteFavorite(uuid: String)

    @Upsert
    suspend fun upsertRecent(recent: Recent)

    @Query("SELECT s.* FROM station s JOIN recent r ON r.uuid = s.uuid ORDER BY r.playedAt DESC LIMIT 30")
    suspend fun recents(): List<Station>
}

@Database(entities = [Station::class, Favorite::class, Recent::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun stationDao(): StationDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "radio.db").build()
    }
}
