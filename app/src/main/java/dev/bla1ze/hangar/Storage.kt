package dev.bla1ze.hangar

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Process
import android.os.storage.StorageManager
import android.text.format.Formatter
import android.util.Log

/** Space on the headset and what each app takes up. */
object Storage {
    data class Space(val free: Long, val total: Long)

    /** Free and total space on the headset's storage. Needs no permission. */
    fun space(context: Context): Space? = try {
        val stats = context.getSystemService(StorageStatsManager::class.java)
        Space(stats.getFreeBytes(StorageManager.UUID_DEFAULT), stats.getTotalBytes(StorageManager.UUID_DEFAULT))
    } catch (e: Exception) {
        Log.w("Hangar", "No storage totals", e)
        null
    }

    /**
     * Bytes used per package: the app itself (including a game's OBB files), its data and its
     * cache. Reading other apps' sizes needs usage access (the same adb grant as Recently played);
     * without it this returns an empty map.
     */
    fun appSizes(context: Context, packages: Collection<String>): Map<String, Long> {
        if (!Usage.hasAccess(context)) return emptyMap()
        val stats = context.getSystemService(StorageStatsManager::class.java)
        val user = Process.myUserHandle()
        return packages.mapNotNull { pkg ->
            try {
                val s = stats.queryStatsForPackage(StorageManager.UUID_DEFAULT, pkg, user)
                pkg to (s.appBytes + s.dataBytes + s.cacheBytes)
            } catch (_: Exception) {
                null // uninstalled mid-scan, or not visible to us
            }
        }.toMap()
    }

    fun format(context: Context, bytes: Long): String = Formatter.formatShortFileSize(context, bytes)
}
