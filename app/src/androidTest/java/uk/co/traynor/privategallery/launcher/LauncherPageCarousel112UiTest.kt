package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class LauncherPageCarousel112UiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rule = RuleChain.outerRule(BrowserViewportRule {
        if (it.startsWith("inner")) 820 to 920 else 375 to 850
    }).around(compose)

    private val phone = LauncherApp("example.phone/.Main", "example.phone", "Phone")
    private val music = LauncherApp("example.music/.Main", "example.music", "Music")
    private val phoneItem = LauncherItem.App(phone.component)
    private val musicItem = LauncherItem.App(music.component)

    @Test fun coverEmptyHomeLongPressCarouselMovesPagesWithoutChangingInner() {
        val cover = LauncherLayout(pages = listOf(emptyList(), listOf(phoneItem)))
        val inner = LauncherLayout(pages = listOf(listOf(musicItem)))
        val widget = LauncherWidget(42, "example.phone/.Widget", wide = false, page = 1)
        var state by mutableStateOf(NovaLauncherState(configured = true, separateDisplays = true,
            cover = cover, inner = inner, widgets = listOf(widget)))
        var saveAllowed by mutableStateOf(true)
        var widgetRequest: Pair<Boolean, Int>? = null
        compose.setContent {
            NovaLauncherScreen(state, listOf(phone, music), emptyList(), emptyMap(), true, false,
                actions(save = { if (saveAllowed) { state = it; true } else false },
                    addWidgetAt = { wide, page -> widgetRequest = wide to page }))
        }
        compose.onNodeWithTag("launcher-home-gestures").performTouchInput {
            // Avoid the centered Edit button; this is an actual empty-space long press.
            longClick(Offset(width * .12f, height * .12f))
        }
        compose.onNodeWithTag("launcher-home-carousel").assertIsDisplayed()
        compose.onNodeWithText("Private widget preview fixture").assertDoesNotExist()
        compose.onNodeWithTag("launcher-home-preview-0").performTouchInput {
            down(center)
            advanceEventTime(800)
            moveBy(Offset(112.dp.toPx(), 0f))
            up()
        }
        compose.runOnIdle {
            assertEquals(listOf(listOf(phoneItem), emptyList()), state.cover.pages)
            assertEquals(1, state.cover.startPage)
            assertEquals(0, state.widgets.single().page)
            assertEquals(inner, state.inner)
        }
        compose.onNodeWithTag("launcher-layout-page").assertTextEquals("Page 2 of 2")
        compose.onNodeWithTag("launcher-home-preview-0").performClick()
        compose.onNodeWithTag("launcher-home-set-default").performClick()
        compose.runOnIdle { assertEquals(0, state.cover.startPage) }
        compose.onNodeWithText("Widgets").performClick()
        compose.runOnIdle { assertEquals(false to 0, widgetRequest) }

        // Rejecting a durable save must not move selection or fabricate a page.
        compose.runOnIdle { saveAllowed = false }
        compose.onNodeWithTag("launcher-home-add-page").performScrollTo().performClick()
        compose.onNodeWithTag("launcher-layout-page").assertTextEquals("Page 1 of 2")
        compose.runOnIdle {
            assertEquals(2, state.cover.pages.size)
            saveAllowed = true
        }
        compose.onNodeWithTag("launcher-home-add-page").performScrollTo().performClick()
        compose.onNodeWithTag("launcher-layout-page").assertTextEquals("Page 3 of 3")
        compose.onNodeWithTag("launcher-home-remove-page").performClick()
        compose.onNodeWithText("Remove page").performClick()
        compose.runOnIdle {
            assertEquals(2, state.cover.pages.size)
            assertEquals(inner, state.inner)
        }
    }

    @Test fun innerCarouselRetiresPageMutationsOnLockOrProtection() {
        var state by mutableStateOf(NovaLauncherState(configured = true, separateDisplays = true,
            cover = LauncherLayout(pages = listOf(listOf(phoneItem))),
            inner = LauncherLayout(pages = listOf(listOf(musicItem), emptyList()))))
        var page by mutableIntStateOf(0)
        var protected by mutableStateOf(false)
        var saves = 0
        compose.setContent {
            LauncherStudioTheme(state.appearance) {
                LauncherLayoutEditor(state, state.inner, true, page, listOf(phone, music), emptyMap(),
                    onEdit = { state = state.withLayout(true, it); saves++ },
                    onPage = { page = it },
                    actions = actions(save = { state = it; saves++; true }),
                    onBack = {}, protectedBySanctuary = protected)
            }
        }
        compose.onNodeWithTag("launcher-home-preview-1").performClick()
        compose.onNodeWithTag("launcher-home-remove-page").performClick()
        compose.onNodeWithText("Remove this Home page?").assertIsDisplayed()
        compose.runOnIdle { protected = true }
        compose.onNodeWithText("Remove this Home page?").assertDoesNotExist()
        compose.onNodeWithTag("launcher-home-set-default").assertIsNotEnabled()
        compose.onNodeWithTag("launcher-home-remove-page").assertIsNotEnabled()
        compose.onNodeWithTag("launcher-home-add-page").assertIsNotEnabled()
        compose.runOnIdle {
            protected = false
            state = state.copy(homeOptions = state.homeOptions.copy(layoutLocked = true))
        }
        compose.onNodeWithTag("launcher-home-set-default").assertIsNotEnabled()
        compose.onNodeWithTag("launcher-home-remove-page").assertIsNotEnabled()
        compose.onNodeWithTag("launcher-home-add-page").assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(0, saves)
            assertEquals(listOf(listOf(musicItem), emptyList()), state.inner.pages)
            assertEquals(listOf(listOf(phoneItem)), state.cover.pages)
        }
    }

    private fun actions(
        save: (NovaLauncherState) -> Boolean,
        addWidgetAt: ((Boolean, Int) -> Unit)? = null,
    ) = LauncherUiActions(
        save = save, launchApp = {}, launchShortcut = {}, openWorkspace = {}, selectHome = {},
        continueWithCurrentHome = {}, emergencyPhone = {}, reviewSanctuary = {},
        setOutsideProtection = {}, chooseWallpaper = {}, addWidget = {}, removeWidget = {},
        exportLayout = {}, importLayout = {}, renderWidget = { _, _ -> Text("Private widget preview fixture") },
        addWidgetAt = addWidgetAt,
    )
}
