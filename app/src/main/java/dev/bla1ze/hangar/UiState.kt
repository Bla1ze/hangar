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
) {
    fun labelOf(app: LaunchableApp) = renames[app.packageName] ?: app.label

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
}
