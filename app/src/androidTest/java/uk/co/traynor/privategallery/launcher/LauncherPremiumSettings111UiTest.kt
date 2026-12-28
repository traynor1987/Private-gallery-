package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.novaos2.captureNovaSystem
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class LauncherPremiumSettings111UiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rule = RuleChain.outerRule(BrowserViewportRule {
        if (it.startsWith("unfolded")) 820 to 920 else 375 to 850
    }).around(compose)

    private val state = mutableStateOf(NovaLauncherState(configured = true))
    private val route = mutableStateOf<LauncherSettingsCategory?>(null)
    private var saves = 0
    private var systemsOpened = 0
    private var permissionsOpened = 0
    private var edits = 0

    private fun show(wide: Boolean, protected: Boolean = false) {
        val actions = LauncherUiActions(
            save = { state.value = it; saves++; true },
            launchApp = {}, launchShortcut = {}, openWorkspace = {}, selectHome = {},
            continueWithCurrentHome = {}, emergencyPhone = {}, reviewSanctuary = {},
            setOutsideProtection = {}, chooseWallpaper = {}, addWidget = {}, removeWidget = {},
            exportLayout = {}, importLayout = {}, renderWidget = { _, _ -> },
        )
        compose.setContent {
            LauncherStudioTheme(state.value.appearance) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Box((if (wide) Modifier.fillMaxSize() else Modifier.width(360.dp).fillMaxHeight())) {
                        LauncherSettings(
                            state.value, emptyMap(), emptyList(), actions,
                            defaultHome = true, outsideProtection = false, protectedBySanctuary = protected,
                            onBack = {}, onEdit = { edits++ }, category = route.value,
                            onCategory = { route.value = it }, onNotificationCompatibility = {},
                            wide = wide, onNovaSystems = { systemsOpened++ }, onPermissions = { permissionsOpened++ },
                        )
                    }
                }
            }
        }
    }

    @Test fun coverSearchOpensExistingCategoryAndDoesNotChangePreferences() {
        show(wide = false)
        compose.onNodeWithTag("launcher-settings-search").assertIsDisplayed()
        captureNovaSystem("launcher-111-settings-cover-menu")
        compose.onNodeWithTag("launcher-settings-search").performTextInput("grid density")
        compose.onNodeWithTag("launcher-settings-category-layout").assertIsDisplayed()
        compose.onNodeWithTag("launcher-settings-category-home").assertDoesNotExist()
        compose.onNodeWithText("Permissions & Access").assertDoesNotExist()
        compose.onNodeWithTag("launcher-settings-category-layout").performClick()
        compose.onNodeWithTag("launcher-settings-layout").assertIsDisplayed()
        compose.onNodeWithText("Separate Fold layouts").assertIsDisplayed()
        captureNovaSystem("launcher-111-settings-cover-layout")
        compose.runOnIdle {
            assertEquals(LauncherSettingsCategory.LAYOUT, route.value)
            assertEquals(0, saves)
            assertEquals(0, systemsOpened)
            assertEquals(0, permissionsOpened)
            assertEquals(0, edits)
        }
    }

    @Test fun unfoldedGridDropdownSavesOnlyTheChosenDisplayAndLockStillBlocksEdit() {
        val original = NovaLauncherState(configured = true, separateDisplays = true)
        state.value = original
        route.value = LauncherSettingsCategory.LAYOUT
        show(wide = true)
        val list = compose.onNodeWithTag("launcher-settings-layout")
        captureNovaSystem("launcher-111-settings-inner-layout")
        list.performScrollToNode(hasText("Grid density"))
        compose.onNodeWithText("Grid density").performClick()
        compose.runOnIdle { assertEquals(0, saves) }
        compose.onNodeWithTag("launcher-option-Grid density-DENSE").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, saves)
            assertEquals(original.appearance.grid, state.value.appearance.grid)
            assertEquals(LauncherGrid.DENSE, state.value.appearance.studio.innerGrid)
            assertEquals(original.cover, state.value.cover)
            assertEquals(original.inner, state.value.inner)
        }
        list.performScrollToNode(hasText("Lock Home layout"))
        compose.onNodeWithText("Lock Home layout").performClick()
        list.performScrollToNode(hasText("Edit Home pages, dock and widgets"))
        compose.onNodeWithText("Edit Home pages, dock and widgets").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(0, edits); assertEquals(2, saves) }
    }

    @Test fun protectedLayoutRetiresFoldSetupAndLeavesResetDockDisabled() {
        route.value = LauncherSettingsCategory.LAYOUT
        show(wide = false, protected = true)
        compose.onNodeWithText("Separate Fold layouts").assertIsDisplayed()
        compose.onNodeWithText("Inner display setup").assertDoesNotExist()
        val list = compose.onNodeWithTag("launcher-settings-layout")
        list.performScrollToNode(hasText("Reset Dock Layout"))
        compose.onNodeWithText("Reset Dock Layout").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(0, saves) }
    }
}
