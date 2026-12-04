package io.github.juaquicar.radiopodcasts.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.juaquicar.radiopodcasts.data.Country
import io.github.juaquicar.radiopodcasts.data.Station

/** Station finder: free text plus country, region and genre. Spain is preselected. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun RadioScreen(viewModel: MainViewModel, player: PlayerConnection) {
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val countries by viewModel.countries.collectAsStateWithLifecycle()
    val states by viewModel.states.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf<Sheet?>(null) }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = filter.text,
            onValueChange = viewModel::setText,
            placeholder = { Text("Buscar emisora") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (filter.text.isNotEmpty()) {
                    IconButton(onClick = { viewModel.setText("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "Borrar búsqueda")
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )

        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = filter.country != null,
                onClick = { sheet = Sheet.COUNTRY },
                label = { Text(filter.country?.displayName ?: "Todo el mundo") },
                trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
            )
            if (states.isNotEmpty()) {
                FilterChip(
                    selected = filter.state.isNotEmpty(),
                    onClick = { sheet = Sheet.STATE },
                    label = { Text(filter.state.ifEmpty { "Región" }) },
                    trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
                )
            }
            Kind.entries.forEach { kind ->
                FilterChip(
                    selected = filter.kind == kind,
                    onClick = { viewModel.setKind(kind.takeIf { filter.kind != kind }) },
                    label = { Text(kind.label) },
                )
            }
        }
        if (filter.kind == Kind.MUSIC) {
            // Music is classified by genre: all of them grouped, or just the one picked here.
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = filter.music == null,
                    onClick = { viewModel.setMusic(null) },
                    label = { Text("Todos los géneros") },
                )
                MusicGenre.entries.filter { it != MusicGenre.OTHER }.forEach { genre ->
                    FilterChip(
                        selected = filter.music == genre,
                        onClick = { viewModel.setMusic(genre.takeIf { filter.music != genre }) },
                        label = { Text(genre.label) },
                    )
                }
            }
        }

        when (val state = results) {
            Results.Loading -> Message { CircularProgressIndicator() }
            Results.Failed -> Message {
                Text("No hay conexión con el directorio de emisoras.", textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(onClick = viewModel::retrySearch) { Text("Reintentar") }
            }
            is Results.Loaded -> if (state.stations.isEmpty()) {
                Message { Text("No se han encontrado emisoras.", textAlign = TextAlign.Center) }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    val groups = state.groups ?: listOf(StationGroup("", state.stations))
                    var offset = 0
                    groups.forEach { group ->
                        val first = offset
                        offset += group.stations.size
                        if (group.title.isNotEmpty()) {
                            stickyHeader(key = "group-" + group.title) {
                                Surface(Modifier.fillMaxWidth()) {
                                    Text(
                                        group.title + " · " + group.stations.size,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                        itemsIndexed(group.stations, key = { _, station -> station.uuid }) { index, station ->
                            StationRow(
                                station = station,
                                playing = station.uuid == player.currentId,
                                favorite = station.uuid in favoriteIds,
                                // The dial is the genre being browsed, so "next" stays within it.
                                onClick = { if (state.groups == null) player.play(state.stations, first + index) else player.play(group.stations, index) },
                                onToggleFavorite = { viewModel.toggleFavorite(station) },
                            )
                        }
                    }
                }
            }
        }
    }

    when (sheet) {
        Sheet.COUNTRY -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            LazyColumn {
                item { Option("España") { viewModel.setCountry(SPAIN); sheet = null } }
                item { Option("Todo el mundo") { viewModel.setCountry(null); sheet = null } }
                item { HorizontalDivider() }
                items(countries.sortedBy { it.displayName }, key = Country::code) { country ->
                    Option(country.displayName) { viewModel.setCountry(country); sheet = null }
                }
            }
        }
        Sheet.STATE -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            LazyColumn {
                item { Option("Todas las regiones") { viewModel.setState(""); sheet = null } }
                item { HorizontalDivider() }
                items(states) { name -> Option(name) { viewModel.setState(name); sheet = null } }
            }
        }
        null -> Unit
    }
}

private enum class Sheet { COUNTRY, STATE }

@Composable
private fun Option(label: String, onClick: () -> Unit) {
    ListItem(headlineContent = { Text(label) }, modifier = Modifier.clickable(onClick = onClick))
}

@Composable
private fun Message(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
private fun StationRow(
    station: Station,
    playing: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Escuchar ${station.name}", onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StationLogo(station.favicon, Modifier.size(52.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                station.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (playing) FontWeight.Bold else FontWeight.Normal,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (station.subtitle.isNotBlank()) {
                Text(
                    station.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onToggleFavorite, modifier = Modifier.size(56.dp)) {
            Icon(
                if (favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                contentDescription = if (favorite) "Quitar de favoritas" else "Guardar como favorita",
                tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Slim "now playing" bar shown outside the home screen. */
@Composable
fun MiniPlayer(player: PlayerConnection, onOpen: () -> Unit) {
    if (player.currentId == null) return
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Abrir reproductor", onClick = onOpen)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StationLogo(player.artwork, Modifier.size(44.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(player.stationName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val status = when {
                player.hasError -> "No se puede reproducir"
                player.isLoading -> "Conectando…"
                player.isPodcast -> player.podcastTitle
                else -> player.nowPlaying?.let { "♪ $it" }
            }
            if (!status.isNullOrBlank()) {
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = player::toggle, modifier = Modifier.size(56.dp)) {
                Icon(
                    if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (player.isPlaying) "Pausar" else "Reproducir",
                    modifier = Modifier.size(32.dp),
                )
            }
        }
    }
}
