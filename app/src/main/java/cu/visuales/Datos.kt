package cu.visuales

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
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

    /** Lee un listado de carpeta. Guarda copia en el teléfono para abrir rápido. */
    suspend fun list(c: Context, url: String, refresh: Boolean = false): List<Item> = withContext(Dispatchers.IO) {
        val cache = File(c.cacheDir, "l" + url.hashCode())
        val fresh = cache.exists() && System.currentTimeMillis() - cache.lastModified() < 12 * 3600_000L
        val html = if (fresh && !refresh) cache.readText() else try {
            limit.withPermit {
                val con = URL(url).openConnection() as HttpURLConnection
                con.connectTimeout = 15000
                con.readTimeout = 30000
                con.inputStream.bufferedReader().use { it.readText() }
            }.also { cache.writeText(it) }
        } catch (e: Exception) {
            if (cache.exists()) cache.readText() else throw e
        }
        parse(url, html)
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
