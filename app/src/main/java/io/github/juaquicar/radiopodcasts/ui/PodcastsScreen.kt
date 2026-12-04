package io.github.juaquicar.radiopodcasts.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.juaquicar.radiopodcasts.data.Episode
import io.github.juaquicar.radiopodcasts.data.Podcast
import io.github.juaquicar.radiopodcasts.data.PodcastSummary
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

@Composable
fun PodcastsScreen(viewModel: PodcastViewModel, player: PlayerConnection) {
    val opened by viewModel.opened.collectAsStateWithLifecycle()
    if (opened != null) {
        BackHandler(onBack = viewModel::close)
        PodcastPage(viewModel, player)
    } else {
        PodcastsHome(viewModel, player)
    }
}

// ---------------------------------------------------------------------------------------------
// Main page: continue listening, my podcasts, discover
// ---------------------------------------------------------------------------------------------

@Composable
private fun PodcastsHome(viewModel: PodcastViewModel, player: PlayerConnection) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val inProgress by viewModel.inProgress.collectAsStateWithLifecycle()
    val top by viewModel.top.collectAsStateWithLifecycle()
    val topic by viewModel.topic.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = viewModel::setQuery,
            placeholder = { Text("Buscar podcast o pegar RSS") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { viewModel.setQuery("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "Borrar búsqueda")
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )

        when {
            query.isFeedAddress() -> Notice {
                Text("Es una dirección de podcast.", textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { viewModel.open(query); viewModel.setQuery("") }) { Text("Abrir podcast") }
            }
            query.isNotBlank() -> SummaryList(searchResults, "No se han encontrado podcasts.", { viewModel.setQuery(query + " ") }, viewModel::open)
            else -> {
                val followed = subscriptions ?: return@Column
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                    // What matters most comes first: what I am in the middle of, then my favourites.
                    if (inProgress.isNotEmpty()) {
                        item { SectionTitle("Estoy escuchando") }
                        items(inProgress, key = { "progress-" + it.id }) { episode ->
                            EpisodeRow(
                                episode = episode,
                                showPodcast = true,
                                current = player.episodeId == episode.id,
                                playing = player.episodeId == episode.id && player.isPlaying,
                                onClick = { player.playEpisode(episode) },
                                onTogglePlayed = { viewModel.setPlayed(episode, !episode.played) },
                            )
                        }
                    }
                    if (followed.isNotEmpty()) {
                        item { SectionTitle("Mis favoritos") }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(followed, key = { it.podcast.feedUrl }) { subscription ->
                                    Cover(
                                        title = subscription.podcast.title,
                                        artwork = subscription.podcast.artwork,
                                        badge = subscription.newCount,
                                        onClick = { viewModel.open(subscription.podcast.feedUrl) },
                                    )
                                }
                            }
                        }
                    }
                    item { SectionTitle("Descubrir") }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item {
                                FilterChip(
                                    selected = topic == null,
                                    onClick = { viewModel.setTopic(null) },
                                    label = { Text("Populares") },
                                )
                            }
                            items(Topic.entries) { entry ->
                                FilterChip(
                                    selected = topic == entry,
                                    onClick = { viewModel.setTopic(entry.takeIf { topic != entry }) },
                                    label = { Text(entry.label) },
                                )
                            }
                        }
                    }
                    when (val state = top) {
                        PodcastResults.Loading -> item {
                            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        PodcastResults.Failed -> item {
                            Column(
                                Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text("No hay conexión con el directorio de podcasts.", textAlign = TextAlign.Center)
                                Spacer(Modifier.height(12.dp))
                                Button(onClick = viewModel::loadTop) { Text("Reintentar") }
                            }
                        }
                        is PodcastResults.Loaded -> if (state.podcasts.isEmpty()) {
                            item {
                                Text(
                                    "No hay podcasts en esta temática.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(24.dp),
                                )
                            }
                        } else {
                            items(state.podcasts, key = { "top-" + it.feedUrl }) { summary ->
                                SummaryRow(summary) { viewModel.open(summary) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun Notice(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
private fun SummaryList(
    results: PodcastResults,
    emptyText: String,
    onRetry: () -> Unit,
    onOpen: (PodcastSummary) -> Unit,
) {
    when (results) {
        PodcastResults.Loading -> Notice { CircularProgressIndicator() }
        PodcastResults.Failed -> Notice {
            Text("No hay conexión con el directorio de podcasts.", textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry) { Text("Reintentar") }
        }
        is PodcastResults.Loaded -> if (results.podcasts.isEmpty()) {
            Notice { Text(emptyText, textAlign = TextAlign.Center) }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(results.podcasts, key = PodcastSummary::feedUrl) { summary -> SummaryRow(summary) { onOpen(summary) } }
            }
        }
    }
}

@Composable
private fun SummaryRow(summary: PodcastSummary, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Abrir ${summary.title}", onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StationLogo(summary.artwork, Modifier.size(60.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(summary.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (summary.author.isNotBlank()) {
                Text(
                    summary.author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Cover(title: String, artwork: String, badge: Int, onClick: () -> Unit) {
    Column(Modifier.width(120.dp).clickable(onClickLabel = "Abrir $title", onClick = onClick)) {
        Box {
            StationLogo(artwork, Modifier.size(120.dp), corner = 16.dp)
            if (badge > 0) {
                Badge(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                ) { Text(if (badge == 1) "1 nuevo" else "$badge nuevos", Modifier.padding(horizontal = 2.dp)) }
            }
        }
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// One podcast: follow button and its episodes with their listening state
// ---------------------------------------------------------------------------------------------

@Composable
private fun PodcastPage(viewModel: PodcastViewModel, player: PlayerConnection) {
    val podcast by viewModel.podcast.collectAsStateWithLifecycle()
    val episodes by viewModel.episodes.collectAsStateWithLifecycle()
    val feedState by viewModel.feedState.collectAsStateWithLifecycle()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            IconButton(onClick = viewModel::close, modifier = Modifier.padding(4.dp).size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
            }
        }
        podcast?.let { shown -> item { PodcastHeader(shown, episodes, viewModel) } }
        when {
            episodes.isEmpty() && feedState == FeedState.LOADING -> item {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            feedState == FeedState.FAILED -> item {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (episodes.isEmpty()) "No se ha podido leer este podcast." else "No se ha podido actualizar; se muestran los episodios guardados.",
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = viewModel::reload) { Text("Reintentar") }
                }
            }
        }
        items(episodes, key = Episode::id) { episode ->
            EpisodeRow(
                episode = episode,
                showPodcast = false,
                current = player.episodeId == episode.id,
                playing = player.episodeId == episode.id && player.isPlaying,
                onClick = { player.playEpisode(episode) },
                onTogglePlayed = { viewModel.setPlayed(episode, !episode.played) },
            )
        }
    }
}

@Composable
private fun PodcastHeader(podcast: Podcast, episodes: List<Episode>, viewModel: PodcastViewModel) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StationLogo(podcast.artwork, Modifier.size(112.dp), corner = 16.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    podcast.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (podcast.author.isNotBlank()) {
                    Text(
                        podcast.author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Same star as radio favourites: one way of doing each thing.
            if (podcast.subscribedAt == null) {
                Button(onClick = { viewModel.setSubscribed(podcast, true) }) {
                    Icon(Icons.Filled.StarBorder, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Añadir a favoritos")
                }
            } else {
                OutlinedButton(onClick = { viewModel.setSubscribed(podcast, false) }) {
                    Icon(Icons.Filled.Star, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("En favoritos")
                }
            }
            Spacer(Modifier.width(16.dp))
            if (episodes.isNotEmpty()) {
                val heard = episodes.count { it.played }
                Text(
                    "$heard de ${episodes.size} escuchados",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * The three states are told apart at a glance: untouched (bright title, empty circle),
 * in progress (bar and time left) and heard (dimmed, ticked).
 */
@Composable
private fun EpisodeRow(
    episode: Episode,
    showPodcast: Boolean,
    current: Boolean,
    playing: Boolean,
    onClick: () -> Unit,
    onTogglePlayed: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = if (playing) "Pausar" else "Escuchar", onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showPodcast) {
            StationLogo(episode.artwork, Modifier.size(52.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                episode.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (episode.played) FontWeight.Normal else FontWeight.SemiBold,
                color = when {
                    current -> MaterialTheme.colorScheme.primary
                    episode.played -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                episodeStatus(episode, showPodcast),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (episode.inProgress && episode.durationMs > 0) {
                LinearProgressIndicator(
                    progress = { (episode.positionMs.toFloat() / episode.durationMs).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = 12.dp).height(4.dp),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
        }
        IconButton(onClick = onTogglePlayed, modifier = Modifier.size(56.dp)) {
            Icon(
                if (episode.played) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                contentDescription = if (episode.played) "Marcar como no escuchado" else "Marcar como escuchado",
                tint = if (episode.played) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline,
            )
        }
    }
}

private fun episodeStatus(episode: Episode, showPodcast: Boolean): String {
    val parts = ArrayList<String>()
    if (showPodcast) parts += episode.podcastTitle
    when {
        episode.played -> parts += "Escuchado"
        episode.inProgress && episode.durationMs > 0 ->
            parts += "Quedan " + minutes(episode.durationMs - episode.positionMs)
        episode.inProgress -> parts += "Empezado"
        episode.durationMs > 0 -> parts += minutes(episode.durationMs)
    }
    if (!showPodcast && episode.publishedAt > 0) {
        parts += DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(episode.publishedAt))
    }
    return parts.joinToString(" · ")
}

private fun minutes(ms: Long): String {
    val total = (ms / 60_000).coerceAtLeast(1)
    return if (total >= 60) "${total / 60} h ${total % 60} min" else "$total min"
}

private fun clock(ms: Long): String {
    val seconds = ms / 1000
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

// ---------------------------------------------------------------------------------------------
// Episode player (opened from the mini player)
// ---------------------------------------------------------------------------------------------

@Composable
fun EpisodePlayer(player: PlayerConnection) {
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(player.currentId) {
        while (true) {
            val (now, total) = player.position()
            position = now
            duration = total
            delay(500)
        }
    }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Sideways there is no room for a big cover: the controls matter more.
        if (landscape) {
            StationLogo(player.artwork, Modifier.size(72.dp), corner = 12.dp)
        } else {
            StationLogo(player.artwork, Modifier.fillMaxWidth(0.6f).aspectRatio(1f), corner = 20.dp)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            player.stationName,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            if (player.hasError) "No se puede reproducir este episodio" else player.podcastTitle,
            style = MaterialTheme.typography.bodyLarge,
            color = if (player.hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        Slider(
            value = if (dragging) dragValue else if (duration > 0) position.toFloat() / duration else 0f,
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = {
                player.seekTo((dragValue * duration).toLong())
                position = (dragValue * duration).toLong()
                dragging = false
            },
            enabled = duration > 0,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val shown = if (dragging) (dragValue * duration).toLong() else position
            Text(clock(shown), style = MaterialTheme.typography.bodyMedium)
            Text(
                if (duration > 0) "-" + clock((duration - shown).coerceAtLeast(0)) else "",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            IconButton(onClick = player::seekBack, modifier = Modifier.size(64.dp)) {
                Icon(Icons.Filled.Replay10, contentDescription = "Retroceder 10 segundos", modifier = Modifier.size(40.dp))
            }
            FilledIconButton(onClick = player::toggle, modifier = Modifier.size(80.dp)) {
                if (player.isLoading) {
                    CircularProgressIndicator(Modifier.size(36.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(
                        if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (player.isPlaying) "Pausar" else "Reproducir",
                        modifier = Modifier.size(48.dp),
                    )
                }
            }
            IconButton(onClick = player::seekForward, modifier = Modifier.size(64.dp)) {
                Icon(Icons.Filled.Forward30, contentDescription = "Avanzar 30 segundos", modifier = Modifier.size(40.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        FilledTonalButton(onClick = player::cycleSpeed, shape = RoundedCornerShape(50)) {
            Text("Velocidad " + player.speed.toString().removeSuffix(".0") + "x")
        }
    }
}
