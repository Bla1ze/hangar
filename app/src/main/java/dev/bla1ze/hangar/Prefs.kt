package dev.bla1ze.hangar

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

enum class SortOrder(val title: String) { AZ("A–Z"), RECENT("Recently played"), INSTALLED("Recently installed") }

/** Everything Hangar remembers. All of it is local to the headset. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("hangar", Context.MODE_PRIVATE)

    var favorites: Set<String>
        get() = sp.getStringSet(KEY_FAVORITES, emptySet())!!.toSet()
        set(value) = sp.edit { putStringSet(KEY_FAVORITES, value) }

    var hidden: Set<String>
        get() = sp.getStringSet(KEY_HIDDEN, emptySet())!!.toSet()
        set(value) = sp.edit { putStringSet(KEY_HIDDEN, value) }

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

    private fun readStringMap(key: String): Map<String, String> {
        val o = JSONObject(sp.getString(key, "{}")!!)
        return o.keys().asSequence().associateWith { o.getString(it) }
    }

    private companion object {
        const val KEY_FAVORITES = "favorites"
        const val KEY_HIDDEN = "hidden"
        const val KEY_RENAMES = "renames"
        const val KEY_GROUPS = "groups"
        const val KEY_LAUNCHES = "launches"
        const val KEY_SORT = "sort"
        const val KEY_OPEN_ON_BOOT = "open_on_boot"
    }
}
