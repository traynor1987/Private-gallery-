package uk.co.traynor.privategallery.home2

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.BorderStroke
import uk.co.traynor.privategallery.core.home2.NovaCoreApp
import uk.co.traynor.privategallery.ui.novaPanel
import uk.co.traynor.privategallery.ui.novaScene

internal enum class WorkspaceAppGroup(val label: String) {
    SHORTCUTS("Shortcuts & folders"),
    MEDIA("Gallery & media"),
    PRODUCTIVITY("Productivity"),
    PRIVACY("Privacy & security"),
    WEB("Web & private apps"),
    WELLBEING("Health & wellbeing"),
    TOOLS("Utilities"),
    GAMES("Games"),
    LABS("Labs"),
}

internal data class WorkspaceAppItem(
    val route: String,
    val title: String,
    val detail: String,
    val group: WorkspaceAppGroup,
    val app: LaunchApp? = null,
    val icon: ImageVector = Icons.Default.Apps,
    val badge: String? = null,
    val enabled: Boolean = true,
    val hasOptions: Boolean = false,
    val searchTerms: List<String> = emptyList(),
) {
    fun matches(query: String): Boolean = query.trim().split(Regex("\\s+")).all { term ->
        (listOf(title, detail, group.label, badge.orEmpty()) + searchTerms).any { it.contains(term, ignoreCase = true) }
    }
}

private data class WorkspaceAppDescription(val group: WorkspaceAppGroup, val detail: String)
private fun appDescription(group: WorkspaceAppGroup, detail: String) = WorkspaceAppDescription(group, detail)

private val workspaceAppDescriptions = mapOf(
    "photos" to appDescription(WorkspaceAppGroup.MEDIA, "Browse photos and videos"),
    "downloads" to appDescription(WorkspaceAppGroup.MEDIA, "Review downloaded files in this space"),
    "vault" to appDescription(WorkspaceAppGroup.MEDIA, "Open encrypted photos and videos"),
    "camera" to appDescription(WorkspaceAppGroup.MEDIA, "Capture media directly to this space"),
    "editor" to appDescription(WorkspaceAppGroup.MEDIA, "Choose an image to edit"),
    "ai-edit" to appDescription(WorkspaceAppGroup.MEDIA, "Choose an image to open AI editing"),
    "trash" to appDescription(WorkspaceAppGroup.MEDIA, "Review and restore recently deleted media"),
    "collections" to appDescription(WorkspaceAppGroup.MEDIA, "Browse your encrypted albums"),
    "favourites" to appDescription(WorkspaceAppGroup.MEDIA, "Open your favourite media"),
    "evidence" to appDescription(WorkspaceAppGroup.PRIVACY, "Review protected records in this space"),
    "native-settings" to appDescription(WorkspaceAppGroup.PRIVACY, "Manage security and preferences for this space"),
    "backup" to appDescription(WorkspaceAppGroup.PRIVACY, "Create or restore encrypted backups"),
    "browser-v1" to appDescription(WorkspaceAppGroup.WEB, "Open the browser for this space"),
    "private-apps" to appDescription(WorkspaceAppGroup.WEB, "Manage saved private web apps"),
    "hidden-tor" to appDescription(WorkspaceAppGroup.WEB, "Browse over the isolated Tor connection"),
    "store" to appDescription(WorkspaceAppGroup.WEB, "Find official web shortcuts and Nova apps"),
    "chat" to appDescription(WorkspaceAppGroup.WEB, "Preview the experimental chat integration"),
    "mind" to appDescription(WorkspaceAppGroup.WELLBEING, "Open your wellbeing tools"),
    "calm" to appDescription(WorkspaceAppGroup.WELLBEING, "Start your preferred calm activity"),
    "sanctuary" to appDescription(WorkspaceAppGroup.WELLBEING, "Open focus and wellbeing modes"),
    "nova-calculator" to appDescription(WorkspaceAppGroup.TOOLS, "Calculate and convert"),
    "widgets" to appDescription(WorkspaceAppGroup.TOOLS, "Manage your workspace widgets"),
    "search" to appDescription(WorkspaceAppGroup.TOOLS, "Find apps, tools and workspace content"),
    "wallpaper" to appDescription(WorkspaceAppGroup.TOOLS, "Choose a wallpaper for this space"),
    "settings" to appDescription(WorkspaceAppGroup.TOOLS, "Manage shortcuts, layout and Home preferences"),
    "arcade" to appDescription(WorkspaceAppGroup.GAMES, "Browse the NovaOS game collection"),
    "arcade-2048" to appDescription(WorkspaceAppGroup.GAMES, "Merge tiles to reach 2048"),
    "arcade-sudoku" to appDescription(WorkspaceAppGroup.GAMES, "Play the number puzzle"),
    "arcade-snake" to appDescription(WorkspaceAppGroup.GAMES, "Guide the snake and collect food"),
    NovaCoreApp.FILES.route to appDescription(WorkspaceAppGroup.PRODUCTIVITY, "Browse documents in this space"),
    NovaCoreApp.NOTES.route to appDescription(WorkspaceAppGroup.PRODUCTIVITY, "Open your private notebooks"),
    NovaCoreApp.TASKS.route to appDescription(WorkspaceAppGroup.PRODUCTIVITY, "Manage tasks and reminders"),
    NovaCoreApp.CALENDAR.route to appDescription(WorkspaceAppGroup.PRODUCTIVITY, "Review your events"),
    NovaCoreApp.CLIPBOARD.route to appDescription(WorkspaceAppGroup.PRODUCTIVITY, "Find your saved snippets"),
)

private val hiddenNetworkRoutes = setOf("browser-v1", "hidden-tor", "private-apps")

/** Mirrors the local Home inventory. Hidden private sites remain in their existing browser-owned library. */
internal fun workspaceLibraryItems(
    apps: List<LaunchApp>,
    localProfile: Profile,
    hidden: Boolean,
    hiddenNetworking: Boolean,
    projectedProfile: Profile = localProfile,
): List<WorkspaceAppItem> {
    val allowed = apps.filter { app ->
        if (hidden) app.website == null && app.id !in setOf("chat", "store")
        else app.id != "hidden-tor"
    }
    val entries = allowed.map { app ->
        val description = when {
            app.website != null -> appDescription(WorkspaceAppGroup.WEB, "Saved private web app")
            else -> workspaceAppDescriptions[app.id] ?: appDescription(WorkspaceAppGroup.TOOLS, "")
        }
        val isBeta = app.id in setOf("chat", "hidden-tor", "browser-v1")
        val enabled = !hidden || hiddenNetworking || app.id !in hiddenNetworkRoutes
        val title = when (app.id) {
            "photos" -> "Device Gallery"
            "vault" -> if (hidden) "Hidden Gallery" else "Private Gallery"
            "settings" -> "Home layout tools"
            else -> app.name.removeSuffix(" · Beta")
        }
        WorkspaceAppItem(app.id, title,
            if (enabled) description.detail else "Unavailable in this edition", description.group,
            app, badge = if (isBeta) "Beta" else null, enabled = enabled, hasOptions = enabled,
            searchTerms = listOfNotNull(app.website?.category))
    }.associateBy { it.route }
    val folders = (localProfile.folders + projectedProfile.folders).distinctBy { it.id }
        .filter { folder -> folder.apps.any(entries::containsKey) }
        .map { folder ->
            val members = folder.apps.mapNotNull(entries::get)
            WorkspaceAppItem(folder.id, folder.name, "${members.size} apps", WorkspaceAppGroup.SHORTCUTS,
                icon = Icons.Default.Folder, hasOptions = localProfile.folders.any { it.id == folder.id },
                searchTerms = members.map { it.title })
        }
    val shortcutIds = (projectedProfile.dock + projectedProfile.pages.flatten() +
        localProfile.dock + localProfile.pages.flatten()).distinct()
    val shortcuts = shortcutIds.mapNotNull(entries::get).map { it.copy(group = WorkspaceAppGroup.SHORTCUTS) }
    val orderedApps = (localProfile.drawerOrder + entries.keys).distinct().mapNotNull(entries::get)
    val labs = if (hidden) emptyList() else listOf(
        WorkspaceAppItem("visual-catalogue", "NovaOS Labs", "Browse concepts and design previews", WorkspaceAppGroup.LABS,
            icon = Icons.Default.Science),
        WorkspaceAppItem("visual:health", "Health & Mind", "Review your local health and wellbeing tools",
            WorkspaceAppGroup.WELLBEING, icon = Icons.Default.FavoriteBorder),
    ) + visualModules.map {
        WorkspaceAppItem("workspace-concept:${it.id}", it.title, it.subtitle, WorkspaceAppGroup.LABS,
            icon = it.icon, badge = "Concept")
    }
    val hiddenMedia = if (hidden) listOf(
        WorkspaceAppItem("workspace-primary-gallery", "Primary Gallery", "Authenticate to transfer media into this space",
            WorkspaceAppGroup.MEDIA, icon = Icons.Default.Lock),
        WorkspaceAppItem("workspace-favourite-settings", "Favourite Photo", "Manage your favourite photo shortcut",
            WorkspaceAppGroup.MEDIA, icon = Icons.Default.FavoriteBorder),
    ) else emptyList()
    val navigationTools = listOf(
        WorkspaceAppItem("workspace-recents", "Recent apps", "Resume apps opened in this space", WorkspaceAppGroup.TOOLS,
            icon = Icons.Default.ViewWeek),
        WorkspaceAppItem("workspace-quick-panel", "Quick panel", "Open workspace tools and controls", WorkspaceAppGroup.TOOLS,
            icon = Icons.Default.Tune),
        WorkspaceAppItem("workspace-events", "Nova events", "Review events in this space", WorkspaceAppGroup.TOOLS,
            icon = Icons.Default.NotificationsNone),
        WorkspaceAppItem("shell-settings", "Navigation & multitasking", "Manage navigation and workspace shortcuts",
            WorkspaceAppGroup.TOOLS, icon = Icons.Default.DashboardCustomize),
    )
    return shortcuts + folders + orderedApps + hiddenMedia + navigationTools + labs
}

@Composable
internal fun WorkspaceAppLibrary(
    items: List<WorkspaceAppItem>,
    query: String,
    onQueryChange: (String) -> Unit,
    category: WorkspaceAppGroup?,
    onCategoryChange: (WorkspaceAppGroup?) -> Unit,
    active: Boolean,
    onLaunch: (String) -> Unit,
    onOptions: (String) -> Unit,
    onCreateFolder: () -> Unit,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState(),
) {
    val focusManager = LocalFocusManager.current
    Column(Modifier.fillMaxSize().novaScene().statusBarsPadding().padding(horizontal = 16.dp)
        .testTag("workspace-app-library"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Apps", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            OutlinedIconButton(onClick = onCreateFolder, enabled = active) {
                Icon(Icons.Default.CreateNewFolder, "Create folder")
            }
        }
        OutlinedTextField(
            value = query, onValueChange = { onQueryChange(it.take(120)) }, enabled = active,
            modifier = Modifier.fillMaxWidth().testTag("workspace-app-search"), singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            shape = RoundedCornerShape(22.dp), label = { Text("Search apps and folders") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = if (query.isBlank()) null else ({
                IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Default.Close, "Clear search") }
            }),
        )
        val groups = WorkspaceAppGroup.entries.filter { group -> items.any { it.group == group } }
        val choices = listOf<WorkspaceAppGroup?>(null) + groups
        androidx.compose.foundation.lazy.LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(choices.size) { index ->
                val group = choices[index]
                FilterChip(selected = category == group, onClick = { onCategoryChange(group) },
                    label = { Text(group?.label ?: "All") })
            }
        }
        val matches = items.filter { (category == null || it.group == category) && it.matches(query) }
        val visible = if (query.isNotBlank() && category == null) {
            matches.filter { it.group != WorkspaceAppGroup.SHORTCUTS || it.route.startsWith("folder:") }
        } else matches
        LazyVerticalGrid(
            columns = GridCells.Adaptive(310.dp),
            state = gridState,
            contentPadding = PaddingValues(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.weight(1f),
        ) {
            if (visible.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text("No apps match your search.", Modifier.padding(vertical = 16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            groups.forEach { group ->
                val entries = visible.filter { it.group == group }
                if (entries.isNotEmpty()) {
                    item(key = group.name, span = { GridItemSpan(maxLineSpan) }) {
                        Text(group.label, Modifier.padding(top = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    items(entries, key = { "${group.name}:${it.route}" }) { entry ->
                        WorkspaceLibraryCard(entry, active, { onLaunch(entry.route) }, { onOptions(entry.route) })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WorkspaceLibraryCard(item: WorkspaceAppItem, active: Boolean, onOpen: () -> Unit, onOptions: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val enabled = active && item.enabled
    Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.fillMaxWidth().novaPanel(base = MaterialTheme.colorScheme.surfaceContainerLow, shape = shape).testTag("workspace-app-${item.route}")
            .combinedClickable(enabled = enabled, onClick = onOpen,
                onLongClickLabel = "App options", onLongClick = onOptions.takeIf { item.hasOptions })
            .heightIn(min = 56.dp).padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (item.app != null) AppIcon(item.app, 38.dp)
            else Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(item.icon, null, Modifier.padding(9.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall)
                Text(item.detail, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
                item.badge?.let {
                    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(it, Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if (item.hasOptions) IconButton(enabled = enabled, onClick = onOptions) {
                Icon(Icons.Default.MoreVert, "Options for ${item.title}")
            }
        }
    }
}
