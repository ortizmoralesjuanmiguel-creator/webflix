package cu.visuales

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Timer
import kotlin.concurrent.schedule
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder

const val BASE = "https://visuales.uclv.cu/"

data class Item(val url: String) {
    val folder = url.endsWith("/")
    val file: String = URLDecoder.decode(url.trimEnd('/').substringAfterLast('/').replace("+", "%2B"), "UTF-8")
    val title = (if (folder) file else file.substringBeforeLast('.')).replace('_', ' ').replace('.', ' ').trim()
    private val ext = file.substringAfterLast('.', "").lowercase()
    val video = !folder && ext in listOf("mp4", "mkv", "avi", "m4v", "mov", "webm", "mpg", "mpeg", "wmv", "ts")
    val image = !folder && ext in listOf("jpg", "jpeg", "png", "webp")
    val subtitle = !folder && ext == "srt"
}

object Repo {
    private val limit = Semaphore(3) // no saturar el servidor

    /** Lee un listado. Las carátulas van en cola (poster) para no retrasar lo que se abre. */
    suspend fun list(c: Context, url: String, refresh: Boolean = false, poster: Boolean = false): List<Item> =
        withContext(Dispatchers.IO) {
            val cache = File(c.cacheDir, "l" + url.hashCode())
            val fresh = cache.exists() && System.currentTimeMillis() - cache.lastModified() < 12 * 3600_000L
            if (fresh && !refresh) return@withContext parse(url, cache.readText())
            try {
                val html = if (poster) limit.withPermit { get(url) } else get(url)
                parse(url, html).also { if (it.isNotEmpty()) cache.writeText(html) }
            } catch (e: Exception) {
                if (cache.exists()) parse(url, cache.readText()) else throw e
            }
        }

    // Prueba https y, si falla, http. Ningún intento dura más de 25 segundos.
    private fun get(url: String): String = try {
        request(url)
    } catch (e: Exception) {
        try {
            request(url.replaceFirst("https://", "http://"))
        } catch (e2: Exception) {
            throw IOException("https: ${e.javaClass.simpleName} ${e.message}\nhttp: ${e2.javaClass.simpleName} ${e2.message}")
        }
    }

    private fun request(url: String): String {
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = 10000
        con.readTimeout = 15000
        con.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
        val guard = Timer()
        guard.schedule(25000L) { con.disconnect() }
        try {
            if (con.responseCode != 200) throw IOException("El servidor respondió ${con.responseCode}")
            return con.inputStream.bufferedReader().use { it.readText() }
        } finally {
            guard.cancel()
            con.disconnect()
        }
    }

    // Solo acepta enlaces que están dentro de la carpeta actual
    private fun parse(base: String, html: String): List<Item> =
        Regex("<a\\s+href=\"([^\"]+)\"", RegexOption.IGNORE_CASE).findAll(html).mapNotNull { m ->
            val href = m.groupValues[1].replace("&amp;", "&")
            if (href.startsWith("?")) null
            else runCatching { URI(base).resolve(href.replace(" ", "%20")).toString() }.getOrNull()
                ?.takeIf { it.startsWith(base) && it.length > base.length && '?' !in it }
        }.distinct().map { Item(it) }.toList()
}
