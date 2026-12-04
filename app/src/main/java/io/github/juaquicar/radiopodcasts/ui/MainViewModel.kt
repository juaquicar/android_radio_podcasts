package io.github.juaquicar.radiopodcasts.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.juaquicar.radiopodcasts.RadioApp
import io.github.juaquicar.radiopodcasts.data.Country
import io.github.juaquicar.radiopodcasts.data.Station
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Search criteria of the Radio tab. Spain is the default country. */
data class RadioFilter(
    val text: String = "",
    val country: Country? = SPAIN,
    val state: String = "",
    val kind: Kind? = null,
    val music: MusicGenre? = null,
)

val SPAIN = Country("ES", "Spain", 0)

/** What a station is mainly about. Picking [MUSIC] opens the music genres. */
enum class Kind(val label: String, val tag: String) {
    MUSIC("Música", "music"),
    NEWS("Noticias", "news"),
    SPORTS("Deportes", "sports"),
    TALK("Tertulia", "talk"),
}

/**
 * Music genres, a short readable set instead of the directory's thousands of raw tags.
 * [keywords] are looked for in a station's tags; the first genre in [CLASSIFY_ORDER] that matches wins.
 */
enum class MusicGenre(val label: String, val tag: String, val keywords: List<String>) {
    POP("Pop", "pop", listOf("pop", "top 40", "top40", "hits", "charts", "exitos", "éxitos")),
    ROCK("Rock", "rock", listOf("rock", "metal", "indie", "alternative", "punk")),
    LATIN("Latina", "latin", listOf("latin", "reggaeton", "salsa", "bachata", "merengue", "tropical", "cumbia")),
    FLAMENCO("Flamenco y copla", "flamenco", listOf("flamenco", "copla", "rumba", "sevillanas")),
    ELECTRONIC("Electrónica y dance", "dance", listOf("electronic", "electronica", "electro", "dance", "house", "techno", "edm", "trance", "chill", "chillout", "lounge")),
    OLDIES("Éxitos de siempre", "oldies", listOf("oldies", "60s", "70s", "80s", "90s", "retro", "classic hits", "nostalgia", "nostalgie", "recuerdo")),
    URBAN("Urbana", "hip hop", listOf("hip hop", "hip-hop", "hiphop", "rap", "r&b", "rnb", "trap", "urban")),
    JAZZ("Jazz y soul", "jazz", listOf("jazz", "blues", "soul", "funk")),
    CLASSICAL("Clásica", "classical", listOf("classical", "clásica", "clasica", "opera", "ópera")),
    OTHER("Otra música", "music", listOf("music", "música", "musica", "variety", "varios")),
}

/** Specific genres are tried before broad ones, so "pop rock" is Pop but "latin pop" is Latina. */
private val CLASSIFY_ORDER = listOf(
    MusicGenre.FLAMENCO, MusicGenre.LATIN, MusicGenre.ELECTRONIC, MusicGenre.URBAN, MusicGenre.JAZZ,
    MusicGenre.CLASSICAL, MusicGenre.OLDIES, MusicGenre.POP, MusicGenre.ROCK, MusicGenre.OTHER,
)

fun musicGenreOf(station: Station): MusicGenre? {
    val tags = station.tags.lowercase()
    if (tags.isBlank()) return null
    return CLASSIFY_ORDER.firstOrNull { genre -> GENRE_PATTERNS.getValue(genre).containsMatchIn(tags) }
}

/** Keywords match whole words only, so "pop" does not catch "popular" nor "rap" catch "trap". */
private val GENRE_PATTERNS: Map<MusicGenre, Regex> = MusicGenre.entries.associateWith { genre ->
    Regex("(?<![\\p{L}\\p{N}])(" + genre.keywords.joinToString("|") { Regex.escape(it) } + ")(?![\\p{L}\\p{N}])")
}

/** Stations under one heading (for music, a genre). */
data class StationGroup(val title: String, val stations: List<Station>)

/** Where the map is looking; kept so it reopens where the user left it. Starts over Spain. */
data class MapCamera(val lat: Double = 40.2, val lon: Double = -3.7, val zoom: Double = 4.2)

private data class MapViewport(val lat: Double, val lon: Double, val zoom: Double, val radiusMeters: Double)

enum class MapStatus { LOADING, READY, FAILED }

sealed interface Results {
    data object Loading : Results
    data object Failed : Results

    /** [groups] is set when the list is classified; [stations] is always the full list in display order. */
    data class Loaded(val stations: List<Station>, val groups: List<StationGroup>? = null) : Results
}

@OptIn(FlowPreview::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as RadioApp).repository

    /** null until the database has answered, so the home screen does not flash the wrong content. */
    val favorites: StateFlow<List<Station>?> =
        repository.favorites.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val favoriteIds: StateFlow<Set<String>> =
        repository.favorites.map { list -> list.map { it.uuid }.toSet() }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    /** Most listened Spanish stations: what a new user sees before choosing favourites. */
    private val _popular = MutableStateFlow<Results>(Results.Loading)
    val popular: StateFlow<Results> = _popular

    private val _filter = MutableStateFlow(RadioFilter())
    val filter: StateFlow<RadioFilter> = _filter

    private val _results = MutableStateFlow<Results>(Results.Loading)
    val results: StateFlow<Results> = _results

    private val _countries = MutableStateFlow<List<Country>>(emptyList())
    val countries: StateFlow<List<Country>> = _countries

    private val _states = MutableStateFlow<List<String>>(emptyList())
    val states: StateFlow<List<String>> = _states

    private val retry = MutableStateFlow(0)

    /** Stations drawn on the map. It only grows, in arrival order, so the map can be sent just the new ones. */
    private val _mapStations = MutableStateFlow<List<Station>>(emptyList())
    val mapStations: StateFlow<List<Station>> = _mapStations

    private val _mapStatus = MutableStateFlow(MapStatus.LOADING)
    val mapStatus: StateFlow<MapStatus> = _mapStatus

    var mapCamera = MapCamera()
        private set

    private val mapIds = HashSet<String>()
    private val mapViewport = MutableStateFlow<MapViewport?>(null)
    private val mapAreasLoaded = HashSet<String>()
    private var mapRequested = false

    init {
        loadPopular()
        viewModelScope.launch {
            _countries.value = runCatching { repository.countries() }.getOrDefault(emptyList())
        }
        viewModelScope.launch {
            _filter.map { it.country }.distinctUntilChanged().collectLatest { country ->
                _states.value = emptyList()
                if (country != null) {
                    _states.value = runCatching { repository.states(country.englishName) }.getOrDefault(emptyList())
                }
            }
        }
        viewModelScope.launch {
            var lastText = ""
            _filter.collectLatest { filter ->
                _results.value = Results.Loading
                // Wait for the user to stop typing; chips apply at once.
                if (filter.text != lastText) kotlinx.coroutines.delay(400)
                lastText = filter.text
                retry.collectLatest {
                    _results.value = Results.Loading
                    _results.value = runCatching { search(filter) }.fold({ it }, { Results.Failed })
                }
            }
        }
    }

    /** Called when the map is first opened: the directory is not queried for users who never open it. */
    fun loadMap() {
        if (mapRequested && _mapStatus.value != MapStatus.FAILED) return
        if (!mapRequested) {
            mapRequested = true
            viewModelScope.launch {
                // Stations near where the user is looking are fetched once the map settles.
                mapViewport.debounce(500).collectLatest { viewport ->
                    if (viewport == null || viewport.zoom < MAP_DETAIL_ZOOM) return@collectLatest
                    val radius = viewport.radiusMeters.coerceIn(20_000.0, 600_000.0).toInt()
                    // One request per area and zoom step, not per pan.
                    val cell = if (viewport.zoom < 7) 2.0 else if (viewport.zoom < 9) 0.5 else 0.15
                    val key = "${Math.round(viewport.lat / cell)}:${Math.round(viewport.lon / cell)}:$cell"
                    if (!mapAreasLoaded.add(key)) return@collectLatest
                    runCatching { repository.geoStations(viewport.lat, viewport.lon, radius, MAP_AREA_LIMIT) }
                        .onSuccess(::addMapStations)
                        .onFailure { mapAreasLoaded.remove(key) }
                }
            }
        }
        viewModelScope.launch {
            _mapStatus.value = MapStatus.LOADING
            runCatching { repository.geoStations(limit = MAP_WORLD_LIMIT) }
                .onSuccess { addMapStations(it); _mapStatus.value = MapStatus.READY }
                .onFailure { _mapStatus.value = MapStatus.FAILED }
        }
    }

    fun onMapMoved(lat: Double, lon: Double, zoom: Double, radiusMeters: Double) {
        mapCamera = MapCamera(lat, lon, zoom)
        mapViewport.value = MapViewport(lat, lon, zoom, radiusMeters)
    }

    private fun addMapStations(stations: List<Station>) {
        val fresh = stations.filter { mapIds.add(it.uuid) }
        if (fresh.isNotEmpty()) _mapStations.update { it + fresh }
    }

    private suspend fun search(filter: RadioFilter): Results.Loaded {
        val classify = filter.kind == Kind.MUSIC && filter.music == null
        val stations = repository.search(
            name = filter.text,
            countryCode = filter.country?.code.orEmpty(),
            state = filter.state,
            // "All music" is fetched without a tag and classified here, because stations tagged
            // "pop" or "rock" rarely carry the generic "music" tag as well.
            tag = if (classify) "" else filter.music?.tag ?: filter.kind?.tag.orEmpty(),
            limit = if (classify) 400 else 100,
        )
        if (!classify) return Results.Loaded(stations)
        val byGenre = stations.groupBy(::musicGenreOf)
        val groups = MusicGenre.entries.mapNotNull { genre ->
            byGenre[genre]?.let { StationGroup(genre.label, it) }
        }
        return Results.Loaded(groups.flatMap { it.stations }, groups)
    }

    fun loadPopular() {
        viewModelScope.launch {
            _popular.value = Results.Loading
            _popular.value = runCatching { repository.topSpain(12) }
                .fold({ Results.Loaded(it) }, { Results.Failed })
        }
    }

    fun retrySearch() = retry.update { it + 1 }

    fun setText(text: String) = _filter.update { it.copy(text = text) }
    fun setCountry(country: Country?) = _filter.update { it.copy(country = country, state = "") }
    fun setState(state: String) = _filter.update { it.copy(state = state) }
    fun setKind(kind: Kind?) = _filter.update { it.copy(kind = kind, music = null) }
    fun setMusic(genre: MusicGenre?) = _filter.update { it.copy(music = genre) }

    fun toggleFavorite(station: Station) {
        viewModelScope.launch { repository.toggleFavorite(station) }
    }

    fun moveFavorite(station: Station, delta: Int) {
        viewModelScope.launch { repository.moveFavorite(station.uuid, delta) }
    }
}

/** The world view shows the most listened stations; closer than this, the ones of the area are added. */
private const val MAP_DETAIL_ZOOM = 5.0
private const val MAP_WORLD_LIMIT = 3000
private const val MAP_AREA_LIMIT = 500
