package io.github.juaquicar.radiopodcasts.ui

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.juaquicar.radiopodcasts.data.Station
import kotlinx.coroutines.launch

/**
 * The main panel, modelled on a car radio: the favourites are presets, one tap plays,
 * and swiping left or right moves to the neighbouring preset.
 */
@Composable
fun HomeScreen(viewModel: MainViewModel, player: PlayerConnection, onBrowse: () -> Unit) {
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val popular by viewModel.popular.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()

    val saved = favorites ?: return // database not read yet
    // While there are few favourites the dial is completed with the most listened Spanish
    // stations, so the app is useful from the first second and saving one never empties the screen.
    val suggestions = (popular as? Results.Loaded)?.stations.orEmpty()
    val stations = if (saved.size >= ENOUGH_FAVORITES) saved else saved + suggestions.filter { it.uuid !in favoriteIds }

    if (stations.isNotEmpty()) {
        Dial(
            title = if (saved.isEmpty()) "Populares en España" else "Mi radio",
            hint = "Pulsa ★ para guardar una emisora como favorita".takeIf { saved.size < ENOUGH_FAVORITES },
            stations = stations,
            favoriteIds = favoriteIds,
            favoriteCount = saved.size,
            viewModel = viewModel,
            player = player,
        )
        return
    }
    when (popular) {
        Results.Loading -> Centered { CircularProgressIndicator() }
        Results.Failed -> Centered {
            Text("No hay conexión con el directorio de emisoras.", textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Button(onClick = viewModel::loadPopular) { Text("Reintentar") }
        }
        is Results.Loaded -> Centered { Button(onClick = onBrowse) { Text("Buscar emisoras") } }
    }
}

/** From this many favourites on, the dial shows only the user's own stations. */
private const val ENOUGH_FAVORITES = 6

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
private fun Dial(
    title: String,
    hint: String?,
    stations: List<Station>,
    favoriteIds: Set<String>,
    favoriteCount: Int,
    viewModel: MainViewModel,
    player: PlayerConnection,
) {
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { stations.size })
    val currentStations by rememberUpdatedState(stations)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    // Player -> dial: follow changes made elsewhere (notification, headset, car).
    LaunchedEffect(player.currentId) {
        val index = currentStations.indexOfFirst { it.uuid == player.currentId }
        if (index >= 0 && index != pagerState.currentPage) pagerState.animateScrollToPage(index)
    }
    // Saving or reordering favourites shifts positions: stay on the station that was on screen.
    var shownId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(stations) {
        val index = stations.indexOfFirst { it.uuid == shownId }
        if (index >= 0 && index != pagerState.currentPage) pagerState.scrollToPage(index)
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { shownId = currentStations.getOrNull(it)?.uuid }
    }
    // Dial -> player: a swipe by the user tunes the station it lands on.
    LaunchedEffect(pagerState) {
        var draggedByUser = false
        launch {
            pagerState.interactionSource.interactions.collect {
                if (it is DragInteraction.Start) draggedByUser = true
            }
        }
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (draggedByUser) {
                draggedByUser = false
                if (currentStations.getOrNull(page)?.uuid != player.currentId) player.play(currentStations, page)
            }
        }
    }

    fun tune(index: Int) {
        if (index !in stations.indices) return
        scope.launch { pagerState.animateScrollToPage(index) }
        player.play(stations, index)
    }

    val display: @Composable (Modifier) -> Unit = { modifier ->
        val displayShape = RoundedCornerShape(28.dp)
        Box(
            modifier
                .clip(displayShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceContainerHighest,
                            MaterialTheme.colorScheme.surfaceContainerLowest,
                        ),
                    ),
                )
                .border(1.dp, MaterialTheme.colorScheme.outline, displayShape),
        ) {
            LiveBadge(
                on = stations.getOrNull(pagerState.currentPage)?.uuid == player.currentId &&
                    player.isPlaying && !player.isLoading,
                modifier = Modifier.align(Alignment.TopStart).padding(16.dp),
            )
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                val station = stations[page]
                val isCurrent = station.uuid == player.currentId
                val texts: @Composable (TextAlign) -> Unit = { align ->
                    Text(
                        station.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = align,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // What the station says it is playing right now (song or programme),
                    // when its stream announces it; otherwise where the station is from.
                    val song = player.nowPlaying.takeIf { isCurrent && !player.hasError && !player.isLoading }
                    Text(
                        when {
                            isCurrent && player.hasError -> "No se puede reproducir esta emisora"
                            isCurrent && player.isLoading -> "Conectando…"
                            song != null -> "♪ $song"
                            else -> station.subtitle
                        },
                        style = if (song != null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                        color = when {
                            isCurrent && player.hasError -> MaterialTheme.colorScheme.error
                            song != null -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = align,
                        maxLines = 1,
                        // Long titles scroll sideways instead of being cut.
                        modifier = Modifier.padding(top = 4.dp).then(if (song != null) Modifier.basicMarquee() else Modifier),
                    )
                }
                if (landscape) {
                    // Wide and short: logo on the left, texts beside it.
                    Row(
                        Modifier.fillMaxSize().padding(start = 52.dp, end = 52.dp, top = 40.dp, bottom = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StationLogo(station.favicon, Modifier.fillMaxHeight(0.6f).aspectRatio(1f), corner = 16.dp)
                        Spacer(Modifier.width(20.dp))
                        Column(Modifier.weight(1f)) { texts(TextAlign.Start) }
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize().padding(start = 48.dp, end = 48.dp, top = 44.dp, bottom = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        StationLogo(
                            station.favicon,
                            Modifier.weight(1f, fill = false).aspectRatio(1f),
                            corner = 20.dp,
                        )
                        Spacer(Modifier.height(12.dp))
                        texts(TextAlign.Center)
                    }
                }
            }
            val shown = stations.getOrNull(pagerState.currentPage)
            if (shown != null) {
                val isFavorite = shown.uuid in favoriteIds
                IconButton(
                    onClick = { viewModel.toggleFavorite(shown) },
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(56.dp),
                ) {
                    Icon(
                        if (isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = if (isFavorite) "Quitar de favoritas" else "Guardar como favorita",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
            IconButton(
                onClick = { tune(pagerState.currentPage - 1) },
                enabled = pagerState.currentPage > 0,
                modifier = Modifier.align(Alignment.CenterStart).size(48.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Emisora anterior", Modifier.size(40.dp))
            }
            IconButton(
                onClick = { tune(pagerState.currentPage + 1) },
                enabled = pagerState.currentPage < stations.lastIndex,
                modifier = Modifier.align(Alignment.CenterEnd).size(48.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Emisora siguiente", Modifier.size(40.dp))
            }
            // Position within the dial, like the tuning marks of a radio.
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                repeat(stations.size.coerceAtMost(24)) { index ->
                    val active = index == pagerState.currentPage
                    Box(
                        Modifier
                            .size(width = if (active) 14.dp else 4.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            ),
                    )
                }
            }
        }
    }

    val playButton: @Composable (Modifier) -> Unit = { modifier ->
        val shownIsCurrent = stations.getOrNull(pagerState.currentPage)?.uuid == player.currentId
        FilledIconButton(
            onClick = { if (shownIsCurrent) player.toggle() else tune(pagerState.currentPage) },
            modifier = modifier,
        ) {
            val playing = shownIsCurrent && player.isPlaying
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Pausar" else "Reproducir",
                modifier = Modifier.fillMaxSize(0.6f),
            )
        }
    }

    val presets: @Composable (Modifier, Int) -> Unit = { modifier, columns ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
            modifier = modifier,
        ) {
            itemsIndexed(stations, key = { _, station -> station.uuid }) { index, station ->
                Preset(
                    number = index + 1,
                    station = station,
                    selected = station.uuid == player.currentId,
                    editable = index < favoriteCount,
                    isFirst = index == 0,
                    isLast = index == favoriteCount - 1,
                    onClick = { tune(index) },
                    onMove = { delta -> viewModel.moveFavorite(station, delta) },
                    onRemove = { viewModel.toggleFavorite(station) },
                )
            }
        }
    }

    if (landscape) {
        // Like a head unit: the display on the left, the preset buttons on the right.
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Column(Modifier.weight(1.25f).fillMaxHeight()) {
                display(Modifier.fillMaxWidth().weight(1f))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    playButton(Modifier.size(64.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        hint ?: title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                presets(Modifier.fillMaxWidth().weight(1f), 2)
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
        )
        display(Modifier.fillMaxWidth().weight(1.1f))
        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
            playButton(Modifier.size(80.dp))
        }
        if (hint != null) {
            Text(
                hint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }
        presets(Modifier.fillMaxWidth().weight(1f), 3)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Preset(
    number: Int,
    station: Station,
    selected: Boolean,
    editable: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .height(72.dp)
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = { if (editable) menuOpen = true },
                onClickLabel = "Escuchar ${station.name}",
                onLongClickLabel = if (editable) "Ordenar o quitar" else null,
            ),
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                number.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                // Saved presets are lit; suggestions stay dim.
                color = if (editable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(end = 8.dp),
            )
            Text(
                station.name,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            if (!isFirst) {
                DropdownMenuItem(text = { Text("Mover antes") }, onClick = { menuOpen = false; onMove(-1) })
            }
            if (!isLast) {
                DropdownMenuItem(text = { Text("Mover después") }, onClick = { menuOpen = false; onMove(1) })
            }
            DropdownMenuItem(text = { Text("Quitar de favoritas") }, onClick = { menuOpen = false; onRemove() })
        }
    }
}

/** "EN DIRECTO" lamp: lit while the shown station is actually sounding. */
@Composable
private fun LiveBadge(on: Boolean, modifier: Modifier = Modifier) {
    val color = if (on) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
        Spacer(Modifier.size(6.dp))
        Text("EN DIRECTO", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = color)
    }
}
