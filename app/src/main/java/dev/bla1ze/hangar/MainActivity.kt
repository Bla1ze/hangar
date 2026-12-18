package dev.bla1ze.hangar

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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

class MainActivity : ComponentActivity(), Actions {
    private lateinit var prefs: Prefs
    private lateinit var images: Images
    private var state by mutableStateOf(UiState())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        images = Images(this)
        state = state.copy(
            favorites = prefs.favorites,
            hidden = prefs.hidden,
            renames = prefs.renames,
            groups = prefs.groups,
            sort = prefs.sort,
            openOnBoot = prefs.openOnBoot,
        )
        setContent {
            CompositionLocalProvider(LocalImages provides images) {
                HangarTheme {
                    // Default text color for everything not inside a Surface.
                    CompositionLocalProvider(LocalContentColor provides HangarColors.Text) { LauncherScreen(state, this) }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Rescan every time the panel comes back, so installs, uninstalls and play history stay current.
        lifecycleScope.launch {
            val (apps, usage) = withContext(Dispatchers.IO) {
                AppRepository.load(this@MainActivity) to Usage.lastUsed(this@MainActivity)
            }
            state = state.copy(
                apps = apps,
                lastPlayed = merge(prefs.launches, usage),
                canStartFromBackground = Settings.canDrawOverlays(this@MainActivity),
                hasUsageAccess = Usage.hasAccess(this@MainActivity),
            )
        }
    }

    private fun merge(a: Map<String, Long>, b: Map<String, Long>): Map<String, Long> =
        (a.keys + b.keys).associateWith { maxOf(a[it] ?: 0L, b[it] ?: 0L) } - packageName

    override fun launch(app: LaunchableApp) {
        val intent = AppRepository.launchIntent(this, app)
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
}
