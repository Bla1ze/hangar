package dev.bla1ze.hangar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Opens Hangar after the headset boots, only when "Open on boot" is on.
 *
 * Android blocks most apps from starting an activity from the background. An app allowed to
 * "display over other apps" is exempt, so this needs, once, over USB:
 *   adb shell appops set dev.bla1ze.hangar SYSTEM_ALERT_WINDOW allow
 * Hangar never actually draws an overlay; the permission only lifts that start restriction.
 * Not yet tested on a real 3S.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!Prefs(context).openOnBoot) return
        try {
            context.startActivity(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            Log.w("Hangar", "Open on boot was refused", e)
        }
    }
}
