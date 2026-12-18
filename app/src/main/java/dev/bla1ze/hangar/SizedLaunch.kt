package dev.bla1ze.hangar

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log

/**
 * Opens a 2D app at a chosen panel size.
 *
 * Horizon OS sizes a panel from the <layout> of the activity that starts its task. Each subclass
 * below declares a size in the manifest and runs in its own task (its own taskAffinity, so it
 * never touches Hangar's own panel). It starts the app inside that same task, so the app takes
 * over the sized panel, and then gets out of the way.
 *
 * Apps that insist on their own task (launchMode singleTask or singleInstance) ignore this and
 * open at their usual size.
 */
@SuppressLint("CustomSplashScreen") // not a splash screen: it shows nothing and hands off at once
abstract class SizedLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra(EXTRA_PACKAGE)
        val target = pkg?.let { packageManager.getLaunchIntentForPackage(it) }
        if (target != null) {
            // No NEW_TASK: the app joins this task and inherits its panel.
            target.flags = 0
            try {
                startActivity(target)
            } catch (e: Exception) {
                Log.w("Hangar", "Sized launch of $pkg failed", e)
            }
        }
        finish()
    }

    companion object {
        const val EXTRA_PACKAGE = "dev.bla1ze.hangar.PACKAGE"

        fun intent(context: Context, pkg: String, size: WindowSize): Intent? {
            val cls = when (size) {
                WindowSize.DEFAULT -> return null
                WindowSize.PHONE -> SizedLaunchPhone::class.java
                WindowSize.TABLET -> SizedLaunchTablet::class.java
                WindowSize.WIDE -> SizedLaunchWide::class.java
            }
            return Intent(context, cls)
                .putExtra(EXTRA_PACKAGE, pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        }
    }
}

class SizedLaunchPhone : SizedLaunchActivity()
class SizedLaunchTablet : SizedLaunchActivity()
class SizedLaunchWide : SizedLaunchActivity()
