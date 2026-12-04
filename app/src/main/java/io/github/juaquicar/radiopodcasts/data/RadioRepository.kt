package io.github.juaquicar.radiopodcasts.data

import kotlinx.coroutines.flow.Flow

class RadioRepository(private val dao: StationDao, private val api: RadioBrowserApi) {

    val favorites: Flow<List<Station>> = dao.observeFavorites()

    suspend fun favoritesNow(): List<Station> = dao.favorites()

    suspend fun recents(): List<Station> = dao.recents()

    suspend fun station(uuid: String): Station? = dao.station(uuid)

    /** Searches the directory and caches the results so they can later be played by id. */
    suspend fun search(
        name: String = "",
        countryCode: String = "",
        state: String = "",
        tag: String = "",
        limit: Int = 100,
    ): List<Station> = api.search(name, countryCode, state, tag, limit).also { dao.upsertStations(it) }

    /** Stations with coordinates for the map: around a point, or the world's most listened. */
    suspend fun geoStations(
        lat: Double? = null,
        lon: Double? = null,
        radiusMeters: Int? = null,
        limit: Int,
    ): List<Station> = api.searchGeo(lat, lon, radiusMeters, limit).also { dao.upsertStations(it) }

    suspend fun topSpain(limit: Int = 60): List<Station> = search(countryCode = "ES", limit = limit)

    suspend fun countries(): List<Country> = api.countries()

    suspend fun states(countryEnglishName: String): List<String> = api.states(countryEnglishName)

    suspend fun toggleFavorite(station: Station) {
        val rows = dao.favoriteRows()
        if (rows.any { it.uuid == station.uuid }) {
            dao.deleteFavorite(station.uuid)
        } else {
            dao.upsertStations(listOf(station))
            dao.upsertFavorites(listOf(Favorite(station.uuid, (rows.maxOfOrNull { it.position } ?: -1) + 1)))
        }
    }

    /** Moves a favourite one slot earlier ([delta] = -1) or later (+1). */
    suspend fun moveFavorite(uuid: String, delta: Int) {
        val rows = dao.favoriteRows().toMutableList()
        val from = rows.indexOfFirst { it.uuid == uuid }
        val to = from + delta
        if (from < 0 || to !in rows.indices) return
        rows.add(to, rows.removeAt(from))
        dao.upsertFavorites(rows.mapIndexed { index, row -> row.copy(position = index) })
    }

    suspend fun markPlayed(uuid: String) {
        dao.upsertRecent(Recent(uuid, System.currentTimeMillis()))
        api.click(uuid)
    }
}
