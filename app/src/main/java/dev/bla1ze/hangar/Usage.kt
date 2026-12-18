package dev.bla1ze.hangar

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process

/**
 * When each app was last in use, from Android's usage stats. Needs usage access, granted once over
 * USB (Settings isn't open to other apps on Horizon OS, so there's no in-headset switch):
 *   adb shell appops set dev.bla1ze.hangar GET_USAGE_STATS allow
 * Without it this returns nothing, and "Recently played" falls back to Hangar's own launch history.
 */
object Usage {
    fun hasAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    fun lastUsed(context: Context): Map<String, Long> {
        if (!hasAccess(context)) return emptyMap()
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        return usm.queryAndAggregateUsageStats(now - YEAR_MS, now)
            .mapValues { it.value.lastTimeUsed }
            .filterValues { it > 0 }
    }

    private const val YEAR_MS = 365L * 24 * 60 * 60 * 1000
}
