package dev.bla1ze.hangar

/** Everything the screen draws from. MainActivity owns it and saves changes through Prefs. */
data class UiState(
    val apps: List<LaunchableApp>? = null,
    val favorites: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    val renames: Map<String, String> = emptyMap(),
    val groups: Map<String, Set<String>> = emptyMap(),
    /** Most recent use per package: Hangar's own launches merged with Android usage stats. */
    val lastPlayed: Map<String, Long> = emptyMap(),
    val sort: SortOrder = SortOrder.RECENT,
    val openOnBoot: Boolean = false,
    val canStartFromBackground: Boolean = false,
    val hasUsageAccess: Boolean = false,
    val tileSize: TileSize = TileSize.MEDIUM,
    val tileStyle: TileStyle = TileStyle.BANNER,
    val windowSizes: Map<String, WindowSize> = emptyMap(),
    /** Apps set to show their icon instead of cover art. */
    val iconOnly: Set<String> = emptySet(),
    /** Bytes per package (needs usage access; empty without it). */
    val sizes: Map<String, Long> = emptyMap(),
    val space: Storage.Space? = null,
) {
    fun labelOf(app: LaunchableApp) = renames[app.packageName] ?: app.label

    private val keys: Set<String> get() = apps.orEmpty().mapTo(HashSet()) { it.packageName }

    /**
     * Hidden apps that are still installed. Settings for uninstalled apps are kept, so a reinstall
     * gets its name, groups and so on back, but they aren't counted.
     */
    val hiddenInstalled: Int get() = keys.let { k -> hidden.count { it in k } }

    fun groupSize(name: String): Int = keys.let { k -> groups[name].orEmpty().count { it in k } }

    /** Visible apps (not hidden), most recently played first. */
    val recent: List<LaunchableApp>
        get() = (apps ?: emptyList())
            .filter { it.packageName !in hidden && (lastPlayed[it.packageName] ?: 0) > 0 }
            .sortedByDescending { lastPlayed[it.packageName] }
}

interface Actions {
    fun launch(app: LaunchableApp)
    fun toggleFavorite(app: LaunchableApp)
    fun setHidden(app: LaunchableApp, hidden: Boolean)
    /** A blank or unchanged name goes back to the app's own label. */
    fun rename(app: LaunchableApp, name: String)
    fun setInGroup(app: LaunchableApp, group: String, member: Boolean)
    /** Returns false if the name is blank or already used. */
    fun createGroup(name: String): Boolean
    fun renameGroup(old: String, new: String): Boolean
    fun deleteGroup(name: String)
    fun setSort(sort: SortOrder)
    fun setOpenOnBoot(on: Boolean)
    fun openAppInfo(app: LaunchableApp)
    fun uninstall(app: LaunchableApp)
    fun setWindowSize(app: LaunchableApp, size: WindowSize)
    fun setIconOnly(app: LaunchableApp, on: Boolean)
    /** Returns an error to show, or null when the shortcut was added. */
    fun addWebsite(name: String, url: String): String?
    fun removeWebsite(app: LaunchableApp)
    fun setTileSize(size: TileSize)
    fun setTileStyle(style: TileStyle)
    fun exportBackup()
    fun importBackup()
}
