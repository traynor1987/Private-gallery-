package uk.co.traynor.privategallery.ui

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Switch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.ui.AppTheme
import uk.co.traynor.privategallery.novaos2.captureNovaSystem

/** Synthetic compact chrome: larger accessibility font, both Fold pane widths and exact click ownership. */
class NovaCompactDesign111UiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules = RuleChain.outerRule(BrowserViewportRule(fontScale = 1.3f) {
        if (it.startsWith("unfolded")) 700 to 850 else 350 to 850
    }).around(compose)

    private fun verify(theme: AppTheme) {
        val checked = mutableStateOf(false)
        var routeClicks = 0
        var protectedClicks = 0
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge()
            @Suppress("DEPRECATION")
            compose.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        compose.setContent {
            PrivateGalleryTheme(theme, useSystemAppearanceMode = false) {
                Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState())) {
                    NovaCompactStatus("Private session active",
                        "Your library and tools are available inside this space.", Icons.Default.Security)
                    NovaCompactSection("Private library") {
                        NovaCompactRow("Private Gallery", "Browse encrypted photos and videos", Icons.Default.PhotoLibrary,
                            modifier = Modifier.testTag("fixture-open"), onClick = { routeClicks++ })
                        NovaCompactDivider()
                        NovaCompactRow("Locked destination", "Authentication is required", Icons.Default.Lock,
                            modifier = Modifier.testTag("fixture-locked"), enabled = false, onClick = { protectedClicks++ })
                        NovaCompactDivider()
                        NovaCompactRow("Explicit privacy preference", "Only this switch changes the preference.",
                            trailing = {
                                Switch(checked.value, onCheckedChange = { checked.value = it },
                                    modifier = Modifier.testTag("fixture-switch"))
                            })
                    }
                }
            }
        }
        captureNovaSystem(if (theme == AppTheme.DARK) "nova-111-compact-components-cover" else "nova-111-compact-components-inner")
        compose.onNodeWithText("Private session active", useUnmergedTree = true)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNodeWithTag("fixture-open").performScrollTo().assertIsDisplayed().assertHasClickAction().performClick()
        assertTrue(compose.onNodeWithTag("fixture-open").fetchSemanticsNode().boundsInRoot.height >= 48f)
        compose.onNodeWithTag("fixture-locked").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("fixture-switch").performScrollTo().assertIsOff().performClick().assertIsOn()
        compose.runOnIdle {
            assertEquals(1, routeClicks)
            assertEquals(0, protectedClicks)
            assertTrue(checked.value)
        }
    }
    @Test fun coverDarkLargeTextKeepsCompactRoutesAndSwitchSeparate() = verify(AppTheme.DARK)
    @Test fun unfoldedLightLargeTextKeepsCompactRoutesAndSwitchSeparate() = verify(AppTheme.LIGHT)
}
