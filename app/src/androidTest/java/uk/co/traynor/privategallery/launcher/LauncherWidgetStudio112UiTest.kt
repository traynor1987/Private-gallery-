package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class LauncherWidgetStudio112UiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    private val viewport = BrowserViewportRule { method ->
        when {
            method.startsWith("cover") -> 375 to 850
            method.startsWith("inner") -> 820 to 920
            else -> null
        }
    }
    @get:Rule val rules: TestRule = RuleChain.outerRule(viewport).around(compose)

    private val calendar = LauncherWidgetChoice("fixture.calendar/.Agenda", "Agenda", "Calendar app")
    private val player = LauncherWidgetChoice("fixture.media/.Playback", "Playback controls", "Media player")
    private val weather = LauncherWidgetChoice("fixture.weather/.Forecast", "Forecast", "Weather app")
    private val battery = LauncherWidgetChoice("fixture.battery/.Power", "Power status", "Battery app")
    private val wave = LauncherWidgetChoice("fixture.media/.Waveform", "Waveform", "Media player")
    private val all = listOf(calendar, player, weather, battery, wave)
    private val size = LauncherCellSpan(2, 1)

    @Test fun coverVisualSearchPlacesOnlyTheExactSelectedWidgetAndFreeCell() {
        var placed: Triple<LauncherWidgetChoice, LauncherCellSpan, LauncherCell>? = null
        val page = LauncherHomePage(LauncherCellGrid(4, 4), listOf(LauncherCell(0, 0).rect()), emptyMap())
        compose.setContent {
            LauncherWidgetStudio(page, all, sizes = { listOf(size) }, artwork = { _, _ -> null },
                onBack = {}, onPlace = { choice, span, cell -> placed = Triple(choice, span, cell) })
        }
        compose.onNodeWithTag("launcher-widget-search").performTextInput("media playback")
        compose.onNodeWithTag("launcher-widget-preview:${player.id}").assertExists()
        compose.onNodeWithTag("launcher-widget-preview:${calendar.id}").assertDoesNotExist()
        compose.onNodeWithText("Preview unavailable").assertExists()
        compose.onNodeWithTag("launcher-widget-place").assertIsNotEnabled()
        compose.onNodeWithTag("launcher-widget-preview:${player.id}").performClick()
        compose.onNodeWithTag("launcher-widget-placement-editor").assertExists()
        compose.onNodeWithTag("launcher-widget-place").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(Triple(player, size, LauncherCell(1, 0)), placed) }
    }

    @Test fun innerExpandableProviderNeverPlacesUnsupportedOrNonmatchingWidgets() {
        var placed: LauncherWidgetChoice? = null
        val page = LauncherHomePage(LauncherCellGrid(6, 4), emptyList(), emptyMap())
        compose.setContent {
            LauncherWidgetStudio(page, all, sizes = { if (it == wave) emptyList() else listOf(size) },
                artwork = { _, _ -> null }, onBack = {}, onPlace = { choice, _, _ -> placed = choice })
        }
        // The representative gallery is bounded to four distinct providers. The
        // second media widget is still reachable through its expandable provider.
        compose.onNodeWithTag("launcher-widget-preview:${wave.id}").assertDoesNotExist()
        val list = compose.onNodeWithTag("launcher-widget-studio")
        list.performScrollToNode(hasTestTag("launcher-widget-provider:fixture.media"))
        compose.onNodeWithTag("launcher-widget-provider:fixture.media").performClick()
        list.performScrollToNode(hasText("Waveform"))
        compose.onNodeWithText("Waveform").performClick()
        compose.onNodeWithText("This widget has no supported size for this display.").assertExists()
        compose.onNodeWithTag("launcher-widget-place").assertIsNotEnabled()
        list.performScrollToNode(hasTestTag("launcher-widget-search"))
        compose.onNodeWithTag("launcher-widget-search").performTextInput("unknown widget")
        compose.onNodeWithText("No matching widgets").assertExists()
        compose.onNodeWithTag("launcher-widget-place").assertIsNotEnabled()
        compose.runOnIdle { assertNull(placed) }
    }
}
