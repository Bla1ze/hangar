package dev.bla1ze.hangar

import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

class MainActivity : ComponentActivity(), Actions {
    private lateinit var prefs: Prefs
    private lateinit var images: Images
    private var state by mutableStateOf(UiState())
    /** Installed apps from the last scan. Website shortcuts are added on top in [publishApps]. */
    private var installed: List<LaunchableApp>? = null

    private val exportDoc = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(::writeBackup)
    }
    private val importDoc = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::readBackup)
    }

    /** Rescan when apps are installed or removed, even if this panel never left the screen. */
    private val packageWatcher = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = rescan()
        override fun onPackageAdded(packageName: String, user: UserHandle) = rescan()
        override fun onPackageChanged(packageName: String, user: UserHandle) = rescan()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = rescan()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = rescan()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        images = Images(this)
        lifecycleScope.launch { images.art.compactAll() }
        loadPrefs()
        setContent {
            CompositionLocalProvider(LocalImages provides images, LocalIconOnly provides state.iconOnly) {
                HangarTheme {
                    // Default text color for everything not inside a Surface.
                    CompositionLocalProvider(LocalContentColor provides HangarColors.Text) { LauncherScreen(state, this) }
                }
            }
        }
    }

    private fun loadPrefs() {
        state = state.copy(
            favorites = prefs.favorites,
            hidden = prefs.hidden,
            renames = prefs.renames,
            groups = prefs.groups,
            sort = prefs.sort,
            openOnBoot = prefs.openOnBoot,
            tileSize = prefs.tileSize,
            tileStyle = prefs.tileStyle,
            windowSizes = prefs.windowSizes,
            iconOnly = prefs.iconOnly,
            lastPlayed = merge(prefs.launches, state.lastPlayed),
        )
        publishApps()
    }

    override fun onStart() {
        super.onStart()
        getSystemService(LauncherApps::class.java).registerCallback(packageWatcher, Handler(Looper.getMainLooper()))
    }

    override fun onStop() {
        getSystemService(LauncherApps::class.java).unregisterCallback(packageWatcher)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Also rescan whenever the panel comes back, so play history stays current.
        rescan()
    }

    private fun rescan() {
        lifecycleScope.launch {
            val (apps, usage) = withContext(Dispatchers.IO) {
                AppRepository.load(this@MainActivity) to Usage.lastUsed(this@MainActivity)
            }
            installed = apps
            // Drop art for apps that are gone. An empty scan is a glitch, not "everything was removed".
            if (apps.isNotEmpty()) launch { images.art.prune(apps.mapTo(HashSet()) { it.packageName }) }
            state = state.copy(
                lastPlayed = merge(prefs.launches, usage),
                canStartFromBackground = Settings.canDrawOverlays(this@MainActivity),
                hasUsageAccess = Usage.hasAccess(this@MainActivity),
            )
            publishApps()
            // Apps with raw names ("BladeAndSorcery") get their store name, once it's fetched.
            launch {
                val better = withContext(Dispatchers.IO) {
                    apps.filter { it.rawName }.mapNotNull { a -> images.art.storeName(a.packageName)?.let { a.packageName to it } }.toMap()
                }
                if (better.isEmpty()) return@launch
                installed = installed?.map { a -> better[a.packageName]?.let { a.copy(label = it) } ?: a }
                publishApps()
            }
            // Sizes take a moment per app, so they fill in after the grid is up.
            val (sizes, space) = withContext(Dispatchers.IO) {
                Storage.appSizes(this@MainActivity, apps.map { it.packageName }) to Storage.space(this@MainActivity)
            }
            state = state.copy(sizes = sizes, space = space)
        }
    }

    private fun publishApps() {
        val apps = installed ?: return
        val links = prefs.webLinks
        images.siteUrls = links.associate { it.id to it.url }
        lifecycleScope.launch { images.sites.prune(links.mapTo(HashSet()) { it.id }) }
        state = state.copy(apps = apps + links.map(WebLinks::toApp))
    }

    /** The Quest Browser when it's there, otherwise whatever handles web links. */
    private fun webIntent(url: String): Intent {
        val view = Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val browser = Intent(view).setPackage("com.oculus.browser")
        return if (browser.resolveActivity(packageManager) != null) browser else view
    }

    private fun merge(a: Map<String, Long>, b: Map<String, Long>): Map<String, Long> =
        (a.keys + b.keys).associateWith { maxOf(a[it] ?: 0L, b[it] ?: 0L) } - packageName

    override fun launch(app: LaunchableApp) {
        val intent = when {
            app.kind == AppKind.WEB -> webIntent(app.url ?: return)
            app.kind == AppKind.PANEL ->
                SizedLaunchActivity.intent(this, app.packageName, state.windowSizes[app.packageName] ?: WindowSize.DEFAULT)
                    ?: AppRepository.launchIntent(this, app)
            else -> AppRepository.launchIntent(this, app)
        }
        if (intent == null) {
            Toast.makeText(this, "${app.label} has nothing to open", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(intent)
            val now = System.currentTimeMillis()
            prefs.launches = prefs.launches + (app.packageName to now)
            state = state.copy(lastPlayed = state.lastPlayed + (app.packageName to now))
        } catch (e: Exception) {
            // ActivityNotFoundException, or SecurityException for a screen other apps may not open.
            Log.w("Hangar", "Couldn't open ${app.packageName}", e)
            Toast.makeText(this, "Couldn't open ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun toggleFavorite(app: LaunchableApp) {
        val pkg = app.packageName
        val favorites = if (pkg in state.favorites) state.favorites - pkg else state.favorites + pkg
        prefs.favorites = favorites
        state = state.copy(favorites = favorites)
    }

    override fun setHidden(app: LaunchableApp, hidden: Boolean) {
        val set = if (hidden) state.hidden + app.packageName else state.hidden - app.packageName
        prefs.hidden = set
        state = state.copy(hidden = set)
        if (hidden) Toast.makeText(this, "${state.labelOf(app)} hidden. It's under Hidden.", Toast.LENGTH_SHORT).show()
    }

    override fun rename(app: LaunchableApp, name: String) {
        val clean = name.trim()
        val renames = if (clean.isEmpty() || clean == app.label) state.renames - app.packageName
        else state.renames + (app.packageName to clean)
        prefs.renames = renames
        state = state.copy(renames = renames)
    }

    override fun setInGroup(app: LaunchableApp, group: String, member: Boolean) {
        val members = state.groups[group] ?: return
        saveGroups(LinkedHashMap(state.groups).apply {
            put(group, if (member) members + app.packageName else members - app.packageName)
        })
    }

    override fun createGroup(name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty() || clean in state.groups) return false
        saveGroups(LinkedHashMap(state.groups).apply { put(clean, emptySet()) })
        return true
    }

    override fun renameGroup(old: String, new: String): Boolean {
        val clean = new.trim()
        if (clean == old) return true
        if (clean.isEmpty() || clean in state.groups) return false
        // Rebuild so the group keeps its place in the chip row.
        saveGroups(LinkedHashMap(state.groups.mapKeys { (k, _) -> if (k == old) clean else k }))
        return true
    }

    override fun deleteGroup(name: String) {
        saveGroups(LinkedHashMap(state.groups).apply { remove(name) })
    }

    private fun saveGroups(groups: LinkedHashMap<String, Set<String>>) {
        prefs.groups = groups
        state = state.copy(groups = groups)
    }

    override fun setSort(sort: SortOrder) {
        prefs.sort = sort
        state = state.copy(sort = sort)
    }

    override fun setOpenOnBoot(on: Boolean) {
        prefs.openOnBoot = on
        state = state.copy(openOnBoot = on)
    }

    override fun openAppInfo(app: LaunchableApp) {
        try {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${app.packageName}".toUri())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            Toast.makeText(this, "App info isn't available here", Toast.LENGTH_SHORT).show()
        }
    }

    override fun uninstall(app: LaunchableApp) {
        try {
            // Android asks for confirmation itself; the tile goes away when the package watcher fires.
            startActivity(
                Intent(Intent.ACTION_DELETE, "package:${app.packageName}".toUri())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            Log.w("Hangar", "Couldn't start uninstall of ${app.packageName}", e)
            Toast.makeText(this, "Couldn't uninstall ${state.labelOf(app)} from here. Try App info.", Toast.LENGTH_LONG).show()
        }
    }

    override fun setWindowSize(app: LaunchableApp, size: WindowSize) {
        val sizes = if (size == WindowSize.DEFAULT) state.windowSizes - app.packageName
        else state.windowSizes + (app.packageName to size)
        prefs.windowSizes = sizes
        state = state.copy(windowSizes = sizes)
    }

    override fun setIconOnly(app: LaunchableApp, on: Boolean) {
        val set = if (on) state.iconOnly + app.packageName else state.iconOnly - app.packageName
        prefs.iconOnly = set
        state = state.copy(iconOnly = set)
    }

    override fun addWebsite(name: String, url: String): String? {
        val clean = WebLinks.normalize(url) ?: return "Enter a web address, like youtube.com."
        val id = WebLinks.idFor(clean)
        val links = prefs.webLinks
        if (links.any { it.id == id }) return "That site is already pinned."
        val label = name.trim().ifEmpty { WebLinks.defaultName(clean) }
        prefs.webLinks = links + WebLink(id, label, clean, System.currentTimeMillis())
        publishApps()
        return null
    }

    override fun removeWebsite(app: LaunchableApp) {
        prefs.webLinks = prefs.webLinks.filterNot { it.id == app.packageName }
        images.sites.forget(app.packageName)
        publishApps()
        Toast.makeText(this, "Removed ${state.labelOf(app)}", Toast.LENGTH_SHORT).show()
    }

    override fun setTileSize(size: TileSize) {
        prefs.tileSize = size
        state = state.copy(tileSize = size)
    }

    override fun setTileStyle(style: TileStyle) {
        prefs.tileStyle = style
        state = state.copy(tileStyle = style)
    }

    override fun exportBackup() = launchPicker { exportDoc.launch("hangar-backup-${LocalDate.now()}.json") }

    override fun importBackup() = launchPicker { importDoc.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }

    private fun launchPicker(open: () -> Unit) {
        try {
            open()
        } catch (e: Exception) {
            Log.w("Hangar", "No file picker", e)
            Toast.makeText(this, "This headset has no file picker to save or open backups.", Toast.LENGTH_LONG).show()
        }
    }

    private fun writeBackup(uri: Uri) {
        val json = prefs.exportJson()
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) } }
                    .onFailure { Log.w("Hangar", "Backup failed", it) }.isSuccess
            }
            Toast.makeText(this@MainActivity, if (ok) "Backup saved" else "Couldn't save the backup", Toast.LENGTH_SHORT).show()
        }
    }

    private fun readBackup(uri: Uri) {
        lifecycleScope.launch {
            val message = withContext(Dispatchers.IO) {
                val text = try {
                    contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                } catch (e: Exception) {
                    Log.w("Hangar", "Restore: can't read file", e)
                    return@withContext "Couldn't open that file. Nothing changed."
                }
                try {
                    require(text.size < 2_000_000) { "File too large" }
                    prefs.importJson(String(text))
                    null
                } catch (e: Exception) {
                    Log.w("Hangar", "Restore failed", e)
                    "That isn't a Hangar backup. Nothing changed."
                }
            }
            if (message == null) loadPrefs()
            Toast.makeText(this@MainActivity, message ?: "Settings restored", Toast.LENGTH_LONG).show()
        }
    }
}
