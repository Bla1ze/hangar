package dev.bla1ze.hangar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.border
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Everything you can do to one app: opened by holding the trigger on its tile. */
@Composable
fun AppDialog(app: LaunchableApp, state: UiState, actions: Actions, onDismiss: () -> Unit) {
    var renaming by remember { mutableStateOf(false) }
    var newGroup by remember { mutableStateOf(false) }
    val pkg = app.packageName
    val favorite = pkg in state.favorites
    val hidden = pkg in state.hidden
    val renamed = pkg in state.renames

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(24.dp), color = HangarColors.Surface, modifier = Modifier.width(560.dp)) {
            Column(Modifier.heightIn(max = 680.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 6f)) {
                    ArtBox(pkg, ArtKind.HERO, Modifier.matchParentSize(), iconSize = 88, label = state.labelOf(app))
                }
                Column(Modifier.padding(24.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(state.labelOf(app), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f, fill = false))
                        Spacer(Modifier.width(10.dp))
                        KindTag(app.kind)
                    }
                    if (renamed) Text("Originally \"${app.label}\"", color = HangarColors.Muted, fontSize = 13.sp)
                    state.sizes[pkg]?.let { bytes ->
                        Text(
                            "Uses ${Storage.format(LocalContext.current, bytes)}",
                            style = MaterialTheme.typography.titleSmall, color = HangarColors.Accent,
                        )
                    }
                    Text(
                        if (app.kind == AppKind.WEB) app.url.orEmpty()
                        else "$pkg · installed by ${app.installer ?: "adb or preinstalled"}",
                        color = HangarColors.Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                    )
                    Spacer(Modifier.height(16.dp))

                    ActionRow(Icons.Filled.PlayArrow, if (app.kind == AppKind.WEB) "Open" else "Play") { onDismiss(); actions.launch(app) }
                    ActionRow(Icons.Filled.Star, if (favorite) "Remove from Favorites" else "Add to Favorites", accent = favorite) {
                        actions.toggleFavorite(app)
                    }
                    ActionRow(Icons.Filled.Edit, "Rename") { renaming = true }
                    if (app.kind != AppKind.WEB) {
                        val iconOnly = pkg in state.iconOnly
                        ActionRow(
                            ImageVector.vectorResource(R.drawable.ic_art_toggle),
                            if (iconOnly) "Use cover art" else "Use icon instead of art",
                        ) { actions.setIconOnly(app, !iconOnly) }
                    }
                    ActionRow(if (hidden) Icons.Filled.Refresh else Icons.Filled.Close, if (hidden) "Unhide" else "Hide") {
                        actions.setHidden(app, !hidden); onDismiss()
                    }
                    if (app.kind == AppKind.WEB) {
                        ActionRow(Icons.Filled.Delete, "Remove shortcut") { onDismiss(); actions.removeWebsite(app) }
                    } else {
                        ActionRow(Icons.Filled.Info, "App info") { onDismiss(); actions.openAppInfo(app) }
                        if (!app.isSystem) {
                            ActionRow(Icons.Filled.Delete, "Uninstall…") { onDismiss(); actions.uninstall(app) }
                        }
                    }
                    if (app.kind == AppKind.PANEL) {
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = HangarColors.Line)
                        Spacer(Modifier.height(12.dp))
                        Text("Window size", style = MaterialTheme.typography.titleMedium)
                        Text("When opened from Hangar. Some apps always pick their own size.", color = HangarColors.Muted, fontSize = 13.sp)
                        Spacer(Modifier.height(8.dp))
                        Segmented(
                            WindowSize.entries, state.windowSizes[pkg] ?: WindowSize.DEFAULT, { it.title },
                        ) { actions.setWindowSize(app, it) }
                    }

                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = HangarColors.Line)
                    Spacer(Modifier.height(12.dp))
                    Text("Groups", style = MaterialTheme.typography.titleMedium)
                    state.groups.forEach { (name, members) ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable { actions.setInGroup(app, name, pkg !in members) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = pkg in members, onCheckedChange = { actions.setInGroup(app, name, it) })
                            Text(name)
                        }
                    }
                    ActionRow(Icons.Filled.Add, "New group…") { newGroup = true }
                }
            }
                // Outside the scrolling part, so Done is always reachable.
                Row(Modifier.fillMaxWidth().padding(end = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Done") }
                }
            }
        }
    }

    if (renaming) {
        NameDialog(
            title = "Rename",
            initial = state.labelOf(app),
            hint = "Leave it blank to go back to \"${app.label}\".",
            confirm = "Save",
            onConfirm = { actions.rename(app, it); true },
            onDismiss = { renaming = false },
        )
    }
    if (newGroup) {
        NameDialog(
            title = "New group",
            initial = "",
            hint = "${state.labelOf(app)} will be added to it.",
            confirm = "Create",
            onConfirm = { name ->
                actions.createGroup(name).also { if (it) actions.setInGroup(app, name.trim(), true) }
            },
            onDismiss = { newGroup = false },
        )
    }
}

@Composable
private fun ActionRow(icon: ImageVector, label: String, accent: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (accent) HangarColors.Accent else HangarColors.Muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/** One text field: used for renaming apps, and creating or renaming groups. */
@Composable
fun NameDialog(
    title: String,
    initial: String,
    hint: String?,
    confirm: String,
    onConfirm: (String) -> Boolean,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HangarColors.Surface,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = false },
                    singleLine = true,
                    isError = error,
                    shape = RoundedCornerShape(12.dp),
                )
                when {
                    error -> Text("That name is empty or already used.", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    hint != null -> Text(hint, color = HangarColors.Muted, fontSize = 13.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (onConfirm(text)) onDismiss() else error = true }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Opened by holding the trigger on a group's chip. */
@Composable
fun GroupDialog(name: String, size: Int, actions: Actions, onDismiss: () -> Unit) {
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HangarColors.Surface,
        title = { Text(name) },
        text = {
            Column {
                Text("$size ${if (size == 1) "app" else "apps"}. Add apps by holding the trigger on them.", color = HangarColors.Muted)
                Spacer(Modifier.height(12.dp))
                ActionRow(Icons.Filled.Edit, "Rename group") { renaming = true }
                ActionRow(Icons.Filled.Close, if (confirmDelete) "Tap again to delete (the apps stay)" else "Delete group", accent = confirmDelete) {
                    if (confirmDelete) { actions.deleteGroup(name); onDismiss() } else confirmDelete = true
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
    if (renaming) {
        NameDialog("Rename group", name, null, "Save", { actions.renameGroup(name, it) }, { renaming = false; onDismiss() })
    }
}

@Composable
fun SettingsDialog(state: UiState, actions: Actions, onDismiss: () -> Unit) {
    var confirmRestore by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HangarColors.Surface,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text("Settings") },
        text = {
            Column(Modifier.widthIn(max = 520.dp).heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                state.space?.let { StorageMeter(it, state.hasUsageAccess) }
                SavedArt()
                Spacer(Modifier.height(18.dp))
                Text("Tiles", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Segmented(TileStyle.entries, state.tileStyle, { it.title }, onPick = actions::setTileStyle)
                Spacer(Modifier.height(8.dp))
                Segmented(TileSize.entries, state.tileSize, { it.title }, onPick = actions::setTileSize)
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Open on boot", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Opens Hangar once after the headset starts. It doesn't touch the Meta button, Navigator, or the system bar.",
                            color = HangarColors.Muted, fontSize = 13.sp,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = state.openOnBoot, onCheckedChange = actions::setOpenOnBoot)
                }
                if (state.openOnBoot && !state.canStartFromBackground) {
                    AdbHint("Android won't let Hangar open itself until you run this once over USB:",
                        "adb shell appops set dev.bla1ze.hangar SYSTEM_ALERT_WINDOW allow")
                }
                Spacer(Modifier.height(18.dp))
                Text("Recently played", style = MaterialTheme.typography.titleMedium)
                if (state.hasUsageAccess) {
                    Text("Using Android's usage history, so games opened from anywhere count.", color = HangarColors.Muted, fontSize = 13.sp)
                } else {
                    Text("Only counts games opened from Hangar.", color = HangarColors.Muted, fontSize = 13.sp)
                    AdbHint("To include games opened from anywhere, run this once over USB:",
                        "adb shell appops set dev.bla1ze.hangar GET_USAGE_STATS allow")
                }
                Spacer(Modifier.height(18.dp))
                Text("Cover art", style = MaterialTheme.typography.titleMedium)
                Text(
                    "From MetaMetadata on GitHub (community-kept Quest Store and SideQuest art). Only package names are sent, and each image is downloaded once.",
                    color = HangarColors.Muted, fontSize = 13.sp,
                )
                Spacer(Modifier.height(18.dp))
                Text("Backup", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Favorites, hidden apps, names, groups, websites, window sizes and these settings, as one file. " +
                        "The adb permissions above aren't included; run them again after a reset.",
                    color = HangarColors.Muted, fontSize = 13.sp,
                )
                ActionRow(Icons.Filled.Share, "Back up to a file…") { actions.exportBackup() }
                ActionRow(
                    Icons.Filled.Refresh,
                    if (confirmRestore) "Tap again: this replaces your current setup" else "Restore from a file…",
                    accent = confirmRestore,
                ) {
                    if (confirmRestore) { confirmRestore = false; actions.importBackup() } else confirmRestore = true
                }
            }
        },
    )
}

/** How much the saved cover art and site icons take, with a button to delete them. */
@Composable
private fun SavedArt() {
    val images = LocalImages.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var cleared by remember { mutableStateOf(false) }
    val bytes by produceState<Long?>(null, refresh) {
        value = withContext(Dispatchers.IO) { images.art.bytesUsed() + images.sites.bytesUsed() }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                "Cover art and site icons: " + (bytes?.let { Storage.format(context, it) } ?: "…"),
                color = HangarColors.Muted, fontSize = 13.sp,
            )
            Text(
                if (cleared) "Cleared. Images download again as tiles show."
                else "Art for uninstalled apps is removed on its own.",
                color = HangarColors.Muted, fontSize = 13.sp,
            )
        }
        TextButton(
            enabled = (bytes ?: 0L) > 0L,
            onClick = {
                scope.launch {
                    images.art.clear()
                    images.sites.clear()
                    cleared = true
                    refresh++
                }
            },
        ) { Text("Clear") }
    }
}

/** Free space on the headset as a bar, with a hint about per-app sizes. */
@Composable
private fun StorageMeter(space: Storage.Space, hasUsageAccess: Boolean) {
    val context = LocalContext.current
    val used = (space.total - space.free).coerceAtLeast(0)
    val fraction = if (space.total > 0) used.toFloat() / space.total else 0f
    // Under a tenth free is when installs start failing: show it in the error color.
    val low = space.total > 0 && space.free < space.total / 10
    Text("Storage", style = MaterialTheme.typography.titleMedium)
    Text(
        "${Storage.format(context, space.free)} free of ${Storage.format(context, space.total)}",
        color = if (low) MaterialTheme.colorScheme.error else HangarColors.Muted, fontSize = 13.sp,
    )
    Spacer(Modifier.height(6.dp))
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(HangarColors.SurfaceHigh)) {
        Box(
            Modifier.fillMaxWidth(fraction).height(8.dp).clip(RoundedCornerShape(50))
                .background(if (low) MaterialTheme.colorScheme.error else HangarColors.Accent)
        )
    }
    Text(
        if (hasUsageAccess) "Sort by Largest to see what's taking the space. Each app's size is in its hold menu."
        else "App sizes need the usage access grant under Recently played below.",
        color = HangarColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
    )
}

/** A row of choices, one picked. Used for window size and the tile options. */
@Composable
fun <T> Segmented(options: List<T>, selected: T, title: (T) -> String, onPick: (T) -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { option ->
            val on = option == selected
            Text(
                title(option),
                style = MaterialTheme.typography.labelLarge,
                color = if (on) HangarColors.OnAccent else HangarColors.Text,
                modifier = Modifier
                    .clip(shape)
                    .background(if (on) HangarColors.Accent else HangarColors.SurfaceHigh)
                    .border(1.dp, if (on) HangarColors.Accent else HangarColors.Line, shape)
                    .clickable { onPick(option) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/** Pin a website as a tile. Opened from the "Website" chip. */
@Composable
fun WebsiteDialog(actions: Actions, onAdded: () -> Unit, onDismiss: () -> Unit) {
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    fun add(n: String, u: String) {
        error = actions.addWebsite(n, u)
        if (error == null) { onAdded(); onDismiss() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HangarColors.Surface,
        title = { Text("Add a website") },
        text = {
            Column(Modifier.widthIn(max = 480.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; error = null },
                    label = { Text("Address") },
                    placeholder = { Text("youtube.com") },
                    singleLine = true,
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    shape = RoundedCornerShape(12.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
                Spacer(Modifier.height(14.dp))
                Text("Or pick one", color = HangarColors.Muted, fontSize = 13.sp)
                WebLinks.SUGGESTIONS.forEach { (n, u) ->
                    ActionRow(Icons.Filled.Add, n) { add(n, u) }
                }
                Text("Opens in the Quest Browser.", color = HangarColors.Muted, fontSize = 13.sp)
            }
        },
        confirmButton = { TextButton(onClick = { add(name, url) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AdbHint(lead: String, command: String) {
    Spacer(Modifier.height(8.dp))
    Text(lead, color = HangarColors.Accent, fontSize = 13.sp)
    Text(
        command,
        fontFamily = FontFamily.Monospace, fontSize = 12.sp,
        modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).background(HangarColors.Ink).padding(8.dp),
    )
}
