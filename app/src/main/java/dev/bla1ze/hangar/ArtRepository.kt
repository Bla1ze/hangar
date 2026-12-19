package dev.bla1ze.hangar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

enum class ArtKind(val field: String) { BANNER("landscape"), HERO("hero") }

/**
 * Cover art from MetaMetadata (github.com/threethan/MetaMetadata), a community-kept, daily-updated
 * set of Quest Store and SideQuest art, one JSON file per package.
 *
 * Its image links are signed and expire after a few days, so a link is never stored. The image
 * bytes are saved once to filesDir/art/<package>.<kind>, and the JSON is only fetched when no
 * saved image exists. Packages with no entry are remembered for a week, so a sideloaded APK
 * doesn't cost a request on every launch.
 *
 * Images are saved at the most Hangar ever draws ([MAX_WIDTH] wide) as WebP, not as downloaded,
 * and [prune] drops the art of apps that are gone, so the folder only holds what's on screen.
 *
 * Some entries (System Utilities, for one) link Meta's unfilled store template: a peach gradient
 * reading "Cover Landscape Image 16:9". [isPlaceholder] spots those, and the tile shows the app
 * icon instead.
 */
class ArtRepository(context: Context) {
    private val dir = File(context.filesDir, "art").apply { mkdirs() }
    private val network = Semaphore(4)
    private val locks = HashMap<String, Mutex>()
    private val memory = object : LruCache<String, Bitmap>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    suspend fun load(pkg: String, kind: ArtKind): Bitmap? {
        val key = "$pkg.${kind.field}"
        memory.get(key)?.let { return it }
        return lockFor(key).withLock {
            memory.get(key) ?: withContext(Dispatchers.IO) {
                (cached(pkg, kind) ?: download(pkg, kind))?.also { memory.put(key, it) }
            }
        }
    }

    private fun lockFor(key: String) = synchronized(locks) { locks.getOrPut(key) { Mutex() } }

    private fun file(pkg: String, kind: ArtKind) = File(dir, "$pkg.${kind.field}")
    private fun missingMarker(pkg: String) = File(dir, "$pkg.none")
    private fun placeholderMarker(pkg: String, kind: ArtKind) = File(dir, "$pkg.${kind.field}.none")

    /**
     * The store's name for [pkg] ("Blade & Sorcery: Nomad"), for apps whose own name looks raw.
     * Saved next to the art as <package>.name, so it's fetched once.
     */
    suspend fun storeName(pkg: String): String? = withContext(Dispatchers.IO) {
        val f = File(dir, "$pkg.name")
        lockFor(f.name).withLock {
            if (f.exists()) return@withLock f.readText().ifBlank { null }
            if (fresh(missingMarker(pkg))) return@withLock null
            network.withPermit {
                try {
                    val json = fetch("$BASE$pkg.json")
                    if (json == null) {
                        missingMarker(pkg).writeText("")
                        return@withPermit null
                    }
                    val name = JSONObject(String(json)).optString("name").trim()
                    f.writeText(name)
                    name.ifBlank { null }
                } catch (e: IOException) {
                    null // offline: the tidied name stands until the next scan
                } catch (e: Exception) {
                    Log.w("Hangar", "Bad name data for $pkg", e)
                    null
                }
            }
        }
    }

    private fun cached(pkg: String, kind: ArtKind): Bitmap? {
        val f = file(pkg, kind)
        if (!f.exists()) return null
        val bmp = decode(f) ?: run { f.delete(); return null } // a corrupt file gets fetched again
        if (!isPlaceholder(bmp)) return bmp
        f.delete() // saved before placeholders were spotted
        placeholderMarker(pkg, kind).writeText("")
        return null
    }

    private fun fresh(marker: File) =
        marker.exists() && System.currentTimeMillis() - marker.lastModified() < WEEK_MS

    private suspend fun download(pkg: String, kind: ArtKind): Bitmap? {
        val marker = missingMarker(pkg)
        if (fresh(marker) || fresh(placeholderMarker(pkg, kind))) return null
        return network.withPermit {
            try {
                val json = fetch("$BASE$pkg.json")
                if (json == null) {
                    marker.writeText("") // not in MetaMetadata (most sideloaded apps)
                    return@withPermit null
                }
                val url = JSONObject(String(json)).optString(kind.field).takeIf { it.startsWith("https://") }
                    ?: return@withPermit null
                val bytes = fetch(url) ?: return@withPermit null
                val f = file(pkg, kind)
                val raw = File(dir, "${f.name}.part")
                raw.writeBytes(bytes)
                val bmp = decode(raw) ?: run { raw.delete(); return@withPermit null }
                if (isPlaceholder(bmp)) {
                    raw.delete()
                    placeholderMarker(pkg, kind).writeText("") // checked again in a week, in case it's filled in
                    Log.i("Hangar", "Skipped placeholder ${kind.field} art for $pkg")
                    return@withPermit null
                }
                save(bmp, f)
                raw.delete()
                bmp
            } catch (e: IOException) {
                Log.i("Hangar", "No art for $pkg right now (${e.message})")
                null // offline or a hiccup: try again next time the tile shows
            } catch (e: Exception) {
                Log.w("Hangar", "Bad art data for $pkg", e)
                null
            }
        }
    }

    /** The body on 200, null on 404, and an IOException for anything else so it's retried later. */
    private fun fetch(url: String): ByteArray? {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 15000
        try {
            return when (conn.responseCode) {
                200 -> conn.inputStream.use { it.readBytes() }
                404 -> null
                else -> throw IOException("HTTP ${conn.responseCode}")
            }
        } finally {
            conn.disconnect()
        }
    }

    /** Writes [bmp] to [f] as WebP, through a temporary file so a half-written image is never read. */
    private fun save(bmp: Bitmap, f: File) {
        val tmp = File(dir, "${f.name}.webp-part")
        FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.WEBP_LOSSY, QUALITY, it) }
        tmp.renameTo(f)
    }

    /**
     * Shrinks art saved before images were resized (anything that isn't WebP yet). Cheap to call
     * on every launch: files that are already WebP cost one 12-byte read.
     */
    suspend fun compactAll() = withContext(Dispatchers.IO) {
        dir.listFiles()?.filter {
            it.isFile && it.length() > 0 && !it.name.endsWith("part") && !it.name.endsWith(".name") && !isWebp(it)
        }?.forEach { f ->
            lockFor(f.name).withLock {
                if (!f.exists() || isWebp(f)) return@withLock
                val before = f.length()
                val bmp = decode(f) ?: return@withLock
                save(bmp, f)
                Log.i("Hangar", "Shrank ${f.name}: ${before / 1024} KB to ${f.length() / 1024} KB")
            }
        }
    }

    /** Removes saved art (and "no art" markers) for packages not in [keep]. */
    suspend fun prune(keep: Set<String>) = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { f ->
            val pkg = f.name.substringBeforeLast('.').removeSuffix(".landscape").removeSuffix(".hero")
            if (pkg !in keep) {
                lockFor(f.name).withLock { f.delete() }
                Log.i("Hangar", "Dropped art for $pkg (no longer installed)")
            }
        }
        memory.snapshot().keys.filter { it.substringBeforeLast('.') !in keep }.forEach(memory::remove)
    }

    fun bytesUsed(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

    /** Deletes all saved art; tiles download it again as they show. */
    suspend fun clear() = withContext(Dispatchers.IO) {
        memory.evictAll()
        dir.listFiles()?.forEach { f -> lockFor(f.name).withLock { f.delete() } }
    }

    private fun isWebp(f: File): Boolean = try {
        val head = ByteArray(12)
        f.inputStream().use { it.read(head) } == 12 &&
            String(head, 0, 4, Charsets.US_ASCII) == "RIFF" && String(head, 8, 4, Charsets.US_ASCII) == "WEBP"
    } catch (e: IOException) {
        false
    }

    /**
     * True for Meta's template art: almost every pixel is its peach gradient or the white label
     * text. Measured on 32x32: placeholders score 100% peach, real art at most 1%.
     */
    private fun isPlaceholder(bmp: Bitmap): Boolean {
        val small = bmp.scale(32, 32)
        val px = IntArray(32 * 32)
        small.getPixels(px, 0, 32, 0, 0, 32, 32)
        if (small !== bmp) small.recycle()
        var peach = 0
        var white = 0
        for (c in px) {
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            if (r >= 235 && g >= 235 && b >= 235) white++
            else if (r >= 230 && g in 130..225 && b in 60..205 && r - g >= 25 && g - b >= 10) peach++
        }
        return peach >= px.size * 0.6 && peach + white >= px.size * 0.95
    }

    private fun decode(f: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_WIDTH) sample *= 2
        val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        if (bmp.width <= MAX_WIDTH) return bmp
        val height = (bmp.height.toLong() * MAX_WIDTH / bmp.width).toInt().coerceAtLeast(1)
        return bmp.scale(MAX_WIDTH, height).also { if (it !== bmp) bmp.recycle() }
    }

    private companion object {
        const val BASE = "https://raw.githubusercontent.com/threethan/MetaMetadata/main/data/common/"
        const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
        const val MAX_WIDTH = 1280
        const val QUALITY = 82
    }
}
