package uk.co.traynor.privategallery.home2

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import uk.co.traynor.privategallery.core.home2.NovaCoreApp
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.novaos2.NovaSystemOverview
import uk.co.traynor.privategallery.ui.LocalNovaPremium
import uk.co.traynor.privategallery.ui.NovaAppearanceStyle
import uk.co.traynor.privategallery.ui.novaColorScheme
import uk.co.traynor.privategallery.ui.novaPanel
import uk.co.traynor.privategallery.ui.novaScene

internal enum class PrivateWorkspaceLayout(val label: String) {
    MODERN("Modern Workspace"),
    LEGACY("Legacy Home"),
}

internal enum class PrivateWorkspaceTone(val label: String) {
    SYSTEM("System"), LIGHT("Light"), DARK("Dark"),
}

internal data class PrivateWorkspaceAppearance(
    val layout: PrivateWorkspaceLayout = PrivateWorkspaceLayout.MODERN,
    val tone: PrivateWorkspaceTone = PrivateWorkspaceTone.SYSTEM,
)

internal class PrivateWorkspacePreference(private val space: SpaceContext) {
    private fun preferences() = space.getSharedPreferences("nova-private-workspace-appearance", Context.MODE_PRIVATE)

    fun read(): PrivateWorkspaceAppearance {
        val saved = preferences().all
        return PrivateWorkspaceAppearance(
            PrivateWorkspaceLayout.entries.firstOrNull { it.name == saved["layout"] } ?: PrivateWorkspaceLayout.MODERN,
            PrivateWorkspaceTone.entries.firstOrNull { it.name == saved["tone"] } ?: PrivateWorkspaceTone.SYSTEM,
        )
    }

    fun save(appearance: PrivateWorkspaceAppearance): Boolean =
        preferences().edit().putString("layout", appearance.layout.name).putString("tone", appearance.tone.name).commit()
}

private data class WorkspaceDestination(val route: String, val title: String, val detail: String, val icon: ImageVector)

@Composable
internal fun PrivateWorkspaceTheme(appearance: PrivateWorkspaceAppearance?, content: @Composable () -> Unit) {
    val dark = when (appearance?.tone ?: PrivateWorkspaceTone.SYSTEM) {
        PrivateWorkspaceTone.SYSTEM -> isSystemInDarkTheme()
        PrivateWorkspaceTone.LIGHT -> false
        PrivateWorkspaceTone.DARK -> true
    }
    val colors = if (appearance == null) MaterialTheme.colorScheme else novaColorScheme(NovaAppearanceStyle.PREMIUM, dark)
    val premium = appearance != null || LocalNovaPremium.current
    val contentColor = if (appearance == null) LocalContentColor.current else colors.onSurface
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalNovaPremium provides premium, LocalContentColor provides contentColor,
            content = content)
    }
}

@Composable
internal fun PrivateWorkspaceDashboard(
    space: SpaceContext,
    active: Boolean,
    onLaunch: (String) -> Unit,
    onPanic: () -> Unit,
    onReturnToPrimary: (() -> Unit)?,
    favourite: HiddenFavouritePhotoState? = null,
) {
    val hidden = space.spaceId == "hidden"
    val gallery = "vault"
    val library = listOf(
        WorkspaceDestination(gallery, if (hidden) "Hidden Gallery" else "Private Gallery",
            "Browse encrypted photos and videos in this space", Icons.Default.PhotoLibrary),
        WorkspaceDestination("photos", "Device Gallery",
            "Copy or move photos and videos from this device", Icons.Default.PermMedia),
        WorkspaceDestination("camera", "Private Camera", "Capture in this space", Icons.Default.PhotoCamera),
        WorkspaceDestination("collections", "Collections", "Browse your albums", Icons.Default.FolderSpecial),
        WorkspaceDestination("evidence", "Evidence Locker", "Review protected records", Icons.Default.Security),
        WorkspaceDestination("trash", "Recently Deleted", "Review and restore items", Icons.Default.DeleteOutline),
    ) + if (hidden) listOf(
        WorkspaceDestination("workspace-primary-gallery", "Primary Gallery",
            "Authenticate to copy or move media into Hidden Space", Icons.Default.Lock),
        WorkspaceDestination(
            if (favourite?.visible == true && favourite.photoId != null) HiddenFavouritePhotoAction.OPEN.route
            else "workspace-favourite-settings",
            "Favourite Photo", if (favourite?.visible == true && favourite.photoId != null) "Open your chosen photo"
            else "Manage your private favourite photo shortcut", Icons.Default.FavoriteBorder,
        ),
    ) else emptyList()
    val tools = listOf(
        WorkspaceDestination("private-apps", "Private Apps", "Open your private applications", Icons.Default.Apps),
        WorkspaceDestination("browser-v1", "Nova Browser", "Browse in this space", Icons.Default.Language),
        WorkspaceDestination(NovaCoreApp.FILES.route, "Private Files", "Browse documents in this space", Icons.Default.Folder),
        WorkspaceDestination(NovaCoreApp.NOTES.route, "Notes", "Open private notebooks", Icons.Default.Edit),
        WorkspaceDestination(NovaCoreApp.TASKS.route, "Tasks", "Review tasks and reminders", Icons.Default.TaskAlt),
        WorkspaceDestination(NovaCoreApp.CALENDAR.route, "Calendar", "Review your event schedule", Icons.Default.CalendarMonth),
        WorkspaceDestination(NovaCoreApp.CLIPBOARD.route, "Clipboard", "Open your saved snippets", Icons.Default.ContentPaste),
    )
    fun launch(route: String) {
        if (active && space.current()) onLaunch(route)
    }
    Column(Modifier.fillMaxSize().novaScene().statusBarsPadding().testTag("preview-home")) {
        // IntegratedHome retains its immersive status-bar policy in both layouts.
        // Reuse the existing lifecycle-aware status strip rather than hiding all
        // battery/network/time information on the Modern Workspace.
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
            uk.co.traynor.privategallery.ui.status.NovaSystemStatus(enabled = active && space.current())
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)
            .testTag("private-modern-workspace"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (hidden) "Hidden Space" else "Primary Space",
                    Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                if (hidden && favourite?.visible == true) {
                    val destination = if (favourite.photoId == null) HiddenFavouritePhotoAction.CHOOSE
                        else HiddenFavouritePhotoAction.OPEN
                    IconButton(enabled = active, onClick = { launch(destination.route) },
                        modifier = Modifier.testTag("hidden-favourite-photo")) {
                        Icon(Icons.Default.FavoriteBorder, "Favourite Photo")
                    }
                }
                IconButton(enabled = active, onClick = { launch("workspace-quick-panel") }) {
                    Icon(Icons.Default.Tune, "Open Quick Panel")
                }
                IconButton(enabled = active, onClick = { launch("native-settings") }) {
                    Icon(Icons.Default.Settings, "Open Settings")
                }
            }
            NovaSystemOverview("Private session active", "Your library and tools are available inside this space.", Icons.Default.Security)
            OutlinedButton(enabled = active, onClick = { launch("workspace-search") },
                modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Search, null, Modifier.padding(end = 8.dp))
                Text("Search this space")
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 640.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f)) { WorkspaceSection("Private library", library, active, ::launch) }
                        Column(Modifier.weight(1f)) { WorkspaceSection("Private workspace", tools, active, ::launch) }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        WorkspaceSection("Private library", library, active, ::launch)
                        WorkspaceSection("Private workspace", tools, active, ::launch)
                    }
                }
            }
            Text("Space Management", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!hidden && active && space.current()) PrimaryMemoryConsentReview(space)
                WorkspacePremiumAction("Space settings", "Manage security and settings for this space.",
                    Icons.Default.Settings, active) { launch("native-settings") }
                if (hidden && onReturnToPrimary != null) {
                    WorkspacePremiumAction("Return to Primary", "Leave Hidden Space and return to Primary.",
                        Icons.Default.SwapHoriz, active) {
                        if (space.current()) onReturnToPrimary()
                    }
                }
                WorkspacePremiumAction("Panic Exit", "Immediately lock and conceal this workspace.",
                    Icons.Default.Shield, active, warning = true) {
                    if (space.current()) onPanic()
                }
            }
        }
    }
}

internal enum class WorkspaceTab(val route: String, val label: String, val icon: ImageVector) {
    SPACE("home", "Space", Icons.Default.Dashboard),
    GALLERY("vault", "Gallery", Icons.Default.PhotoLibrary),
    APPS("workspace-apps", "Apps", Icons.Default.Apps),
    LOCK("lock-now", "Lock", Icons.Default.Lock),
}

/** Native destinations also use this bar and suppress their legacy navigation rows. */
internal val LocalWorkspaceNavigation = staticCompositionLocalOf { false }

@Composable
internal fun WorkspaceNavigation(selected: WorkspaceTab, active: Boolean, onSelect: (WorkspaceTab) -> Unit) {
    NavigationBar(
        modifier = Modifier.testTag("workspace-navigation"),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        windowInsets = WindowInsets(0, 0, 0, 0),
    ) {
        WorkspaceTab.entries.forEach { tab ->
            NavigationBarItem(selected = tab == selected, onClick = { onSelect(tab) }, enabled = active,
                modifier = Modifier.testTag("workspace-tab-${tab.route}"),
                icon = { Icon(tab.icon, null) }, label = { Text(tab.label, maxLines = 1, softWrap = false) })
        }
    }
}

@Composable
private fun WorkspaceSection(
    title: String,
    destinations: List<WorkspaceDestination>,
    active: Boolean,
    onLaunch: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(title, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
        destinations.forEach { destination ->
            val shape = RoundedCornerShape(18.dp)
            Surface(onClick = { onLaunch(destination.route) }, enabled = active, shape = shape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth().testTag("workspace-destination-${destination.route}")) {
                Row(Modifier.novaPanel(emphasis = destination.route in setOf("photos", "vault"), shape = shape)
                    .fillMaxWidth().heightIn(min = 62.dp).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Icon(destination.icon, null, Modifier.padding(10.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(destination.title, style = MaterialTheme.typography.titleMedium)
                        Text(destination.detail, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Default.ChevronRight, null)
                }
            }
        }
    }
}

@Composable
internal fun WorkspacePremiumAction(
    title: String,
    detail: String,
    icon: ImageVector,
    enabled: Boolean,
    warning: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val accent = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Surface(onClick = onClick, enabled = enabled, shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().novaPanel(shape = shape).heightIn(min = 70.dp).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(12.dp), color = accent.copy(alpha = 0.13f)) {
                Icon(icon, null, Modifier.padding(10.dp), tint = accent)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.ChevronRight, null, tint = if (warning) accent else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun WorkspaceAppearanceOptions(
    settings: PrivateWorkspaceAppearance,
    saving: Boolean,
    failure: Boolean,
    onChange: (PrivateWorkspaceAppearance) -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag("private-workspace-appearance"),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Home layout", style = MaterialTheme.typography.titleMedium)
        BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
            if (maxWidth >= 540.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PrivateWorkspaceLayout.entries.forEach { layout ->
                        LayoutChoice(layout, settings.layout == layout, !saving, Modifier.weight(1f)) {
                            onChange(settings.copy(layout = layout))
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrivateWorkspaceLayout.entries.forEach { layout ->
                        LayoutChoice(layout, settings.layout == layout, !saving, Modifier.fillMaxWidth()) {
                            onChange(settings.copy(layout = layout))
                        }
                    }
                }
            }
        }
        Text("Modern colour mode", style = MaterialTheme.typography.titleMedium)
        WorkspaceToneChoices(settings.tone, !saving, "workspace-tone") { onChange(settings.copy(tone = it)) }
        if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (failure) Text("Could not save your workspace appearance.", color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun WorkspaceToneChoices(
    selected: PrivateWorkspaceTone?,
    enabled: Boolean,
    tagPrefix: String,
    onSelect: (PrivateWorkspaceTone) -> Unit,
) {
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PrivateWorkspaceTone.entries.forEach { tone ->
            val (icon, detail) = when (tone) {
                PrivateWorkspaceTone.SYSTEM -> Icons.Default.SettingsBrightness to "Follow Android’s appearance"
                PrivateWorkspaceTone.LIGHT -> Icons.Default.LightMode to "Use a light palette"
                PrivateWorkspaceTone.DARK -> Icons.Default.DarkMode to "Use a dark palette"
            }
            AppearanceChoice(tone.label, detail, selected == tone, enabled,
                modifier = Modifier.fillMaxWidth().testTag("$tagPrefix-${tone.name}"),
                thumbnail = { Icon(icon, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary) }) {
                onSelect(tone)
            }
        }
    }
}

@Composable
private fun LayoutChoice(
    layout: PrivateWorkspaceLayout,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val modern = layout == PrivateWorkspaceLayout.MODERN
    AppearanceChoice(layout.label,
        if (modern) "Space dashboard and a searchable app library" else "Home pages, Dock and app drawer",
        selected, enabled, modifier.testTag("workspace-layout-${layout.name}"), thumbnail = { LayoutSketch(modern) }, onClick = onClick)
}

@Composable
private fun AppearanceChoice(
    title: String,
    detail: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier.fillMaxWidth(),
    thumbnail: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val colors = MaterialTheme.colorScheme
    Surface(modifier.selectable(selected, enabled, Role.RadioButton, onClick = onClick),
        shape = shape, border = androidx.compose.foundation.BorderStroke(1.dp,
            if (selected) colors.primary else colors.outlineVariant),
        color = if (selected) colors.surfaceContainerHighest else colors.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            thumbnail()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Icon(if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
                Modifier.size(20.dp), tint = if (selected) colors.primary else colors.outline)
        }
    }
}

@Composable
private fun LayoutSketch(modern: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.size(66.dp, 55.dp).clearAndSetSemantics {}
        .background(colors.surface, RoundedCornerShape(9.dp)).padding(7.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.width(24.dp).height(4.dp).background(colors.primary, RoundedCornerShape(4.dp)))
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(if (modern) 2 else 4) {
                    Box(Modifier.weight(1f).height(10.dp).background(
                        if (modern) colors.primaryContainer else colors.secondaryContainer, RoundedCornerShape(3.dp)))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(5.dp).background(colors.tertiaryContainer, RoundedCornerShape(4.dp)))
    }
}
