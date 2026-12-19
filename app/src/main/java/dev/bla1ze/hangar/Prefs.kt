package dev.bla1ze.hangar

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

enum class SortOrder(val title: String) { AZ("A–Z"), RECENT("Recently played"), INSTALLED("Recently installed"), SIZE("Largest") }

/** Tile width the grid aims for. */
enum class TileSize(val title: String, val dp: Int) { SMALL("Small", 180), MEDIUM("Medium", 228), LARGE("Large", 300) }

/** Wide cover art, or square app icons (no art downloaded). */
enum class TileStyle(val title: String) { BANNER("Cover art"), ICON("Icons") }

/** Panel size a 2D app opens at. DEFAULT lets the app choose. See SizedLaunchActivity. */
enum class WindowSize(val title: String) { DEFAULT("App's own size"), PHONE("Phone"), TABLET("Tablet"), WIDE("Wide") }

/** A website pinned as a tile. [id] is what favorites, groups and the rest key on. */
data class WebLink(val id: String, val name: String, val url: String, val addedAt: Long)

/** Everything Hangar remembers. All of it is local to the headset. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("hangar", Context.MODE_PRIVATE)

    init {
        // Hide Meta's helpers once, on first run of this version, so Unhide sticks afterward.
        if (sp.getInt(KEY_DEFAULTS_HIDDEN, 0) < DEFAULTS_HIDDEN_VERSION) {
            sp.edit {
                putStringSet(KEY_HIDDEN, sp.getStringSet(KEY_HIDDEN, emptySet())!! + DEFAULT_HIDDEN)
                putInt(KEY_DEFAULTS_HIDDEN, DEFAULTS_HIDDEN_VERSION)
            }
        }
    }

    var favorites: Set<String>
        get() = sp.getStringSet(KEY_FAVORITES, emptySet())!!.toSet()
        set(value) = sp.edit { putStringSet(KEY_FAVORITES, value) }

    var hidden: Set<String>
        get() = sp.getStringSet(KEY_HIDDEN, emptySet())!!.toSet()
        set(value) = sp.edit { putStringSet(KEY_HIDDEN, value) }

    /** Apps you set to show their icon instead of cover art. */
    var iconOnly: Set<String>
        get() = sp.getStringSet(KEY_ICON_ONLY, emptySet())!!.toSet()
        set(value) = sp.edit { putStringSet(KEY_ICON_ONLY, value) }

    /** Package name to the label you gave it. */
    var renames: Map<String, String>
        get() = readStringMap(KEY_RENAMES)
        set(value) = sp.edit { putString(KEY_RENAMES, JSONObject(value).toString()) }

    /** Your custom groups, in chip order: group name to the packages in it. */
    var groups: LinkedHashMap<String, Set<String>>
        get() {
            val out = LinkedHashMap<String, Set<String>>()
            val arr = JSONArray(sp.getString(KEY_GROUPS, "[]"))
            for (i in 0 until arr.length()) {
                val g = arr.getJSONObject(i)
                val pkgs = g.getJSONArray("apps")
                out[g.getString("name")] = (0 until pkgs.length()).map { pkgs.getString(it) }.toSet()
            }
            return out
        }
        set(value) {
            val arr = JSONArray()
            value.forEach { (name, pkgs) ->
                arr.put(JSONObject().put("name", name).put("apps", JSONArray(pkgs.toList())))
            }
            sp.edit { putString(KEY_GROUPS, arr.toString()) }
        }

    /** When Hangar last opened each app. Works without any special permission. */
    var launches: Map<String, Long>
        get() {
            val o = JSONObject(sp.getString(KEY_LAUNCHES, "{}")!!)
            return o.keys().asSequence().associateWith { o.getLong(it) }
        }
        set(value) = sp.edit { putString(KEY_LAUNCHES, JSONObject(value).toString()) }

    var sort: SortOrder
        get() = runCatching { SortOrder.valueOf(sp.getString(KEY_SORT, null)!!) }.getOrDefault(SortOrder.RECENT)
        set(value) = sp.edit { putString(KEY_SORT, value.name) }

    /** Off by default. See BootReceiver for what it needs to work. */
    var openOnBoot: Boolean
        get() = sp.getBoolean(KEY_OPEN_ON_BOOT, false)
        set(value) = sp.edit { putBoolean(KEY_OPEN_ON_BOOT, value) }

    var tileSize: TileSize
        get() = enumOr(KEY_TILE_SIZE, TileSize.MEDIUM)
        set(value) = sp.edit { putString(KEY_TILE_SIZE, value.name) }

    var tileStyle: TileStyle
        get() = enumOr(KEY_TILE_STYLE, TileStyle.BANNER)
        set(value) = sp.edit { putString(KEY_TILE_STYLE, value.name) }

    /** Websites pinned as tiles, oldest first. */
    var webLinks: List<WebLink>
        get() = parseWebLinks(JSONArray(sp.getString(KEY_WEB, "[]")))
        set(value) = sp.edit { putString(KEY_WEB, webLinksJson(value).toString()) }

    /** Package to the window size its 2D panel opens at. Missing means DEFAULT. */
    var windowSizes: Map<String, WindowSize>
        get() = readStringMap(KEY_WINDOW_SIZES).mapNotNull { (k, v) ->
            runCatching { k to WindowSize.valueOf(v) }.getOrNull()
        }.toMap()
        set(value) = sp.edit {
            putString(KEY_WINDOW_SIZES, JSONObject(value.mapValues { it.value.name }).toString())
        }

    /**
     * Everything above as one JSON document, for Settings > Back up. Art is left out (it's
     * downloaded again), and so are the adb grants, which belong to Android, not to Hangar.
     */
    fun exportJson(): String = JSONObject()
        .put("hangarBackup", BACKUP_VERSION)
        .put("favorites", JSONArray(favorites.toList()))
        .put("hidden", JSONArray(hidden.toList()))
        .put("iconOnly", JSONArray(iconOnly.toList()))
        .put("renames", JSONObject(renames))
        .put("groups", JSONArray(sp.getString(KEY_GROUPS, "[]")))
        .put("launches", JSONObject(sp.getString(KEY_LAUNCHES, "{}")!!))
        .put("sort", sort.name)
        .put("openOnBoot", openOnBoot)
        .put("tileSize", tileSize.name)
        .put("tileStyle", tileStyle.name)
        .put("web", webLinksJson(webLinks))
        .put("windowSizes", JSONObject(windowSizes.mapValues { it.value.name }))
        .toString(2)

    /**
     * Replaces every setting with the backup's. The whole file is read and checked first, so a
     * bad file throws and changes nothing.
     */
    fun importJson(text: String) {
        val o = JSONObject(text)
        require(o.optInt("hangarBackup", -1) in 1..BACKUP_VERSION) { "Not a Hangar backup" }
        fun strings(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
        fun obj(key: String) = o.optJSONObject(key) ?: JSONObject()
        val newFavorites = strings("favorites")
        val newHidden = strings("hidden")
        val newIconOnly = strings("iconOnly")
        val newRenames = obj("renames").let { r -> r.keys().asSequence().associateWith { r.getString(it) } }
        val newGroups = o.optJSONArray("groups") ?: JSONArray()
        for (i in 0 until newGroups.length()) newGroups.getJSONObject(i).run { getString("name"); getJSONArray("apps") }
        val newLaunches = obj("launches").let { l -> l.keys().asSequence().associateWith { l.getLong(it) } }
        val newWeb = parseWebLinks(o.optJSONArray("web") ?: JSONArray())
        val newSizes = obj("windowSizes").let { w ->
            w.keys().asSequence().mapNotNull { k -> runCatching { k to WindowSize.valueOf(w.getString(k)) }.getOrNull() }.toMap()
        }
        fun <T : Enum<T>> pick(key: String, values: Array<T>, fallback: T) =
            values.firstOrNull { it.name == o.optString(key) } ?: fallback

        // Everything parsed: now write it all at once.
        sp.edit {
            clear()
            putStringSet(KEY_FAVORITES, newFavorites)
            putStringSet(KEY_HIDDEN, newHidden)
            putInt(KEY_DEFAULTS_HIDDEN, DEFAULTS_HIDDEN_VERSION) // the backup's Hidden list wins
            putStringSet(KEY_ICON_ONLY, newIconOnly)
            putString(KEY_RENAMES, JSONObject(newRenames).toString())
            putString(KEY_GROUPS, newGroups.toString())
            putString(KEY_LAUNCHES, JSONObject(newLaunches).toString())
            putString(KEY_SORT, pick("sort", SortOrder.entries.toTypedArray(), SortOrder.RECENT).name)
            putBoolean(KEY_OPEN_ON_BOOT, o.optBoolean("openOnBoot", false))
            putString(KEY_TILE_SIZE, pick("tileSize", TileSize.entries.toTypedArray(), TileSize.MEDIUM).name)
            putString(KEY_TILE_STYLE, pick("tileStyle", TileStyle.entries.toTypedArray(), TileStyle.BANNER).name)
            putString(KEY_WEB, webLinksJson(newWeb).toString())
            putString(KEY_WINDOW_SIZES, JSONObject(newSizes.mapValues { it.value.name }).toString())
        }
    }

    private inline fun <reified T : Enum<T>> enumOr(key: String, fallback: T): T =
        runCatching { enumValueOf<T>(sp.getString(key, null)!!) }.getOrDefault(fallback)

    /**
     * Every link must be a clean http(s) address whose id is the one Hangar would give it, and no
     * two may share an id. Anything else (a hand-edited file, say) could collide with an app's
     * package name and break the grid, so it's refused.
     */
    private fun parseWebLinks(arr: JSONArray): List<WebLink> {
        val links = (0 until arr.length()).map { i ->
            val w = arr.getJSONObject(i)
            val url = w.getString("url")
            require(WebLinks.normalize(url) == url) { "Bad website address in backup" }
            val id = w.getString("id")
            require(id == WebLinks.idFor(url)) { "Bad website id in backup" }
            WebLink(id, w.getString("name"), url, w.optLong("addedAt"))
        }
        require(links.distinctBy { it.id }.size == links.size) { "Duplicate website in backup" }
        return links
    }

    private fun webLinksJson(list: List<WebLink>) = JSONArray().apply {
        list.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url).put("addedAt", it.addedAt)) }
    }

    private fun readStringMap(key: String): Map<String, String> {
        val o = JSONObject(sp.getString(key, "{}")!!)
        return o.keys().asSequence().associateWith { o.getString(it) }
    }

    private companion object {
        const val KEY_FAVORITES = "favorites"
        const val KEY_HIDDEN = "hidden"
        const val KEY_DEFAULTS_HIDDEN = "defaults_hidden"
        const val KEY_ICON_ONLY = "icon_only"

        /**
         * Meta helpers that list as apps but aren't worth a tile: Tabula Viewer is a stub behind
         * Link, and the QR code reader opens from Quick Settings. Raise the version to hide more.
         */
        val DEFAULT_HIDDEN = setOf("com.meta.linktabula.viewer", "com.oculus.os.qrcodereader")
        const val DEFAULTS_HIDDEN_VERSION = 1
        const val KEY_RENAMES = "renames"
        const val KEY_GROUPS = "groups"
        const val KEY_LAUNCHES = "launches"
        const val KEY_SORT = "sort"
        const val KEY_OPEN_ON_BOOT = "open_on_boot"
        const val KEY_TILE_SIZE = "tile_size"
        const val KEY_TILE_STYLE = "tile_style"
        const val KEY_WEB = "web_links"
        const val KEY_WINDOW_SIZES = "window_sizes"
        const val BACKUP_VERSION = 1
    }
}
