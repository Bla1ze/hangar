package dev.bla1ze.hangar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * A website shortcut's own icon, fetched from the site itself (never through a third-party icon
 * service, so nobody else learns which sites are pinned).
 *
 * Reads the page's <link rel="icon" | "apple-touch-icon"> tags and its web app manifest, then tries
 * the biggest candidates until one decodes at [MIN_SIZE] px or more; /apple-touch-icon.png is the
 * last resort. The image is saved once to filesDir/site-icons/<id>.img. A site with nothing usable
 * is remembered for a week, and its tile keeps the letter.
 */
class SiteIcons(context: Context) {
    private val dir = File(context.filesDir, "site-icons").apply { mkdirs() }
    private val network = Semaphore(2)
    private val locks = HashMap<String, Mutex>()
    private val memory = LruCache<String, Bitmap>(40)

    suspend fun load(id: String, pageUrl: String): Bitmap? {
        memory.get(id)?.let { return it }
        return lockFor(id).withLock {
            memory.get(id) ?: withContext(Dispatchers.IO) {
                (cached(id) ?: download(id, pageUrl))?.also { memory.put(id, it) }
            }
        }
    }

    /** Drops the saved icon, for a removed shortcut. */
    fun forget(id: String) {
        memory.remove(id)
        File(dir, "$id.img").delete()
        File(dir, "$id.none").delete()
    }

    /** Removes saved icons (and "no icon" markers) for shortcuts not in [keep]. */
    suspend fun prune(keep: Set<String>) = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { f ->
            val id = f.name.substringBeforeLast('.')
            if (id !in keep && (f.name.endsWith(".img") || f.name.endsWith(".none") || f.name.endsWith(".part"))) {
                lockFor(id).withLock { f.delete() }
                memory.remove(id)
            }
        }
    }

    fun bytesUsed(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

    /** Deletes all saved icons; tiles fetch them again as they show. */
    suspend fun clear() = withContext(Dispatchers.IO) {
        memory.evictAll()
        dir.listFiles()?.forEach { f -> lockFor(f.name.substringBeforeLast('.')).withLock { f.delete() } }
    }

    private fun lockFor(key: String) = synchronized(locks) { locks.getOrPut(key) { Mutex() } }

    private fun cached(id: String): Bitmap? {
        val f = File(dir, "$id.img")
        if (!f.exists()) return null
        return decode(f.readBytes()) ?: run { f.delete(); null }
    }

    private suspend fun download(id: String, pageUrl: String): Bitmap? {
        val marker = File(dir, "$id.none")
        if (marker.exists() && System.currentTimeMillis() - marker.lastModified() < WEEK_MS) return null
        return network.withPermit {
            try {
                for (url in candidates(pageUrl).take(MAX_TRIES)) {
                    val bytes = runCatching { fetch(url, MAX_IMAGE_BYTES).second }.getOrNull() ?: continue
                    val bmp = decode(bytes) ?: continue
                    if (bmp.width < MIN_SIZE || bmp.height < MIN_SIZE) continue
                    val f = File(dir, "$id.img")
                    File(dir, "$id.part").apply { writeBytes(bytes); renameTo(f) }
                    return@withPermit bmp
                }
                marker.writeText("")
                null
            } catch (e: IOException) {
                Log.i("Hangar", "No icon for $pageUrl right now (${e.message})")
                null // offline: try again next time the tile shows
            } catch (e: Exception) {
                Log.w("Hangar", "Bad icon data for $pageUrl", e)
                null
            }
        }
    }

    /** Icon addresses from the page, biggest first, then the usual fixed location. */
    private fun candidates(pageUrl: String): List<String> {
        val (finalUrl, html) = fetch(pageUrl, MAX_PAGE_BYTES)
        val page = String(html, Charsets.UTF_8)
        val base = URL(finalUrl)
        val found = mutableListOf<Pair<String, Int>>()

        for (tag in LINK_TAG.findAll(page)) {
            val attrs = attributes(tag.value)
            val rel = attrs["rel"]?.lowercase() ?: continue
            val href = attrs["href"]?.takeIf { it.isNotBlank() && !it.startsWith("data:") } ?: continue
            val url = resolve(base, href) ?: continue
            when {
                rel.split(' ').contains("manifest") -> found += manifestIcons(url)
                "icon" in rel -> {
                    // apple-touch-icon is 180 px when it doesn't say.
                    val size = sizeOf(attrs["sizes"]) ?: if ("apple-touch-icon" in rel) 180 else 32
                    found += url to size
                }
            }
        }
        val fallback = resolve(base, "/apple-touch-icon.png")
        return (found.filterNot { it.first.lowercase().substringBefore('?').endsWith(".svg") }
            .sortedByDescending { it.second }.map { it.first } + listOfNotNull(fallback))
            .distinct()
    }

    private fun manifestIcons(manifestUrl: String): List<Pair<String, Int>> = try {
        val base = URL(manifestUrl)
        val icons = JSONObject(String(fetch(manifestUrl, MAX_PAGE_BYTES).second)).optJSONArray("icons")
        (0 until (icons?.length() ?: 0)).mapNotNull { i ->
            val icon = icons!!.optJSONObject(i) ?: return@mapNotNull null
            if ("svg" in icon.optString("type")) return@mapNotNull null
            val url = resolve(base, icon.optString("src")) ?: return@mapNotNull null
            url to (sizeOf(icon.optString("sizes")) ?: 0)
        }
    } catch (e: Exception) {
        emptyList()
    }

    /**
     * GETs [url], following up to five redirects (including http to https, which
     * HttpURLConnection won't), and returns the final address with at most [limit] bytes of body.
     */
    private fun fetch(url: String, limit: Int): Pair<String, ByteArray> {
        var current = url
        repeat(5) {
            val parsed = URL(current)
            if (parsed.protocol != "https" && parsed.protocol != "http") throw IOException("Not a web address")
            val conn = parsed.openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 8000
            conn.readTimeout = 15000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    current = resolve(parsed, conn.getHeaderField("Location") ?: throw IOException("Redirect to nowhere"))
                        ?: throw IOException("Bad redirect")
                    return@repeat
                }
                if (code != 200) throw IOException("HTTP $code")
                return current to conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    while (out.size() < limit) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_SIDE) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private companion object {
        val LINK_TAG = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
        val ATTR = Regex("([a-zA-Z-]+)\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))")
        val SIZE = Regex("(\\d+)\\s*[xX]\\s*\\d+")

        /** A tag's attributes; only one of the three value groups (", ' or bare) ever matches. */
        fun attributes(tag: String): Map<String, String> = ATTR.findAll(tag).associate { m ->
            val (name, _, dq, sq, bare) = m.destructured
            name.lowercase() to (dq + sq + bare).replace("&amp;", "&")
        }

        /** The largest side listed in a sizes attribute ("32x32 192x192"), or null for "any" or none. */
        fun sizeOf(sizes: String?): Int? = sizes?.let { s -> SIZE.findAll(s).maxOfOrNull { it.groupValues[1].toInt() } }

        fun resolve(base: URL, href: String): String? = try {
            URL(base, href.trim()).takeIf { it.protocol == "https" || it.protocol == "http" }?.toString()
        } catch (e: Exception) {
            null
        }

        const val MIN_SIZE = 64
        const val MAX_SIDE = 512
        const val MAX_TRIES = 5
        const val MAX_PAGE_BYTES = 1024 * 1024
        const val MAX_IMAGE_BYTES = 2 * 1024 * 1024
        const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
        // A desktop browser's, like the Quest Browser sends: with a phone one, sites such as YouTube
        // redirect to a mobile page that lists only a tiny favicon.
        const val USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
    }
}
