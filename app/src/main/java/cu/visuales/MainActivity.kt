package cu.visuales

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage

val Red = Color(0xFFE50914)

// Filas de la pantalla de inicio: aquí se pueden añadir más
val ROWS = listOf(
    "Recientes" to "Recientes/",
    "Películas extranjeras" to "Peliculas/Extranjeras/",
    "Series NETFLIX" to "Series/NETFLIX/",
    "Series en español" to "Series/Espanol/",
    "Series en inglés" to "Series/Ingles/",
    "Infantiles" to "Infantiles/",
    "Documentales" to "Documentales/"
)

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContent {
            MaterialTheme(darkColorScheme(primary = Red, background = Color(0xFF0B0B0B), onPrimary = Color.White)) {
                Surface(Modifier.fillMaxSize()) { App() }
            }
        }
    }
}

@Composable
fun App() {
    val stack = remember { mutableStateListOf<Item>() }
    var playing by remember { mutableStateOf<Pair<Item, Item?>?>(null) }
    BackHandler(playing != null || stack.isNotEmpty()) {
        if (playing != null) playing = null else stack.removeAt(stack.lastIndex)
    }
    val p = playing
    if (p != null) { Video(p.first, p.second); return }
    Box(Modifier.fillMaxSize().systemBarsPadding()) {
        val open: (Item) -> Unit = { stack.add(it) }
        if (stack.isEmpty()) Home(open)
        else key(stack.last().url) { Folder(stack.last(), open) { v, s -> playing = v to s } }
    }
}

@Composable
fun Home(open: (Item) -> Unit) = LazyColumn {
    item { Text("VISUALES", Modifier.padding(16.dp), Red, 28.sp, fontWeight = FontWeight.Black) }
    items(ROWS) { (name, path) ->
        val c = LocalContext.current
        var list by remember { mutableStateOf<List<Item>?>(null) }
        var error by remember { mutableStateOf<String?>(null) }
        var retry by remember { mutableIntStateOf(0) }
        LaunchedEffect(retry) {
            error = null
            runCatching { Repo.list(c, BASE + path, retry > 0) }
                .onSuccess { l -> list = l.filter { it.folder || it.video } }
                .onFailure { error = it.message }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            TextButton({ open(Item(BASE + path)) }) { Text("Ver todo") }
        }
        error?.let { TextButton({ retry++ }) { Text("Sin conexión. Toca para reintentar\n$it") } }
        if (list == null && error == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
        LazyRow(
            Modifier.height(190.dp), contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // En películas se muestran primero los años más nuevos
            val l = list.orEmpty().let { if (path.startsWith("Peliculas")) it.reversed() else it }
            items(l.take(30)) { Card(it, Modifier.width(120.dp), open) }
        }
    }
}

@Composable
fun Card(item: Item, m: Modifier, open: (Item) -> Unit) {
    val c = LocalContext.current
    var poster by remember(item.url) { mutableStateOf<String?>(null) }
    LaunchedEffect(item.url) {
        if (item.folder) poster = runCatching { Repo.list(c, item.url, poster = true).firstOrNull { it.image }?.url }.getOrNull()
    }
    Box(
        m.height(180.dp).clip(RoundedCornerShape(8.dp))
            .background(Color.hsv((item.url.hashCode() and 0xffff) % 360f, 0.5f, 0.35f))
            .clickable { open(item) }, Alignment.Center
    ) {
        Text(item.title, Modifier.padding(8.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
        poster?.let { AsyncImage(it, item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
fun Folder(dir: Item, open: (Item) -> Unit, play: (Item, Item?) -> Unit) {
    val c = LocalContext.current
    var list by remember { mutableStateOf<List<Item>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    // Si se abre un archivo suelto, se muestra su carpeta con solo ese video
    val url = if (dir.folder) dir.url else dir.url.substringBeforeLast('/') + "/"
    LaunchedEffect(retry) {
        error = null
        runCatching { Repo.list(c, url, retry > 0) }.onSuccess { list = it }.onFailure { error = it.message }
    }
    val all = list
    if (all == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            if (error == null) CircularProgressIndicator()
            else Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No se pudo abrir:\n$error")
                Button({ retry++ }) { Text("Reintentar") }
            }
        }
        return
    }
    val folders = all.filter { it.folder && it.title.contains(query, true) }
    val videos = all.filter { it.video && (dir.folder || it.url == dir.url) && it.title.contains(query, true) }
    val subs = all.filter { it.subtitle }
    LazyVerticalGrid(
        GridCells.Adaptive(110.dp), contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        item(span = full) {
            Column {
                Text(dir.title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                all.firstOrNull { it.image }?.let {
                    AsyncImage(it.url, null, Modifier.fillMaxWidth().height(280.dp).padding(top = 8.dp))
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                    label = { Text("Buscar en esta carpeta") }, singleLine = true)
            }
        }
        items(folders, key = { it.url }) { Card(it, Modifier.fillMaxWidth(), open) }
        items(videos, key = { it.url }, span = { full() }) { v ->
            // Subtítulo con el mismo nombre, o el único que haya para una sola película
            val s = subs.firstOrNull { it.title.startsWith(v.title) }
                ?: subs.singleOrNull().takeIf { all.count { it.video } == 1 }
            Column(Modifier.fillMaxWidth()) {
                Text(v.title)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ play(v, s) }) { Text("▶ Ver") }
                    OutlinedButton({ download(c, v); s?.let { download(c, it) } }) { Text("Descargar") }
                    TextButton({ external(c, v) }) { Text("Otra app") }
                }
                HorizontalDivider()
            }
        }
        if (folders.isEmpty() && videos.isEmpty()) item(span = full) { Text("No hay videos ni carpetas aquí.") }
    }
}

fun download(c: Context, i: Item) {
    val r = DownloadManager.Request(Uri.parse(i.url)).setTitle(i.file)
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Visuales/${i.file}")
    c.getSystemService(DownloadManager::class.java).enqueue(r)
    Toast.makeText(c, "Descargando en Descargas/Visuales", Toast.LENGTH_SHORT).show()
}

fun external(c: Context, i: Item) {
    runCatching { c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(i.url), "video/*")) }
        .onFailure { Toast.makeText(c, "Instala VLC u otro reproductor", Toast.LENGTH_LONG).show() }
}

@Composable
fun Video(v: Item, sub: Item?) {
    val c = LocalContext.current
    val player = remember {
        val prefs = c.getSharedPreferences("visto", Context.MODE_PRIVATE)
        val media = MediaItem.Builder().setUri(v.url)
        sub?.let {
            media.setSubtitleConfigurations(listOf(
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(it.url))
                    .setMimeType(MimeTypes.APPLICATION_SUBRIP).setLanguage("es")
                    .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT).build()
            ))
        }
        ExoPlayer.Builder(c).build().apply {
            setMediaItem(media.build(), prefs.getLong(v.url, 0L)) // seguir donde quedó
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    Toast.makeText(c, "No se pudo reproducir. Prueba \"Otra app\"", Toast.LENGTH_LONG).show()
                }
            })
            prepare()
            play()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            c.getSharedPreferences("visto", Context.MODE_PRIVATE).edit().putLong(v.url, player.currentPosition).apply()
            player.release()
        }
    }
    AndroidView({ PlayerView(it).apply { this.player = player; keepScreenOn = true } },
        Modifier.fillMaxSize().background(Color.Black))
}
