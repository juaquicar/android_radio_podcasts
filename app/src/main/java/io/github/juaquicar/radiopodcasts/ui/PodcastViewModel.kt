package io.github.juaquicar.radiopodcasts.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.juaquicar.radiopodcasts.RadioApp
import io.github.juaquicar.radiopodcasts.data.Episode
import io.github.juaquicar.radiopodcasts.data.Podcast
import io.github.juaquicar.radiopodcasts.data.PodcastSummary
import io.github.juaquicar.radiopodcasts.data.Subscription
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface PodcastResults {
    data object Loading : PodcastResults
    data object Failed : PodcastResults
    data class Loaded(val podcasts: List<PodcastSummary>) : PodcastResults
}

/** Themes to browse podcasts by; [genreId] is the directory's own genre number. */
enum class Topic(val label: String, val genreId: Int) {
    NEWS("Noticias", 1489),
    COMEDY("Comedia", 1303),
    SPORTS("Deportes", 1545),
    HISTORY("Historia", 1487),
    TRUE_CRIME("Crímenes reales", 1488),
    SCIENCE("Ciencia", 1533),
    TECHNOLOGY("Tecnología", 1318),
    SOCIETY("Cultura y sociedad", 1324),
    BUSINESS("Economía y empresa", 1321),
    HEALTH("Salud y bienestar", 1512),
    EDUCATION("Educación", 1304),
    FAMILY("Familia e infantil", 1305),
    MUSIC("Música", 1310),
    FILM("Cine y TV", 1309),
    ARTS("Arte y libros", 1301),
    FICTION("Ficción", 1483),
}

enum class FeedState { IDLE, LOADING, FAILED }

@OptIn(ExperimentalCoroutinesApi::class)
class PodcastViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as RadioApp).podcasts

    val subscriptions: StateFlow<List<Subscription>?> =
        repository.subscriptions.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val inProgress: StateFlow<List<Episode>> =
        repository.inProgress.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query

    private val _searchResults = MutableStateFlow<PodcastResults>(PodcastResults.Loading)
    val searchResults: StateFlow<PodcastResults> = _searchResults

    /** Theme being browsed; null means the overall chart. */
    private val _topic = MutableStateFlow<Topic?>(null)
    val topic: StateFlow<Topic?> = _topic

    private val _top = MutableStateFlow<PodcastResults>(PodcastResults.Loading)
    val top: StateFlow<PodcastResults> = _top
    private val topRetry = MutableStateFlow(0)

    /** Feed address of the podcast whose page is open, or null on the main podcasts page. */
    private val _opened = MutableStateFlow<String?>(null)
    val opened: StateFlow<String?> = _opened

    val podcast: StateFlow<Podcast?> = _opened
        .flatMapLatest { if (it == null) flowOf(null) else repository.podcast(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val episodes: StateFlow<List<Episode>> = _opened
        .flatMapLatest { if (it == null) flowOf(emptyList()) else repository.episodes(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _feedState = MutableStateFlow(FeedState.IDLE)
    val feedState: StateFlow<FeedState> = _feedState

    init {
        viewModelScope.launch {
            _topic.collectLatest { topic ->
                topRetry.collectLatest {
                    _top.value = PodcastResults.Loading
                    _top.value = runCatching { repository.top(topic?.genreId) }
                        .fold({ PodcastResults.Loaded(it) }, { PodcastResults.Failed })
                }
            }
        }
        viewModelScope.launch { repository.refreshSubscriptions() }
        viewModelScope.launch {
            _query.collectLatest { text ->
                if (text.isBlank() || text.isFeedAddress()) return@collectLatest
                _searchResults.value = PodcastResults.Loading
                delay(400) // wait for the user to stop typing
                _searchResults.value = runCatching { repository.search(text) }
                    .fold({ PodcastResults.Loaded(it) }, { PodcastResults.Failed })
            }
        }
    }

    fun loadTop() {
        topRetry.value++
    }

    fun setTopic(topic: Topic?) {
        _topic.value = topic
    }

    fun setQuery(text: String) {
        _query.value = text
    }

    fun open(summary: PodcastSummary) {
        viewModelScope.launch {
            repository.remember(summary)
            open(summary.feedUrl)
        }
    }

    /** Opens a podcast by its feed address; also how "add by RSS" works. */
    fun open(feedUrl: String) {
        val url = feedUrl.trim()
        _opened.value = url
        reload()
    }

    fun reload() {
        val url = _opened.value ?: return
        viewModelScope.launch {
            _feedState.value = FeedState.LOADING
            val ok = runCatching { repository.refresh(url) }.isSuccess
            if (_opened.value == url) _feedState.value = if (ok) FeedState.IDLE else FeedState.FAILED
        }
    }

    fun close() {
        _opened.value = null
        _feedState.value = FeedState.IDLE
    }

    fun setSubscribed(podcast: Podcast, subscribed: Boolean) {
        viewModelScope.launch { repository.setSubscribed(podcast.feedUrl, subscribed) }
    }

    fun setPlayed(episode: Episode, played: Boolean) {
        viewModelScope.launch { repository.setPlayed(episode.id, played) }
    }
}

fun String.isFeedAddress(): Boolean = trim().let { it.startsWith("http://") || it.startsWith("https://") }
