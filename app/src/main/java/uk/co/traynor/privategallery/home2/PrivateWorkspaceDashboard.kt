package uk.co.traynor.privategallery.home2

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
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
internal fun PrivateWorkspaceTheme(appearance: PrivateWorkspaceAppearance, content: @Composable () -> Unit) {
    val dark = when (appearance.tone) {
        PrivateWorkspaceTone.SYSTEM -> isSystemInDarkTheme()
        PrivateWorkspaceTone.LIGHT -> false
        PrivateWorkspaceTone.DARK -> true
    }
    MaterialTheme(colorScheme = novaColorScheme(NovaAppearanceStyle.PREMIUM, dark)) {
        CompositionLocalProvider(LocalNovaPremium provides true, content = content)
    }
}

@Composable
internal fun PrivateWorkspaceDashboard(
    space: SpaceContext,
    active: Boolean,
    appsPage: Boolean,
    onLaunch: (String) -> Unit,
    onLock: () -> Unit,
    onPanic: () -> Unit,
    onReturnToPrimary: (() -> Unit)?,
    favourite: HiddenFavouritePhotoState? = null,
) {
    val hidden = space.spaceId == "hidden"
    val gallery = "vault"
    val library = listOf(
        WorkspaceDestination(gallery, "Private Gallery", "Browse photos and videos in this space", Icons.Default.PhotoLibrary),
        WorkspaceDestination("camera", "Private Camera", "Capture in this space", Icons.Default.PhotoCamera),
        WorkspaceDestination("collections", "Collections", "Browse your albums", Icons.Default.FolderSpecial),
        WorkspaceDestination("evidence", "Evidence Locker", "Review protected records", Icons.Default.Security),
        WorkspaceDestination("trash", "Recently Deleted", "Review and restore items", Icons.Default.DeleteOutline),
    )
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
    Column(Modifier.fillMaxSize().novaScene().statusBarsPadding().testTag("private-modern-workspace")) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (appsPage) "Workspace apps" else if (hidden) "Hidden Space" else "Primary Space",
                    Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                IconButton(enabled = active, onClick = { launch("workspace-appearance") }) {
                    Icon(Icons.Default.Settings, "Workspace appearance")
                }
                IconButton(enabled = active, onClick = onLock) { Icon(Icons.Default.Lock, "Lock Space") }
            }
            if (!appsPage) {
                if (hidden && favourite?.visible == true) {
                    val destination = if (favourite.photoId == null) HiddenFavouritePhotoAction.CHOOSE
                        else HiddenFavouritePhotoAction.OPEN
                    TextButton(enabled = active, onClick = { launch(destination.route) },
                        modifier = Modifier.testTag("hidden-favourite-photo")) {
                        Icon(Icons.Default.FavoriteBorder, null, Modifier.padding(end = 8.dp))
                        Text("Favourite Photo")
                    }
                }
                NovaSystemOverview("Private session active", "Your library and tools are available inside this space.", Icons.Default.Security)
                OutlinedButton(enabled = active, onClick = { launch("workspace-search") },
                    modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Search, null, Modifier.padding(end = 8.dp))
                    Text("Search this space")
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (appsPage) {
                    WorkspaceSection("Private workspace", tools, active, ::launch)
                } else if (maxWidth >= 640.dp) {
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
            TextButton(enabled = active, onClick = { launch("native-settings") }) { Text("Space settings") }
            if (hidden && onReturnToPrimary != null) {
                TextButton(enabled = active, onClick = onReturnToPrimary) { Text("Return to Primary") }
            }
            TextButton(enabled = active, onClick = onPanic) { Text("Panic Exit") }
        }
        NavigationBar {
            NavigationBarItem(selected = !appsPage, onClick = { launch("home") }, enabled = active,
                icon = { Icon(Icons.Default.Dashboard, null) }, label = { Text("Space") })
            NavigationBarItem(selected = false, onClick = { launch(gallery) }, enabled = active,
                icon = { Icon(Icons.Default.PhotoLibrary, null) }, label = { Text("Gallery") })
            NavigationBarItem(selected = appsPage, onClick = { launch("workspace-apps") }, enabled = active,
                icon = { Icon(Icons.Default.Apps, null) }, label = { Text("Apps") })
            NavigationBarItem(selected = false, onClick = onLock, enabled = active,
                icon = { Icon(Icons.Default.Lock, null) }, label = { Text("Lock") })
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PrivateWorkspaceAppearanceSettings(
    settings: PrivateWorkspaceAppearance,
    saving: Boolean,
    failure: Boolean,
    onChange: (PrivateWorkspaceAppearance) -> Unit,
    onBack: () -> Unit,
    favouriteControls: @Composable () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().novaScene().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)
        .testTag("private-workspace-appearance"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CoreWorkspaceHeader("Workspace appearance", true, onBack)
        Text("Home layout", style = MaterialTheme.typography.titleMedium)
        PrivateWorkspaceLayout.entries.forEach { layout ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = settings.layout == layout, enabled = !saving,
                    onClick = { onChange(settings.copy(layout = layout)) })
                TextButton(enabled = !saving, onClick = { onChange(settings.copy(layout = layout)) }) { Text(layout.label) }
            }
        }
        Text("Modern colour mode", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrivateWorkspaceTone.entries.forEach { tone ->
                FilterChip(selected = settings.tone == tone, enabled = !saving,
                    onClick = { onChange(settings.copy(tone = tone)) }, label = { Text(tone.label) })
            }
        }
        favouriteControls()
        if (failure) Text("Could not save your workspace appearance.", color = MaterialTheme.colorScheme.error)
    }
}
