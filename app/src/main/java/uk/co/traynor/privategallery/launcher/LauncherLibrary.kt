package uk.co.traynor.privategallery.launcher

import uk.co.traynor.privategallery.ui.NovaCompactRow
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.text.Normalizer
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.Decision
import uk.co.traynor.privategallery.home2.Wallpaper
import uk.co.traynor.privategallery.home2.WallpaperSurface

internal val LocalLauncherPagerPageActive = androidx.compose.runtime.compositionLocalOf { true }

private data class LibraryView(val category: LauncherCategory?, val searching: Boolean)

private data class LibraryGridCells(val columns: Int) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        // Leave the remainder around the grid so every tile has the same measured width.
        val width = ((availableSize - spacing * (columns - 1)) / columns).coerceAtLeast(0)
        return List(columns) { width }
    }
}

@Composable
internal fun LauncherLibraryPinSettings(
    pinnedCategories: Set<LauncherCategory>,
    onChange: (Set<LauncherCategory>) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    NovaCompactRow("Pin categories", onClick = { open = true })
    if (open) GuardianAlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Pin categories") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Keep selected categories visible in App Library even when they’re empty.")
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(LauncherCategory.entries.size) { index ->
                        val category = LauncherCategory.entries[index]
                        val pinned = category in pinnedCategories
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(pinned, role = Role.Checkbox) {
                                onChange(if (it) pinnedCategories + category else pinnedCategories - category)
                            },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(checked = pinned, onCheckedChange = null)
                            Text(category.label)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } },
    )
}

@Composable
internal fun LauncherLibrary(
    appearance: LauncherAppearance,
    groups: List<LauncherLibraryGroup>,
    selectedCategory: LauncherCategory?,
    query: String,
    onQuery: (String) -> Unit,
    onCategory: (LauncherCategory) -> Unit,
    onBack: () -> Unit,
    onDrawer: () -> Unit,
    onApp: (LauncherApp) -> Unit,
    decisions: Map<String, Decision>,
    gestures: LauncherIconGestures,
    recentHistoryEnabled: Boolean = true,
    categoryTitle: String? = null,
    pinnedApps: List<LauncherApp> = emptyList(),
    pinnedCategories: Set<LauncherCategory> = emptySet(),
    embedded: Boolean = false,
    searchApps: List<LauncherApp>? = null,
    searchLaunchCounts: Map<String, Int> = emptyMap(),
) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current
    var alphabeticalOpen by remember { mutableStateOf(false) }
    val appsByComponent = remember(groups, pinnedApps) {
        (groups.flatMap { it.apps } + pinnedApps).associateBy(LauncherApp::component)
    }
    val searchCatalog = remember(searchApps, appsByComponent) {
        searchApps ?: appsByComponent.values.toList()
    }
    val visibleGroups = remember(groups, pinnedCategories, pinnedApps) {
        launcherLibraryVisibleGroups(groups, pinnedCategories, pinnedApps)
    }
    val categoryGrid = rememberLazyGridState()
    val term = query.trim()
    val matches = remember(searchCatalog, term, searchLaunchCounts) {
        launcherLibraryMatches(searchCatalog, term, searchLaunchCounts)
    }
    fun submitSearch() {
        keyboard?.hide()
        if (term.isNotEmpty()) bestLauncherSearchMatch(matches, decisions)?.let(onApp)
    }
    val browsingAlphabetically = alphabeticalOpen || term.isNotEmpty()
    val categoryBlur by animateDpAsState(if (embedded && browsingAlphabetically) 6.dp else 0.dp,
        animationSpec = tween(140), label = "Library category transition")
    fun closeAlphabeticalList() {
        alphabeticalOpen = false
        focus.clearFocus()
        onQuery("")
    }
    BackHandler(enabled = LocalLauncherPagerPageActive.current && browsingAlphabetically, onBack = ::closeAlphabeticalList)
    val wallpaper = when (appearance.wallpaper) {
        LauncherWallpaper.OCEAN -> "Aurora"
        LauncherWallpaper.MIDNIGHT -> "Midnight"
        LauncherWallpaper.PLUM -> "Dusk"
        LauncherWallpaper.DEVICE -> null
    }

    BoxWithConstraints(Modifier.fillMaxSize().testTag("launcher-app-library")) {
        val wide = maxWidth >= LauncherExpandedWidth.dp
        val columns = if (wide) (maxWidth.value / 194f).toInt().coerceAtLeast(3) else 2
        val horizontalPadding = if (wide) 24.dp else 14.dp
        if (!embedded) {
            if (wallpaper == null) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .54f)))
            else WallpaperSurface(Wallpaper(builtin = wallpaper, dim = .24f),
                LocalContext.current.filesDir, Modifier.fillMaxSize())
        }

        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(
                Modifier.fillMaxSize().then(if (embedded) Modifier else Modifier.safeDrawingPadding()).imePadding()
                    .padding(horizontal = horizontalPadding),
            ) {
                // The pager itself provides Home/Library navigation. Keep the separate
                // smart-folder surface's explicit back route; the root Library needs no toolbar.
                if (!embedded || selectedCategory != null) {
                    Row(
                        Modifier.fillMaxWidth().novaNotificationSwipe(enabled = gestures.drag == null && gestures.menu == null)
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = {
                            if (browsingAlphabetically) closeAlphabeticalList() else {
                                focus.clearFocus()
                                onBack()
                            }
                        }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                        Text(
                            categoryTitle ?: selectedCategory?.label ?: "App Library",
                            Modifier.weight(1f).semantics { heading() },
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        if (!embedded) TextButton(
                            onClick = { closeAlphabeticalList(); onDrawer() },
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                            modifier = Modifier.testTag("launcher-library-drawer"),
                        ) {
                            Icon(Icons.Default.Apps, null, Modifier.size(19.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Drawer")
                        }
                    }
                } else {
                    // Top-edge notification swipe is intentionally separate from the grid pull-down.
                    Spacer(Modifier.fillMaxWidth().height(18.dp)
                        .testTag("launcher-library-notification-edge")
                        .novaNotificationSwipe(enabled = gestures.drag == null && gestures.menu == null))
                }

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextField(
                        query, { onQuery(it.take(128)) },
                        modifier = Modifier.weight(1f).testTag("launcher-library-search")
                            .onFocusChanged { if (it.isFocused) alphabeticalOpen = true }
                            .onLauncherSearchEnter(term.isNotEmpty(), ::submitSearch)
                            .border(1.dp, Color.White.copy(alpha = .25f), RoundedCornerShape(28.dp)),
                        placeholder = { Text(if (embedded && !browsingAlphabetically) "App Library" else "Search apps",
                            color = Color.White.copy(alpha = .8f)) },
                        leadingIcon = { Icon(Icons.Default.Search, null, tint = Color.White) },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) {
                                Icon(Icons.Default.Close, "Clear search", tint = Color.White)
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                        colors = TextFieldDefaults.colors(
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            focusedContainerColor = Color.White.copy(alpha = .20f),
                            unfocusedContainerColor = Color.White.copy(alpha = .13f),
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = Color.White,
                        ),
                    )
                    if (embedded && browsingAlphabetically) {
                        TextButton(onClick = {
                            keyboard?.hide()
                            closeAlphabeticalList()
                        }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                            modifier = Modifier.testTag("launcher-library-cancel-search")) {
                            Text("Cancel")
                        }
                    }
                }

                val renderApp: @Composable (LauncherApp, Modifier, Boolean) -> Unit = { app, modifier, showLabel ->
                    key(app.component) {
                        LauncherTile(
                            LauncherItem.App(app.component), appearance, appsByComponent, decisions,
                            onClick = { onApp(app) }, gestures = gestures,
                            modifier = modifier, showLabel = showLabel, fullTileIcon = !showLabel,
                        )
                    }
                }

                AnimatedContent(
                    targetState = LibraryView(selectedCategory, browsingAlphabetically),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = {
                        (fadeIn(tween(160, delayMillis = 40)) + scaleIn(tween(200), initialScale = .98f))
                            .togetherWith(fadeOut(tween(90)))
                    },
                    label = "App Library navigation",
                ) { view ->
                    if (view.searching) {
                        LibraryAlphabeticalList(matches, term, appearance, decisions, gestures, onApp)
                    } else if (view.category == null) {
                        LazyVerticalGrid(
                            columns = LibraryGridCells(columns), state = categoryGrid,
                            modifier = Modifier.fillMaxSize().blur(categoryBlur).testTag("launcher-library-categories")
                                .launcherDownSwipe(
                                    enabled = embedded && gestures.drag == null && gestures.menu == null,
                                    atTop = { !categoryGrid.canScrollBackward },
                                    action = { alphabeticalOpen = true },
                                ),
                            contentPadding = PaddingValues(top = 16.dp, bottom = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            if (visibleGroups.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                                Text("No available apps", Modifier.padding(16.dp), textAlign = TextAlign.Center)
                            }
                            items(visibleGroups, key = { it.category.name }) { group ->
                                LibraryCategoryCard(group, appearance, decisions, renderApp) {
                                    focus.clearFocus()
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCategory(group.category)
                                }
                            }
                        }
                    } else {
                        val group = groups.firstOrNull { it.category == view.category }
                        val isRecents = view.category == LauncherCategory.RECENTLY_USED
                        val pinned = if (isRecents) pinnedApps else emptyList()
                        val recentMembers = group?.apps.orEmpty()
                        val matches = remember(recentMembers, pinned) {
                            val pinnedComponents = pinned.mapTo(mutableSetOf(), LauncherApp::component)
                            recentMembers.filterNot { it.component in pinnedComponents }
                        }
                        val emptyMessage = when {
                            isRecents && !recentHistoryEnabled -> "App tracking is off"
                            isRecents -> "No recently used apps"
                            view.category == LauncherCategory.RECENTLY_ADDED -> "No apps added in the last 14 days"
                            view.category == LauncherCategory.SUGGESTIONS -> "No suggestions yet"
                            else -> "No available apps"
                        }
                        LibraryCategoryApps(matches, pinned, emptyMessage, renderApp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryCategoryApps(
    apps: List<LauncherApp>,
    pinned: List<LauncherApp>,
    emptyMessage: String,
    renderApp: @Composable (LauncherApp, Modifier, Boolean) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 79.dp),
        modifier = Modifier.fillMaxSize().testTag("launcher-library-category-apps"),
        contentPadding = PaddingValues(vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (pinned.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { LibrarySectionHeading("Pinned") }
            items(pinned, key = { "pinned:${it.component}" }) { app -> renderApp(app, Modifier, true) }
            item(span = { GridItemSpan(maxLineSpan) }) { LibrarySectionHeading("Recent") }
        }
        if (apps.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(emptyMessage, Modifier.fillMaxWidth().padding(16.dp), textAlign = TextAlign.Center)
            }
        }
        items(apps, key = LauncherApp::component) { app -> renderApp(app, Modifier, true) }
    }
}

@Composable
private fun LibraryAlphabeticalList(
    apps: List<LauncherApp>,
    term: String,
    appearance: LauncherAppearance,
    decisions: Map<String, Decision>,
    gestures: LauncherIconGestures,
    onApp: (LauncherApp) -> Unit,
) {
    val list = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    val sections = remember(apps, term) {
        if (term.isNotEmpty()) emptyMap() else apps.groupBy { app ->
            val initial = Normalizer.normalize(app.label.trimStart(), Normalizer.Form.NFD).firstOrNull()
            initial?.takeIf(Char::isLetter)?.uppercaseChar()?.toString() ?: "#"
        }
    }
    val index = remember(sections) {
        var offset = 0
        sections.mapValues { (_, entries) ->
            val start = offset
            offset += entries.size + 1
            start
        }
    }
    LaunchedEffect(term) { list.scrollToItem(0) }

    Row(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxHeight().testTag("launcher-library-alphabetical-list"),
            state = list,
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            if (apps.isEmpty()) item {
                Text(
                    if (term.isEmpty()) "No available apps" else "No apps match your search",
                    Modifier.fillMaxWidth().padding(16.dp), textAlign = TextAlign.Center,
                )
            }
            if (term.isNotEmpty()) items(apps, key = LauncherApp::component) { app ->
                LibraryAppRow(app, appearance, decisions, gestures) { onApp(app) }
            }
            sections.forEach { (letter, entries) ->
                item(key = "section:$letter") {
                    Text(
                        letter, Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)
                            .semantics { heading() },
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                items(entries, key = LauncherApp::component) { app ->
                    LibraryAppRow(app, appearance, decisions, gestures) { onApp(app) }
                }
            }
        }
        if (term.isEmpty() && index.isNotEmpty()) {
            val alphabet = remember(index) {
                (('A'..'Z').map { it.toString() } + index.keys.filter { it != "#" } + "#").distinct()
            }
            BoxWithConstraints(Modifier.width(34.dp).fillMaxHeight()) {
                val textHeight = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
                val minHeight = maxOf(18.dp, textHeight + 2.dp)
                val rowHeight = ((maxHeight - 8.dp) / alphabet.size).coerceAtLeast(minHeight)
                LazyColumn(Modifier.fillMaxSize().testTag("launcher-library-alphabetical-index"),
                    contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(alphabet, key = { it }) { letter ->
                        val position = index[letter]
                        Box(
                            Modifier.fillMaxWidth().height(rowHeight)
                                .then(if (position != null) Modifier
                                    .clickable(role = Role.Button) {
                                        keyboard?.hide()
                                        list.requestScrollToItem(position)
                                    }
                                    .semantics { contentDescription = "Jump to $letter" }
                                else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(letter, style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = if (position != null) 1f else .4f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryAppRow(
    app: LauncherApp,
    appearance: LauncherAppearance,
    decisions: Map<String, Decision>,
    gestures: LauncherIconGestures,
    onClick: () -> Unit,
) {
    val origin = remember(app.component) { LauncherIconOrigin(LauncherItem.App(app.component)) }
    val registration = remember(origin) { Any() }
    val blocked = decisions.forLauncherApp(app)?.canLaunch == false
    val label = app.profileLabel?.let { "${app.label}, $it" } ?: app.label
    val badge = if (blocked) null else launcherTileBadge(listOf(app), LocalLauncherUnreadCounts.current,
        LocalLauncherNotificationBadges.current, LocalLauncherCapturedUnreadMode.current)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp)
            .launcherIconBounds(gestures, origin, registration)
            .testTag("launcher-app-${app.component}")
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = if (blocked) "$label, blocked by Sanctuary" else if (badge != null) "$label, ${badge.description}" else label
                onLongClick(label = "Options for ${app.label}") { gestures.showMenu(registration); true }
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val size = when (appearance.iconSize) {
            LauncherIconSize.SMALL -> 34.dp
            LauncherIconSize.MEDIUM -> 40.dp
            LauncherIconSize.LARGE -> 48.dp
        }
        BadgedBox(badge = {
            badge?.let { mark ->
                val modifier = Modifier.testTag(if (mark.unreadOnly) "launcher-library-unread-${app.component}"
                    else "launcher-library-notification-${app.component}")
                if (mark.label == null) Badge(containerColor = Color(0xFFB91C1C),
                    contentColor = Color.White, modifier = modifier)
                else Badge(containerColor = Color(0xFFB91C1C), contentColor = Color.White,
                    modifier = modifier) { Text(mark.label.orEmpty()) }
            }
        }) { LauncherArtworkIcon(app, appearance, Modifier.size(size)) }
        Column(Modifier.weight(1f)) {
            Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            app.profileLabel?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .75f)) }
        }
        if (blocked) Icon(Icons.Default.Lock, null, Modifier.size(18.dp))
    }
}

@Composable
private fun LibrarySectionHeading(title: String) {
    Text(
        title, Modifier.padding(top = 6.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
    )
}

@Composable
private fun LibraryCategoryCard(
    group: LauncherLibraryGroup,
    appearance: LauncherAppearance,
    decisions: Map<String, Decision>,
    renderApp: @Composable (LauncherApp, Modifier, Boolean) -> Unit,
    onOpen: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val gap = 8.dp
    val count = group.apps.size
    val appCount = if (count == 1) "1 app" else "$count apps"
    val labelStyle = MaterialTheme.typography.labelLarge
    val labelHeight = with(LocalDensity.current) { labelStyle.lineHeight.toDp() } * 2 + 7.dp
    Column(
        Modifier.fillMaxWidth().testTag("launcher-library-category-${group.category.name}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().aspectRatio(1.14f).clip(shape)
                .background(Brush.linearGradient(listOf(Color(0x59CFF8FF), Color(0x24D9E9FF), Color(0x33E8F1FF))))
                .border(1.dp, Brush.linearGradient(listOf(Color(0x99EDFCFF), Color(0x2EE1F1FF), Color(0x73E1F1FF))), shape)
                .semantics { contentDescription = "Open ${group.category.label}, $appCount" }
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(11.dp),
            contentAlignment = Alignment.Center,
        ) {
            val tileSize = ((minOf(maxWidth, maxHeight) - gap) / 2).coerceIn(0.dp, 82.dp)
            val artworkSize = tileSize * appearance.iconSize.previewScale
            val appCell: @Composable (LauncherApp) -> Unit = { app ->
                Box(Modifier.size(tileSize), contentAlignment = Alignment.Center) {
                    renderApp(app, Modifier.size(artworkSize), false)
                }
            }
            when (count) {
                0 -> Text("No apps", color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.labelMedium)
                1 -> renderApp(group.apps[0], Modifier.size((artworkSize * 1.28f).coerceAtMost(maxHeight)), false)
                else -> Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        appCell(group.apps[0])
                        appCell(group.apps[1])
                    }
                    if (count >= 3) {
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            appCell(group.apps[2])
                            if (count > 3) {
                                val remaining = group.apps.drop(3).filter { decisions.forLauncherApp(it)?.canLaunch != false }
                                val mark = launcherTileBadge(remaining, LocalLauncherUnreadCounts.current,
                                    LocalLauncherNotificationBadges.current, LocalLauncherCapturedUnreadMode.current)
                                Box(Modifier.size(tileSize).clip(RoundedCornerShape(13.dp))
                                    .background(Color.Black.copy(alpha = .16f))
                                    .clickable(role = Role.Button, onClick = onOpen)
                                    .semantics { contentDescription = "See all ${group.category.label} apps" +
                                        (mark?.let { ", ${it.description}" } ?: "") }) {
                                    LauncherFolderPreview(group.apps.subList(3, minOf(count, 7)),
                                        Modifier.fillMaxSize().padding(tileSize * .12f), decisions, appearance)
                                    mark?.let { badge ->
                                        val modifier = Modifier.align(Alignment.TopEnd).testTag("launcher-library-category-badge")
                                        if (badge.label == null) Badge(modifier, Color(0xFFB51E38), Color.White)
                                        else Badge(modifier, Color(0xFFB51E38), Color.White) { Text(badge.label.orEmpty()) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(labelHeight).padding(top = 7.dp), contentAlignment = Alignment.TopCenter) {
            Text(
                group.category.label, style = labelStyle, fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Decorative preview. The enclosing tile owns click and accessibility actions. */
@Composable
internal fun LauncherFolderPreview(
    apps: List<LauncherApp>,
    modifier: Modifier = Modifier,
    decisions: Map<String, Decision> = emptyMap(),
    appearance: LauncherAppearance = LauncherAppearance(),
    density: LauncherFolderPreviewDensity = LauncherFolderPreviewDensity.TWO_BY_TWO,
    emptyTint: Color = Color.White.copy(alpha = .82f),
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val size = minOf(maxWidth, maxHeight)
        if (apps.isEmpty()) {
            Icon(
                Icons.Default.Folder, null,
                Modifier.size(size * .64f), tint = emptyTint,
            )
        } else {
            val scale = appearance.iconSize.previewScale
            val columns = LauncherFolderPreviewGeometry.columns(size.value, density.columns, scale)
            val spacing = LauncherFolderPreviewGeometry.gap(size.value, columns).dp
            val cell = LauncherFolderPreviewGeometry.cell(size.value, columns).dp
            val artwork = cell * scale
            Column(Modifier.size(size).testTag("launcher-folder-preview-grid-$columns"),
                verticalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterVertically)) {
                apps.take(columns * columns).chunked(columns).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally)) {
                        row.forEach { app ->
                            key(app.component) {
                                Box(
                                    Modifier.size(cell),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    LauncherArtworkIcon(app, appearance, Modifier.size(artwork))
                                    if (decisions.forLauncherApp(app)?.canLaunch == false) {
                                        Box(Modifier.size(artwork).background(Color.Black.copy(alpha = .55f),
                                            RoundedCornerShape(26)))
                                        Icon(Icons.Default.Lock, null, Modifier.size(cell * .54f)
                                            .background(Color.Black.copy(alpha = .4f), CircleShape))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
