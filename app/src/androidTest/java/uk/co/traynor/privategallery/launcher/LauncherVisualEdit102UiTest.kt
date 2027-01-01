package uk.co.traynor.privategallery.launcher

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class LauncherVisualEdit102UiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules: TestRule = RuleChain.outerRule(BrowserViewportRule { if (it.startsWith("inner")) 820 to 920 else 390 to 850 }).around(compose)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val store = NovaLauncherStore(instrumentation.targetContext)
    private val preferences = instrumentation.targetContext.getSharedPreferences(LAUNCHER_LAYOUT_PREFS, 0)
    private var originalRaw: String? = null
    private var observedAt: Long? = null
    private val phone = LauncherApp("example.phone/.Main", "example.phone", "Phone test app")
    private val music = LauncherApp("example.music/.Main", "example.music", "Music test app")
    private val phoneItem = LauncherItem.App(phone.component)
    private val musicItem = LauncherItem.App(music.component)
    private val widget = LauncherWidget(117, ComponentName(instrumentation.context, LauncherWidgetFixture70::class.java)
        .flattenToString(), wide = false)

    @Before fun preserveLauncherPreferences() {
        originalRaw = preferences.getString(LAUNCHER_STATE_KEY, null)
        observedAt = if (preferences.contains("new_apps_observed_at")) preferences.getLong("new_apps_observed_at", 0) else null
    }

    @After fun restoreLauncherPreferences() {
        assertTrue(preferences.edit().apply {
            val raw = originalRaw
            if (raw == null) remove(LAUNCHER_STATE_KEY) else putString(LAUNCHER_STATE_KEY, raw)
            val observed = observedAt
            if (observed == null) remove("new_apps_observed_at") else putLong("new_apps_observed_at", observed)
        }.commit())
    }

    @Test fun placesShortcutInEmptyCellAndKeepsGap() {
        val original = NovaLauncherState(configured = true, cover = LauncherLayout(pages = listOf(listOf(phoneItem, musicItem))))
        assertTrue(store.save(original))
        openEditor(store.read())
        editCell(0, 0).performClick()
        editCell(3, 2).performClick()

        val reopened = store.read()
        assertEquals(original.cover.pages, reopened.cover.pages)
        assertEquals(listOf(LauncherCell(3, 2), LauncherCell(1, 0)), reopened.cover.pageCells.getValue(0))
        editCell(0, 0).assertContentDescriptionEquals("Empty column 1, row 1")
        editCell(3, 2).assertContentDescriptionEquals(phone.label)
    }

    @Test fun resizesWidgetFromVisualGridAndRetainsBindingIdentity() {
        val original = NovaLauncherState(configured = true, cover = LauncherLayout(
            pages = listOf(listOf(phoneItem)), pageCells = mapOf(0 to listOf(LauncherCell(3, 3))),
        ), widgets = listOf(widget.copy(footprint = LauncherCell(0, 0).rect(LauncherCellSpan(2, 1)))))
        assertTrue(store.save(original))
        openEditor(store.read(), widgetSizes = { widget ->
            assertEquals(original.widgets.single(), widget)
            listOf(LauncherCellSpan(2, 1), LauncherCellSpan(3, 2))
        })
        val widgetTag = "launcher-edit-widget-${widget.id}"
        editor().performScrollToNode(hasTestTag(widgetTag))
        compose.onNodeWithTag(widgetTag).performClick()
        compose.onNodeWithText("Move or resize widget").assertIsDisplayed()
        compose.onNodeWithText("3 × 2").performClick()
        compose.onNodeWithText("Apply").performClick()

        val reopened = store.read()
        assertEquals(original.copy(widgets = listOf(widget.copy(footprint = LauncherCell(0, 0).rect(LauncherCellSpan(3, 2))))), reopened)
        assertEquals(LauncherCellSpan(3, 2), reopened.homePage(false, 0).widgets.getValue(widget.id).span)
    }

    @Test fun changesOneDisplayAndPreservesPopulatedLegacyPreferences() {
        val folder = LauncherItem.Folder("Essentials", listOf(phone.component, music.component))
        val original = NovaLauncherState(
            configured = true, separateDisplays = true,
            cover = LauncherLayout(pages = listOf(listOf(phoneItem, folder), listOf(LauncherItem.Workspace)),
                dock = listOf(LauncherItem.Workspace, musicItem), favourites = setOf(music.component)),
            inner = LauncherLayout(pages = listOf(listOf(musicItem), listOf(folder)), dock = listOf(phoneItem),
                favourites = setOf(phone.component)),
            widgets = listOf(widget, widget.copy(id = 118, wide = true, page = 1)),
            appearance = LauncherAppearance(wallpaper = LauncherWallpaper.PLUM, theme = LauncherTheme.DARK,
                labels = false, iconSize = LauncherIconSize.SMALL,
                studio = LauncherStudioStyle(look = LauncherLook.FLOATING, innerGrid = LauncherGrid.COMPACT, customAccent = 0x386A7B)),
            drawer = LauncherDrawerOptions(sort = LauncherSort.FAVOURITES, shortcutSearch = true),
            dockOptions = LauncherDockOptions(locked = true, showInLibrary = true, labels = true),
            homeOptions = LauncherHomeOptions(showHeading = false, showSanctuaryBanner = false),
            workspaceGesture = LauncherGesture.DOUBLE_TAP,
            hideBlocked = true,
            launchCounts = mapOf(phone.component to 7),
        )
        val legacy = JSONObject(LauncherLayoutCodec.encode(original, portable = false))
        legacy.getJSONArray("widgets").getJSONObject(0).remove("page")
        legacy.remove("homeOptions") // Build 101 baseline did not contain the Build 102 Home options.
        assertTrue(preferences.edit().putString(LAUNCHER_STATE_KEY, legacy.toString()).commit())
        val migrated = original.copy(homeOptions = LauncherHomeOptions())
        assertEquals(migrated, store.read())
        // Exercise the migration shape, then also retain existing Build 102 Home preferences during the edit.
        val populated = store.read().copy(homeOptions = original.homeOptions)
        assertTrue(store.save(populated))
        openEditor(store.read())
        compose.onNodeWithText("Inner").performClick()
        assertEquals(0, populated.inner.startPage)
        // Build 109's inner COMPACT grid is five columns by six rows. Move the
        // shortcut to its far corner, still exercising a non-default sparse placement.
        val destination = LauncherCell(4, 5)
        editCell(0, 0).assertContentDescriptionEquals(music.label).performClick()
        editCell(destination.column, destination.row).performClick()

        val reopened = store.read()
        assertEquals(populated.copy(inner = populated.inner.copy(pageCells = mapOf(0 to listOf(destination)))), reopened)
        editCell(0, 0).assertContentDescriptionEquals("Empty column 1, row 1")
        editCell(destination.column, destination.row).assertContentDescriptionEquals(music.label)
    }

    @Test fun directFolderDragCommitsOnlyValidDestination() {
        val folder = LauncherItem.Folder("Essentials", listOf(phone.component, music.component))
        val original = NovaLauncherState(configured = true,
            cover = LauncherLayout(pages = listOf(listOf(folder, phoneItem)), dock = listOf(musicItem)),
            inner = LauncherLayout(pages = listOf(listOf(musicItem))))
        assertTrue(store.save(original))
        openEditor(store.read())
        val target = editCell(2, 0).fetchSemanticsNode().boundsInRoot.center
        val source = editCell(0, 0)
        val offset = target - source.fetchSemanticsNode().boundsInRoot.center
        source.performTouchInput {
            down(center)
            advanceEventTime(1000)
            moveTo(center + offset)
            up()
        }
        compose.waitForIdle()
        val reopened = store.read()
        assertEquals(original.cover.pages, reopened.cover.pages)
        assertEquals(original.cover.dock, reopened.cover.dock)
        assertEquals(original.inner, reopened.inner)
        assertEquals(listOf(LauncherCell(2, 0), LauncherCell(1, 0)), reopened.cover.pageCells.getValue(0))
    }

    @Test fun onPreviewWidgetHandleResizesWithoutChangingWidgetIdOrOtherDisplay() {
        val original = NovaLauncherState(configured = true, cover = LauncherLayout(
            pages = listOf(listOf(phoneItem)), pageCells = mapOf(0 to listOf(LauncherCell(3, 3))),
        ), inner = LauncherLayout(pages = listOf(listOf(musicItem))),
            widgets = listOf(widget.copy(footprint = LauncherCell(0, 0).rect(LauncherCellSpan(2, 1)))))
        assertTrue(store.save(original))
        openEditor(store.read(), widgetSizes = { listOf(LauncherCellSpan(2, 1), LauncherCellSpan(3, 1)) })
        val tag = "launcher-edit-widget-${widget.id}"
        editor().performScrollToNode(hasTestTag(tag))
        val preview = compose.onNodeWithTag(tag)
        val width = preview.fetchSemanticsNode().boundsInRoot.width
        preview.performTouchInput { longClick() }
        val grip = compose.onNodeWithTag("$tag-end")
        grip.performTouchInput { swipe(center, center + Offset(width / 2, 0f), durationMillis = 500) }
        compose.waitForIdle()
        val reopened = store.read()
        assertEquals(original.copy(widgets = listOf(widget.copy(footprint = LauncherCell(0, 0).rect(LauncherCellSpan(3, 1))))), reopened)
    }

    @Test fun coverPreviewScreenshot() = capturePreview(false)
    @Test fun innerPreviewScreenshot() = capturePreview(true)

    private fun capturePreview(inner: Boolean) {
        val folder = LauncherItem.Folder("Essentials", listOf(phone.component, music.component))
        val sample = LauncherLayout(pages = listOf(listOf(phoneItem, folder), listOf(musicItem)),
            dock = listOf(phoneItem, musicItem))
        val original = NovaLauncherState(configured = true, separateDisplays = true,
            cover = sample, inner = sample, widgets = listOf(widget.copy(
                footprint = LauncherCell(0, 1).rect(LauncherCellSpan(2, 1)))))
        assertTrue(store.save(original))
        openEditor(store.read(), widgetSizes = { listOf(LauncherCellSpan(2, 1), LauncherCellSpan(3, 1)) })
        compose.onNodeWithText(if (inner) "Inner" else "Cover").performClick()
        editor().assertIsDisplayed()
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val folderOut = java.io.File(output, "nova115-updates-about").apply { check(isDirectory || mkdirs()) }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(folderOut, "home-${if (inner) "inner" else "cover"}.png").outputStream().use {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun openEditor(initial: NovaLauncherState, widgetSizes: ((LauncherWidget) -> List<LauncherCellSpan>)? = null) {
        val state = mutableStateOf(initial)
        compose.setContent {
            NovaLauncherScreen(state.value, listOf(phone, music), emptyList(), emptyMap(), true, false, LauncherUiActions(
                save = { next -> store.save(next).also { if (it) state.value = next } },
                launchApp = {}, launchShortcut = {}, openWorkspace = {}, selectHome = {}, continueWithCurrentHome = {},
                emergencyPhone = {}, reviewSanctuary = {}, setOutsideProtection = {}, chooseWallpaper = {},
                addWidget = {}, removeWidget = {}, exportLayout = {}, importLayout = {}, renderWidget = { _, _ -> },
                widgetSizes = widgetSizes,
            ))
        }
        compose.onNodeWithContentDescription("Launcher menu").performClick()
        compose.onNodeWithText("Edit Home").performClick()
        editor().assertIsDisplayed()
    }

    private fun editor() = compose.onNodeWithTag("launcher-layout-editor")

    private fun editCell(column: Int, row: Int): SemanticsNodeInteraction {
        val tag = "launcher-edit-cell-$column-$row"
        editor().performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag)
    }
}

