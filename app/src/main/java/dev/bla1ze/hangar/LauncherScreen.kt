package dev.bla1ze.hangar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Filter chips are keyed by string so the choice survives recomposition: "g:<name>" is a custom group. */
private object Filter {
    const val ALL = "all"
    const val FAV = "fav"
    const val VR = "vr"
    const val PANEL = "2d"
    const val SIDE = "side"
    const val WEB = "web"
    const val HIDDEN = "hidden"
    fun group(name: String) = "g:$name"
}

@Composable
fun LauncherScreen(state: UiState, actions: Actions) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var focus by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<LaunchableApp?>(null) }
    var groupMenu by remember { mutableStateOf<String?>(null) }
    var newGroup by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var addWebsite by remember { mutableStateOf(false) }

    // A deleted or renamed group, or an emptied Hidden list, falls back to All.
    if (filter.startsWith("g:") && filter.removePrefix("g:") !in state.groups) filter = Filter.ALL
    if (filter == Filter.HIDDEN && state.hiddenInstalled == 0) filter = Filter.ALL

    // The back arrow in Horizon's window bar steps back through Hangar first: clear the search,
    // then return to All. On the plain All view it does what Horizon does for any app.
    BackHandler(enabled = query.isNotEmpty() || filter != Filter.ALL) {
        if (query.isNotEmpty()) query = "" else filter = Filter.ALL
    }

    val apps = state.apps ?: emptyList()
    val hasWeb = apps.any { it.kind == AppKind.WEB }
    if (filter == Filter.WEB && !hasWeb) filter = Filter.ALL
    val q = query.trim()
    val shown = remember(state, q, filter) {
        apps.filter { app ->
            val pkg = app.packageName
            val isHidden = pkg in state.hidden
            when {
                filter == Filter.HIDDEN -> isHidden
                isHidden -> false
                q.isNotEmpty() -> state.labelOf(app).contains(q, true) || app.label.contains(q, true)
                filter == Filter.ALL -> true
                filter == Filter.FAV -> pkg in state.favorites
                filter == Filter.VR -> app.kind == AppKind.VR
                filter == Filter.PANEL -> app.kind == AppKind.PANEL
                filter == Filter.SIDE -> app.sideloaded
                filter == Filter.WEB -> app.kind == AppKind.WEB
                else -> pkg in (state.groups[filter.removePrefix("g:")] ?: emptySet())
            }
        }.let { sortApps(it, state) }
    }
    val showHero = filter == Filter.ALL && q.isEmpty() && state.recent.isNotEmpty()

    Box(Modifier.fillMaxSize()) {
        Backdrop(focus ?: state.recent.firstOrNull()?.packageName ?: shown.firstOrNull()?.packageName)

        Column(Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, top = 22.dp)) {
            TopBar(
                state = state,
                query = query,
                onQuery = { query = it },
                onGo = { shown.firstOrNull()?.let(actions::launch) },
                onSettings = { showSettings = true },
                actions = actions,
            )
            Spacer(Modifier.height(16.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val chips = buildList {
                    add(Filter.ALL to "All")
                    add(Filter.FAV to "Favorites")
                    add(Filter.VR to "VR")
                    add(Filter.PANEL to "2D")
                    add(Filter.SIDE to "Sideloaded")
                    if (hasWeb) add(Filter.WEB to "Websites")
                    state.groups.keys.forEach { add(Filter.group(it) to it) }
                }
                items(chips, key = { it.first }) { (key, label) ->
                    val groupName = key.takeIf { it.startsWith("g:") }?.removePrefix("g:")
                    Chip(
                        label = label,
                        selected = filter == key && q.isEmpty(),
                        onClick = { filter = key; query = "" },
                        onLongClick = groupName?.let { { groupMenu = it } },
                    )
                }
                item(key = "new") { Chip("New group", selected = false, icon = Icons.Filled.Add, onClick = { newGroup = true }) }
                item(key = "addweb") { Chip("Website", selected = false, icon = Icons.Filled.Add, onClick = { addWebsite = true }) }
                if (state.hiddenInstalled > 0) {
                    item(key = Filter.HIDDEN) {
                        Chip(
                            "Hidden · ${state.hiddenInstalled}",
                            selected = filter == Filter.HIDDEN && q.isEmpty(),
                            dim = true,
                            onClick = { filter = Filter.HIDDEN; query = "" },
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))

            when {
                state.apps == null -> Message("Loading your library…")
                shown.isEmpty() -> Message(emptyMessage(state, q, filter))
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(tileWidth(state).dp),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 32.dp, start = 4.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    if (showHero) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "hero") {
                            HeroCard(state, onHover = { focus = it }, onLaunch = actions::launch, onLongClick = { menuFor = it })
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }, key = "title") {
                        SectionTitle(sectionTitle(state, q, filter), shown.size)
                    }
                    items(shown, key = { it.packageName }) { app ->
                        AppCard(
                            app = app,
                            label = state.labelOf(app),
                            favorite = app.packageName in state.favorites,
                            onHover = { if (it) focus = app.packageName },
                            onClick = { actions.launch(app) },
                            onLongClick = { menuFor = app },
                            style = state.tileStyle,
                            iconSize = if (state.tileStyle == TileStyle.ICON) (state.tileSize.dp * 0.3f).toInt() else 72,
                        )
                    }
                }
            }
        }
    }

    // Look the app up again so the dialog reflects changes made while it's open.
    menuFor?.let { app -> AppDialog(app, state, actions, onDismiss = { menuFor = null }) }
    groupMenu?.let { name ->
        GroupDialog(name, state.groupSize(name), actions, onDismiss = { groupMenu = null })
    }
    if (newGroup) {
        NameDialog(
            title = "New group",
            initial = "",
            hint = "Then hold the trigger on any app to add it.",
            confirm = "Create",
            onConfirm = { name -> actions.createGroup(name).also { if (it) filter = Filter.group(name.trim()) } },
            onDismiss = { newGroup = false },
        )
    }
    if (showSettings) SettingsDialog(state, actions, onDismiss = { showSettings = false })
    if (addWebsite) {
        WebsiteDialog(actions, onAdded = { filter = Filter.WEB; query = "" }, onDismiss = { addWebsite = false })
    }
}

/** Icon tiles are square, so they aim smaller than the wide cover-art tiles. */
private fun tileWidth(state: UiState): Int =
    if (state.tileStyle == TileStyle.ICON) (state.tileSize.dp * 0.62f).toInt() else state.tileSize.dp

private fun sortApps(list: List<LaunchableApp>, state: UiState): List<LaunchableApp> {
    val byName = compareBy<LaunchableApp> { state.labelOf(it).lowercase() }
    return when (state.sort) {
        SortOrder.AZ -> list.sortedWith(compareByDescending<LaunchableApp> { it.packageName in state.favorites }.then(byName))
        SortOrder.RECENT -> list.sortedWith(compareByDescending<LaunchableApp> { state.lastPlayed[it.packageName] ?: 0L }.then(byName))
        SortOrder.INSTALLED -> list.sortedWith(compareByDescending<LaunchableApp> { it.installedAt }.then(byName))
        // Apps with no known size (websites, or no usage access) go last.
        SortOrder.SIZE -> list.sortedWith(compareByDescending<LaunchableApp> { state.sizes[it.packageName] ?: -1L }.then(byName))
    }
}

private fun sectionTitle(state: UiState, q: String, filter: String) = when {
    q.isNotEmpty() -> "Results for \"$q\""
    filter == Filter.ALL -> "Library"
    filter == Filter.FAV -> "Favorites"
    filter == Filter.VR -> "VR games & apps"
    filter == Filter.PANEL -> "2D apps"
    filter == Filter.SIDE -> "Sideloaded"
    filter == Filter.WEB -> "Websites"
    filter == Filter.HIDDEN -> "Hidden"
    else -> filter.removePrefix("g:")
}

private fun emptyMessage(state: UiState, q: String, filter: String): String = when {
    q.isNotEmpty() -> "Nothing matches \"$q\"."
    state.apps.orEmpty().all { it.packageName in state.hidden } -> "Every app is hidden. Find them under Hidden."
    filter == Filter.FAV -> "No favorites yet. Hold the trigger on an app and star it."
    filter.startsWith("g:") -> "Nothing in ${filter.removePrefix("g:")} yet. Hold the trigger on an app and tick this group."
    else -> "Nothing here."
}

@Composable
private fun TopBar(
    state: UiState,
    query: String,
    onQuery: (String) -> Unit,
    onGo: () -> Unit,
    onSettings: () -> Unit,
    actions: Actions,
) {
    var sortOpen by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Hangar", style = MaterialTheme.typography.headlineSmall)
        Box(Modifier.padding(start = 10.dp, top = 4.dp).size(8.dp).clip(RoundedCornerShape(50)).background(HangarColors.Accent))
        Spacer(Modifier.weight(1f))
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.width(400.dp),
            singleLine = true,
            placeholder = { Text("Search ${state.apps?.count { it.packageName !in state.hidden } ?: ""} apps") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = if (query.isNotEmpty()) {
                { IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, contentDescription = "Clear search") } }
            } else null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { onGo() }),
            shape = RoundedCornerShape(50),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = HangarColors.Surface.copy(alpha = 0.7f),
                focusedContainerColor = HangarColors.Surface,
                unfocusedBorderColor = HangarColors.Line,
                focusedBorderColor = HangarColors.Accent,
            ),
        )
        Spacer(Modifier.width(12.dp))
        Box(Modifier.widthIn(min = 200.dp), contentAlignment = Alignment.CenterEnd) {
            Chip(state.sort.title, selected = false, trailingIcon = Icons.Filled.KeyboardArrowDown, onClick = { sortOpen = true })
            DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                SortOrder.entries.forEach { s ->
                    DropdownMenuItem(
                        text = { Text(s.title, color = if (s == state.sort) HangarColors.Accent else HangarColors.Text) },
                        onClick = { actions.setSort(s); sortOpen = false },
                    )
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        IconButton(onClick = onSettings) {
            Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = HangarColors.Muted)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Chip(
    label: String,
    selected: Boolean,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    dim: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    val fg = when {
        selected -> HangarColors.OnAccent
        dim -> HangarColors.Muted
        else -> HangarColors.Text
    }
    Row(
        Modifier
            .clip(shape)
            .background(if (selected) HangarColors.Accent else HangarColors.Surface.copy(alpha = 0.75f))
            .border(1.dp, if (selected) HangarColors.Accent else HangarColors.Line, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp).padding(end = 2.dp)) }
        if (icon != null) Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = fg)
        trailingIcon?.let {
            Spacer(Modifier.width(4.dp))
            Icon(it, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SectionTitle(title: String, count: Int) {
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 6.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.width(10.dp))
        Text("$count", style = MaterialTheme.typography.titleMedium, color = HangarColors.Muted, modifier = Modifier.padding(bottom = 2.dp))
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxWidth().padding(top = 120.dp), contentAlignment = Alignment.TopCenter) {
        Text(text, color = HangarColors.Muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
    }
}
