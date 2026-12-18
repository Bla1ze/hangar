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
import java.io.File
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

    private fun cached(pkg: String, kind: ArtKind): Bitmap? {
        val f = file(pkg, kind)
        if (!f.exists()) return null
        return decode(f) ?: run { f.delete(); null } // a corrupt file gets fetched again
    }

    private suspend fun download(pkg: String, kind: ArtKind): Bitmap? {
        val marker = missingMarker(pkg)
        if (marker.exists() && System.currentTimeMillis() - marker.lastModified() < WEEK_MS) return null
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
                val tmp = File(dir, "${f.name}.part")
                tmp.writeBytes(bytes)
                tmp.renameTo(f)
                decode(f)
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

    private fun decode(f: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_WIDTH) sample *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private companion object {
        const val BASE = "https://raw.githubusercontent.com/threethan/MetaMetadata/main/data/common/"
        const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
        const val MAX_WIDTH = 1280
    }
}
