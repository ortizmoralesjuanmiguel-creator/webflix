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
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceError

val Red = Color(0xFFE50914)

val SECTIONS = listOf(
    "Inicio" to "", "Recientes" to "Recientes/", "Películas" to "Peliculas/Extranjeras/",
    "NETFLIX" to "Series/NETFLIX/", "Español" to "Series/Espanol/", "Inglés" to "Series/Ingles/",
    "Infantiles" to "Infantiles/", "Documentales" to "Documentales/"
)

// Convierte el listado de la página en tarjetas oscuras con buscador
val SKIN = """
(function(){
 var here=location.href.split('?')[0];
 var links=[].slice.call(document.querySelectorAll('a[href]')).filter(function(a){
   return a.href.indexOf(here)==0 && a.href.length>here.length && a.href.indexOf('?')<0;});
 if(!links.length) return;
 var m=document.createElement('meta');m.name='viewport';m.content='width=device-width,initial-scale=1';
 document.head.appendChild(m);
 document.body.innerHTML='';
 document.body.style.cssText='background:#0b0b0b;color:#fff;font-family:sans-serif;margin:10px';
 var q=document.createElement('input');q.placeholder='Buscar aquí';
 q.style.cssText='width:100%;box-sizing:border-box;padding:12px;margin-bottom:10px;border-radius:8px;border:0;background:#222;color:#fff';
 var g=document.createElement('div');g.style.cssText='display:grid;grid-template-columns:1fr 1fr 1fr;gap:8px';
 document.body.appendChild(q);
 links.forEach(function(a){
   var u=a.href,n=decodeURIComponent(u.replace(/\/$/,'').split('/').pop());
   if(/\.(jpe?g|png|webp)$/i.test(u)){var i=new Image();i.src=u;i.style.cssText='display:block;max-width:100%;margin:0 auto 10px';document.body.appendChild(i);return;}
   var folder=/\/$/.test(u);
   var c=document.createElement('a');c.href=u;c.textContent=(folder?'':'▶ ')+n.replace(/[_.]/g,' ');
   c.style.cssText='display:flex;align-items:center;justify-content:center;text-align:center;color:#fff;text-decoration:none;border-radius:8px;padding:8px;overflow-wrap:anywhere;'
     +(folder?'min-height:130px;background:linear-gradient(#5a1018,#1c1c1c)':'grid-column:1/-1;min-height:44px;background:#262626');
   g.appendChild(c);
 });
 document.body.appendChild(g);
 q.oninput=function(){[].forEach.call(g.children,function(c){
   c.style.display=c.textContent.toLowerCase().indexOf(q.value.toLowerCase())<0?'none':'flex';});};
})();
"""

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
    val c = LocalContext.current
    var chosen by remember { mutableStateOf<Item?>(null) }
    var playing by remember { mutableStateOf<Item?>(null) }
    var status by remember { mutableStateOf("Cargando…") }
    val web = remember {
        WebView(c).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest): Boolean {
                    val item = Item(r.url.toString())
                    if (item.video) { chosen = item; return true }
                    status = "Cargando…"
                    return false
                }
                override fun onPageFinished(view: WebView, url: String) {
                    if (status == "Cargando…") status = ""
                    view.evaluateJavascript(SKIN, null)
                }
                override fun onReceivedError(view: WebView, r: WebResourceRequest, e: WebResourceError) {
                    if (!r.isForMainFrame) return
                    val u = r.url.toString()
                    if (u.startsWith("https:")) view.loadUrl(u.replaceFirst("https:", "http:"))
                    else status = "Error: ${e.description}"
                }
            }
            loadUrl(BASE)
        }
    }
    BackHandler(playing != null || web.canGoBack()) {
        if (playing != null) playing = null else web.goBack()
    }
    playing?.let { Video(it, null); return }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Text("VISUALES v3", Modifier.padding(12.dp), Red, 24.sp, fontWeight = FontWeight.Black)
        LazyRow(contentPadding = PaddingValues(horizontal = 8.dp)) {
            items(SECTIONS) { (name, path) ->
                TextButton({ status = "Cargando…"; web.loadUrl(BASE + path) }) { Text(name) }
            }
        }
        if (status.isNotEmpty()) Text(status, Modifier.padding(12.dp))
        AndroidView({ web }, Modifier.fillMaxWidth().weight(1f))
    }
    chosen?.let { v ->
        AlertDialog(
            onDismissRequest = { chosen = null },
            title = { Text(v.title) },
            confirmButton = {},
            text = {
                Column {
                    TextButton({ chosen = null; playing = v }) { Text("▶ Ver aquí") }
                    TextButton({ chosen = null; external(c, v) }) { Text("Ver con otra app (VLC)") }
                    TextButton({ chosen = null; download(c, v) }) { Text("Descargar") }
                    TextButton({
                        chosen = null
                        runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(v.url))) }
                    }) { Text("Abrir en el navegador") }
                }
            }
        )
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
