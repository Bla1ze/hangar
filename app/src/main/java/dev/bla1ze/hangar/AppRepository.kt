package dev.bla1ze.hangar

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

enum class AppKind { VR, PANEL, WEB }

data class LaunchableApp(
    val packageName: String,
    val label: String,
    val kind: AppKind,
    /** Package that installed it, as Android reports it (null for adb installs and preloads). */
    val installer: String?,
    val isSystem: Boolean,
    /** When it was first installed (milliseconds), for the "Recently installed" sort. */
    val installedAt: Long = 0,
    /** Only for website shortcuts (kind WEB), whose packageName is a "web:" id. */
    val url: String? = null,
    /** The app's own name looked like a file name ([AppRepository.looksRaw]), so [label] is a stand-in. */
    val rawName: Boolean = false,
) {
    /**
     * Best guess at "you sideloaded this": not a system app, and installed by adb, a package
     * installer, SideQuest, or nothing. Store installs report a Meta installer package.
     * Unverified on a real 3S: long-press an app to see its installer and check.
     */
    val sideloaded: Boolean
        get() = kind != AppKind.WEB && !isSystem && (installer == null || installer in SIDELOAD_INSTALLERS ||
            installer.contains("sidequest", ignoreCase = true))

    companion object {
        private val SIDELOAD_INSTALLERS = setOf(
            "com.android.shell",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
        )
    }
}

object AppRepository {
    private const val VR_CATEGORY = "com.oculus.intent.category.VR"
    private const val PANEL_CATEGORY = "com.oculus.intent.category.2D"

    /** System plumbing that shows up as launchable but is not something you'd open from a grid. */
    private val HIDDEN_PACKAGES = setOf(
        "android",
        "com.oculus.vrshell",
        "com.oculus.vrshell.desktop",
        "com.oculus.systemux",
        "com.oculus.shellenv",
        "com.oculus.panelapp.library",
        "com.oculus.panelapp.kiosk",
        "com.oculus.globalsearch",
        "com.oculus.guardiansetup",
        "com.oculus.firsttimenux",
        "com.oculus.os.voidactivity",
        "com.oculus.os.clearactivity",
        "com.oculus.voidactivity",
        "com.oculus.systemactivities",
        "com.oculus.systempermissions",
        "com.meta.horizon.simulator.swm", // Spatial Simulator's own window manager
    )

    fun load(context: Context): List<LaunchableApp> {
        val pm = context.packageManager
        val packages = linkedSetOf<String>()
        for (category in listOf(Intent.CATEGORY_LAUNCHER, VR_CATEGORY, PANEL_CATEGORY)) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(category)
            pm.queryIntentActivities(query, 0).mapTo(packages) { it.activityInfo.packageName }
        }
        packages.remove(context.packageName)
        packages.removeAll(HIDDEN_PACKAGES)

        return packages.mapNotNull { pkg ->
            val info = try {
                pm.getApplicationInfo(pkg, PackageManager.GET_META_DATA)
            } catch (_: PackageManager.NameNotFoundException) {
                return@mapNotNull null
            }
            if (!info.enabled) return@mapNotNull null
            // Skip apps whose launch screen is private to the system (Settings on Horizon OS):
            // a tile that can never open is worse than no tile.
            val launchable = LaunchableApp(pkg, "", AppKind.PANEL, null, isSystem = false)
            val target = launchIntent(context, launchable)?.let { pm.resolveActivity(it, 0) }
            if (target == null || !target.activityInfo.exported) return@mapNotNull null
            val own = pm.getApplicationLabel(info).toString().trim()
            val raw = looksRaw(own, pkg)
            LaunchableApp(
                packageName = pkg,
                label = if (raw) tidy(own, pkg) else own,
                rawName = raw,
                kind = if (isVr(pm, info)) AppKind.VR else AppKind.PANEL,
                installer = installerOf(pm, pkg),
                isSystem = info.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                installedAt = runCatching { pm.getPackageInfo(pkg, 0).firstInstallTime }.getOrDefault(0L),
            )
        }.sortedBy { it.label.lowercase() }
    }

    /**
     * True for names nobody wrote for people: empty, the package name (what Android shows when an
     * app declares none, like Hyperscape Capture), or squashed words like "BladeAndSorcery". One
     * capital in the middle is fine ("YouTube", "WhatsApp").
     */
    fun looksRaw(label: String, pkg: String): Boolean {
        if (label.isBlank() || label == pkg) return true
        if (label.any { it.isWhitespace() }) return false
        if ('.' in label || '_' in label) return true
        return label.zipWithNext().count { (a, b) -> a.isLowerCase() && b.isUpperCase() } >= 2
    }

    /** Until a store name arrives: "BladeAndSorcery" to "Blade And Sorcery", a package to its last part. */
    fun tidy(label: String, pkg: String): String {
        val base = label.takeIf { it.isNotBlank() && it != pkg } ?: pkg.substringAfterLast('.')
        return base.replace('_', ' ').replace('.', ' ')
            .replace(Regex("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])"), " ")
            .trim().replaceFirstChar { it.uppercase() }
    }

    private fun isVr(pm: PackageManager, info: ApplicationInfo): Boolean {
        val meta = info.metaData
        if (meta != null && (meta.containsKey("com.oculus.ossplash") ||
                meta.containsKey("com.oculus.intent.category.VR"))) return true
        // Judge by the activity that actually opens. Some 2D apps also carry side activities in the
        // VR category (Browser has WebXR ones, Settings a fallback home), and those don't count.
        val vrIntent = Intent(Intent.ACTION_MAIN).addCategory(VR_CATEGORY).setPackage(info.packageName)
        val vrActivities = pm.queryIntentActivities(vrIntent, 0).map { it.activityInfo.name }
        if (vrActivities.isEmpty()) return false
        val launchActivity = pm.getLaunchIntentForPackage(info.packageName)?.component?.className
            ?: return true // no regular launcher entry: it only opens as VR
        return launchActivity in vrActivities
    }

    private fun installerOf(pm: PackageManager, pkg: String): String? = try {
        pm.getInstallSourceInfo(pkg).installingPackageName
    } catch (_: Exception) {
        null
    }

    /**
     * The icon the app actually declares: its launch screen's own icon first (Horizon OS Settings
     * has one only there), then the app's. Null when it declares none: several Meta system apps
     * (QR code reader, Link, Tabula Viewer) don't, and Android's stand-in draws as a black square.
     */
    /**
     * Meta apps that declare no icon of their own, drawn with a Material Symbol instead, on a
     * fixed color. Apps not listed here that have no icon get their first letter.
     */
    val KNOWN_ICONS: Map<String, Pair<Int, Long>> = mapOf(
        "com.oculus.xrstreamingclient" to (R.drawable.ic_known_link to 0xFF3B2F8FL), // Link
        "com.oculus.os.qrcodereader" to (R.drawable.ic_known_qr to 0xFF1E6B66L),
        "com.meta.linktabula.viewer" to (R.drawable.ic_known_tabula to 0xFF3A4A5CL),
    )

    fun icon(context: Context, pkg: String): Drawable? {
        val pm = context.packageManager
        val activity = pm.getLaunchIntentForPackage(pkg)?.let { pm.resolveActivity(it, 0)?.activityInfo }
        if (activity != null && activity.icon != 0) return activity.loadIcon(pm)
        val app = try {
            pm.getApplicationInfo(pkg, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        }
        return if (app.icon != 0) app.loadIcon(pm) else null
    }

    /**
     * Intent that opens the app. VR games that only declare the Oculus VR category (no LAUNCHER)
     * get an explicit component. Horizon OS handles the hand-off from our panel to the game.
     */
    fun launchIntent(context: Context, app: LaunchableApp): Intent? {
        val pm = context.packageManager
        val intent = pm.getLaunchIntentForPackage(app.packageName) ?: run {
            val vr = Intent(Intent.ACTION_MAIN).addCategory(VR_CATEGORY).setPackage(app.packageName)
            pm.resolveActivity(vr, 0)?.activityInfo?.let {
                Intent(Intent.ACTION_MAIN).setComponent(ComponentName(it.packageName, it.name))
            }
        } ?: return null
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
