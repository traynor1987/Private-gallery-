package uk.co.traynor.privategallery.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

enum class ThumbnailDensity(val label: String, val minSize: Int) {
    COMPACT("Compact", 87), COMFORTABLE("Comfortable", 112), LARGE("Large", 156),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaHeader(
    title: String,
    subtitle: String,
    onMenu: (() -> Unit)? = null,
    onAdd: (() -> Unit)? = null,
    onLock: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onGenerate: (() -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    searchActive: Boolean = false,
    sort: uk.co.traynor.privategallery.core.ui.MediaSort? = null,
    onSort: (uk.co.traynor.privategallery.core.ui.MediaSort)->Unit = {},
    showTitle:Boolean=true,
) {
    // The workspace already provides the page title. Keep the count and actions
    // on one row when they fit; narrow screens or large text retain a wrapped layout.
    val actionCount = listOf(sort != null, onSearch != null, onAdd != null,
        onGenerate != null, onLock != null, onMenu != null).count { it }
    val actions: @Composable () -> Unit = {
        if (sort != null) MediaSortButton(sort,onSort)
        if (onSearch != null) IconButton(onClick = onSearch) { Icon(Icons.Default.Search, if (searchActive) "Search vault, filter active" else "Search vault", tint = if(searchActive) MaterialTheme.colorScheme.primary else LocalContentColor.current) }
        if (onAdd != null) IconButton(onClick = onAdd) { Icon(Icons.Default.Add, "Add media") }
        if (onGenerate != null) IconButton(onClick = onGenerate) { Icon(Icons.Default.AutoAwesome, "Create image") }
        if (onLock != null) IconButton(onClick = onLock) { Icon(Icons.Default.Lock, "Lock Vault") }
        if (onMenu != null) IconButton(onClick = onMenu) { Icon(Icons.Default.MoreVert, "$title menu") }
    }
    val label: @Composable () -> Unit = {
        if(showTitle)Text(title, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
        val compact = maxWidth >= (actionCount * 48 + (if (onBack != null) 48 else 0) + (if (showTitle) 148 else 110) * fontScale).dp
        if (compact) {
            Row(Modifier.fillMaxWidth().testTag("media-header-compact"), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to collections") }
                Column(Modifier.weight(1f).padding(start = 4.dp)) { label() }
                actions()
            }
        } else {
            Column(Modifier.fillMaxWidth().testTag("media-header-wrapped")) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to collections") }
                    Column(Modifier.weight(1f).padding(start = 4.dp)) { label() }
                }
                if (actionCount > 0) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { actions() }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryMenuSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().heightIn(max = 600.dp).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text(title, Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
fun SheetAction(label: String, icon: ImageVector, enabled: Boolean = true, destructive: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        val tint = (if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface).copy(alpha = if (enabled) 1f else 0.38f)
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Text(label, color = tint, style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThumbnailSizeChoices(selected: ThumbnailDensity, onSelect: (ThumbnailDensity) -> Unit) {
    Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
        Text("Thumbnail size", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThumbnailDensity.entries.forEach { density ->
                FilterChip(selected = density == selected, onClick = { onSelect(density) }, label = { Text(density.label) })
            }
        }
    }
}

/** Search text stays in memory and is discarded when the Vault leaves composition. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VaultBrowseControls(
    query: String,
    onQuery: (String) -> Unit,
    kind: uk.co.traynor.privategallery.core.ui.MediaKindFilter,
    onKind: (uk.co.traynor.privategallery.core.ui.MediaKindFilter) -> Unit,
    expanded: Boolean = true,
    onCollapse: () -> Unit = {},
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
        if (expanded) Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = query, onValueChange = onQuery, singleLine = true,
            modifier = Modifier.weight(1f), shape = GalleryTokens.RowShape,
            label = { Text("Search filenames") },
            leadingIcon = { Icon(androidx.compose.material.icons.Icons.Default.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { onQuery("") }) { Text("Clear") } },
        )
        IconButton(onClick = onCollapse) { Icon(Icons.Default.Close, "Collapse search") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            uk.co.traynor.privategallery.core.ui.MediaKindFilter.entries.forEach { value ->
                FilterChip(selected = kind == value, onClick = { onKind(value) }, label = { Text(value.label) })
            }
        }
    }
}

@Composable
fun MediaSortChoices(selected: uk.co.traynor.privategallery.core.ui.MediaSort, onSelect: (uk.co.traynor.privategallery.core.ui.MediaSort) -> Unit) {
    Text("Sort media", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.selectableGroup()) {
        uk.co.traynor.privategallery.core.ui.MediaSort.entries.forEach { value ->
            GalleryChoiceRow(value.label, selected == value) { onSelect(value) }
        }
    }
}

@Composable
fun GalleryChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun SheetSection(title: String) {
    HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Text(title, Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun GalleryLoadingState(label: String) {
    Row(Modifier.fillMaxWidth().padding(24.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun mediaMenuMaxHeight(): androidx.compose.ui.unit.Dp {
    val insets = WindowInsets.safeDrawing.union(WindowInsets.ime).asPaddingValues()
    val available = LocalConfiguration.current.screenHeightDp.dp -
        insets.calculateTopPadding() - insets.calculateBottomPadding()
    return available.coerceAtLeast(0.dp)
}

@Composable
fun MediaSortButton(selected:uk.co.traynor.privategallery.core.ui.MediaSort,onSelect:(uk.co.traynor.privategallery.core.ui.MediaSort)->Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick={open=true},modifier=Modifier.heightIn(min=48.dp).widthIn(min=48.dp).semantics {stateDescription=selected.label}) {
            Icon(androidx.compose.material.icons.Icons.Default.Sort,"Sort media")
        }
        DropdownMenu(expanded=open,onDismissRequest={open=false},modifier=Modifier.heightIn(max = mediaMenuMaxHeight()).testTag("media-sort-menu")) {
            uk.co.traynor.privategallery.core.ui.MediaSort.entries.forEach {value->
                DropdownMenuItem(modifier=Modifier.heightIn(min=48.dp),text={Text(value.label)},onClick={onSelect(value);open=false},leadingIcon={RadioButton(selected==value,null)})
            }
        }
    }
}
