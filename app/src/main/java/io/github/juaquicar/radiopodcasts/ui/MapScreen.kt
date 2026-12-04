package io.github.juaquicar.radiopodcasts.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import io.github.juaquicar.radiopodcasts.data.Station
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.json.JSONObject

private const val ASSET_HOST = "appassets.androidplatform.net"

/**
 * The globe: stations placed where they broadcast from. One tap on a station plays it.
 *
 * The map itself is MapLibre GL JS running in a WebView from bundled assets (it is the MapLibre
 * flavour that can draw a globe); only the map tiles come from the network.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(viewModel: MainViewModel, player: PlayerConnection) {
    val stations by viewModel.mapStations.collectAsState()
    val status by viewModel.mapStatus.collectAsState()
    val favoriteIds by viewModel.favoriteIds.collectAsState()

    var webView by remember { mutableStateOf<WebView?>(null) }
    var pageReady by remember { mutableStateOf(false) }
    var mapFailed by remember { mutableStateOf(false) }
    var sentCount by remember { mutableIntStateOf(0) }
    var listed by remember { mutableStateOf<List<Station>?>(null) }
    val currentStations by rememberUpdatedState(stations)

    LaunchedEffect(Unit) { viewModel.loadMap() }

    // Stations only ever get appended, so the page is sent just the ones it does not have yet.
    LaunchedEffect(pageReady, stations.size) {
        val view = webView ?: return@LaunchedEffect
        if (!pageReady || sentCount >= stations.size) return@LaunchedEffect
        val rows = JsonArray(
            stations.subList(sentCount, stations.size).map {
                JsonArray(listOf(JsonPrimitive(it.uuid), JsonPrimitive(it.name), JsonPrimitive(it.lon), JsonPrimitive(it.lat)))
            },
        )
        sentCount = stations.size
        view.evaluateJavascript("addStations($rows)", null)
    }

    LaunchedEffect(pageReady, player.currentId, player.isPodcast) {
        if (!pageReady) return@LaunchedEffect
        val id = if (player.isPodcast) "" else player.currentId.orEmpty()
        webView?.evaluateJavascript("setPlaying(${JSONObject.quote(id)})", null)
    }

    Box(Modifier.fillMaxSize()) {
        if (mapFailed) {
            Message("Este dispositivo no puede mostrar el mapa.")
        } else {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    val bridge = MapBridge(
                        onReady = { pageReady = true },
                        onMoved = viewModel::onMapMoved,
                        onStation = { id ->
                            currentStations.firstOrNull { it.uuid == id }?.let { player.play(listOf(it), 0) }
                        },
                        onStations = { ids ->
                            // Kept in the map's own order: most listened first.
                            val wanted = ids.toSet()
                            listed = currentStations.filter { it.uuid in wanted }.take(MAX_LISTED)
                        },
                        onFailed = { mapFailed = true },
                    )
                    createMapWebView(context, bridge, viewModel.mapCamera).also { webView = it }
                },
                onRelease = { view ->
                    webView = null
                    view.destroy()
                },
            )
        }

        when {
            mapFailed -> Unit
            status == MapStatus.FAILED && stations.isEmpty() -> Surface(
                Modifier.align(Alignment.Center).padding(24.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("No se han podido cargar las emisoras.")
                    Button(onClick = viewModel::loadMap) { Text("Reintentar") }
                }
            }
            status == MapStatus.LOADING && stations.isEmpty() -> Surface(
                Modifier.align(Alignment.TopCenter).padding(16.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                androidx.compose.foundation.layout.Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Buscando emisoras…")
                }
            }
        }
    }

    listed?.let { list ->
        ModalBottomSheet(onDismissRequest = { listed = null }) {
            Text(
                if (list.size == 1) "1 emisora aquí" else "${list.size} emisoras aquí",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn {
                itemsIndexed(list, key = { _, station -> station.uuid }) { index, station ->
                    StationRow(
                        station = station,
                        playing = station.uuid == player.currentId,
                        favorite = station.uuid in favoriteIds,
                        onClick = { player.play(list, index) },
                        onToggleFavorite = { viewModel.toggleFavorite(station) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Calls from the page arrive on a WebView thread; everything is handed over to the main thread. */
private class MapBridge(
    private val onReady: () -> Unit,
    private val onMoved: (lat: Double, lon: Double, zoom: Double, radiusMeters: Double) -> Unit,
    private val onStation: (String) -> Unit,
    private val onStations: (List<String>) -> Unit,
    private val onFailed: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun ready() { main.post(onReady) }

    @JavascriptInterface
    fun moved(lat: Double, lon: Double, zoom: Double, radiusMeters: Double) {
        main.post { onMoved(lat, lon, zoom, radiusMeters) }
    }

    @JavascriptInterface
    fun station(id: String) { main.post { onStation(id) } }

    @JavascriptInterface
    fun stations(ids: String) { main.post { onStations(ids.split(',').filter { it.isNotBlank() }) } }

    @JavascriptInterface
    fun failed() { main.post(onFailed) }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createMapWebView(context: android.content.Context, bridge: MapBridge, camera: MapCamera): WebView {
    val assets = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()
    return WebView(context).apply {
        setBackgroundColor(AndroidColor.rgb(0x0B, 0x0F, 0x14))
        settings.javaScriptEnabled = true
        // Only the bundled page runs here, and it needs neither files nor content providers.
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        addJavascriptInterface(bridge, "Android")
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                assets.shouldInterceptRequest(request.url)

            /** The page never navigates: map credit links open in the browser instead. */
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.url.host == ASSET_HOST) return false
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                return true
            }
        }
        loadUrl("https://$ASSET_HOST/assets/map/index.html?lat=${camera.lat}&lon=${camera.lon}&zoom=${camera.zoom}")
    }
}

private const val MAX_LISTED = 100
