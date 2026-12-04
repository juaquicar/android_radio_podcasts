package io.github.juaquicar.radiopodcasts.ui

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private val podcastViewModel: PodcastViewModel by viewModels()
    private lateinit var player: PlayerConnection

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        player = PlayerConnection(this)
        setContent { AppTheme { App(viewModel, podcastViewModel, player) } }
    }

    override fun onStart() {
        super.onStart()
        player.connect()
    }

    override fun onStop() {
        // Only the UI link is dropped: the service keeps playing in the background.
        player.release()
        super.onStop()
    }
}

private enum class Tab(val label: String) { HOME("Mi radio"), RADIO("Emisoras"), PODCASTS("Podcasts"), MAP("Mapa") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App(viewModel: MainViewModel, podcastViewModel: PodcastViewModel, player: PlayerConnection) {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var episodePlayerOpen by rememberSaveable { mutableStateOf(false) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val icons = mapOf(Tab.HOME to Icons.Filled.Radio, Tab.RADIO to Icons.Filled.Search, Tab.PODCASTS to Icons.Filled.Podcasts, Tab.MAP to Icons.Filled.Public)
    // The home dial is itself the radio player; a podcast needs the bar everywhere.
    val miniPlayer: @Composable () -> Unit = {
        if (player.currentId != null && (tab != Tab.HOME || player.isPodcast)) {
            HorizontalDivider()
            Surface {
                MiniPlayer(player, onOpen = { if (player.isPodcast) episodePlayerOpen = true else tab = Tab.HOME })
            }
        }
    }
    val content: @Composable () -> Unit = {
        when (tab) {
            Tab.HOME -> HomeScreen(viewModel, player, onBrowse = { tab = Tab.RADIO })
            Tab.RADIO -> RadioScreen(viewModel, player)
            Tab.PODCASTS -> PodcastsScreen(podcastViewModel, player)
            Tab.MAP -> MapScreen(viewModel, player)
        }
    }

    if (landscape) {
        // Sideways there is little height: navigation moves to a rail on the left.
        Scaffold { padding ->
            Surface(Modifier.fillMaxSize().padding(padding)) {
                Row {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        Spacer(Modifier.weight(1f))
                        Tab.entries.forEach { entry ->
                            NavigationRailItem(
                                selected = tab == entry,
                                onClick = { tab = entry },
                                icon = { Icon(icons.getValue(entry), contentDescription = null) },
                                label = { Text(entry.label) },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.weight(1f)) { content() }
                        miniPlayer()
                    }
                }
            }
        }
    } else {
        Scaffold(
            bottomBar = {
                Column {
                    miniPlayer()
                    NavigationBar {
                        Tab.entries.forEach { entry ->
                            NavigationBarItem(
                                selected = tab == entry,
                                onClick = { tab = entry },
                                icon = { Icon(icons.getValue(entry), contentDescription = null) },
                                label = { Text(entry.label) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Surface(Modifier.fillMaxSize().padding(padding)) { content() }
        }
    }
    if (episodePlayerOpen && player.isPodcast) {
        ModalBottomSheet(
            onDismissRequest = { episodePlayerOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) { EpisodePlayer(player) }
    }
}

/**
 * One fixed dark look, like a modern car head unit: deep background, a single warm accent.
 * It does not follow the phone's light theme on purpose, so the app reads the same day and night.
 */
private val CarRadioColors = darkColorScheme(
    primary = Color(0xFFFFB74D),
    onPrimary = Color(0xFF2B1700),
    primaryContainer = Color(0xFF4A3200),
    onPrimaryContainer = Color(0xFFFFDDB0),
    secondary = Color(0xFF4DD0E1),
    onSecondary = Color(0xFF00363D),
    secondaryContainer = Color(0xFF17323A),
    onSecondaryContainer = Color(0xFFB8EAF2),
    background = Color(0xFF0B0F14),
    onBackground = Color(0xFFE6EAF0),
    surface = Color(0xFF0B0F14),
    onSurface = Color(0xFFE6EAF0),
    surfaceVariant = Color(0xFF232B36),
    onSurfaceVariant = Color(0xFF9FAAB8),
    surfaceContainerLowest = Color(0xFF070A0E),
    surfaceContainerLow = Color(0xFF10151C),
    surfaceContainer = Color(0xFF151B24),
    surfaceContainerHigh = Color(0xFF1B222D),
    surfaceContainerHighest = Color(0xFF232B36),
    outline = Color(0xFF3A4554),
    outlineVariant = Color(0xFF28313D),
    error = Color(0xFFFF8A80),
)

@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = CarRadioColors, content = content)
}
