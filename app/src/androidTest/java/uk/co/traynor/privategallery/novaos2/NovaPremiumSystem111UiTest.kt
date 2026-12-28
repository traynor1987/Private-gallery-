package uk.co.traynor.privategallery.novaos2

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import uk.co.traynor.privategallery.ui.LocalNovaPremium
import uk.co.traynor.privategallery.ui.BrowserViewportRule
import org.junit.rules.RuleChain
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.ui.NovaAppearanceStyle
import uk.co.traynor.privategallery.ui.novaColorScheme

class NovaPremiumSystem111UiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rule = RuleChain.outerRule(BrowserViewportRule { 398 to 880 }).around(compose)

    @Test fun premiumPaletteKeepsReadableLightAndDarkPairs() {
        fun contrast(a: Color, b: Color): Float {
            val x = a.luminance()
            val y = b.luminance()
            return (maxOf(x,y)+0.05f)/(minOf(x,y)+0.05f)
        }
        for (dark in listOf(false, true)) {
            val c = novaColorScheme(NovaAppearanceStyle.PREMIUM, dark)
            listOf(c.onPrimary to c.primary, c.onPrimaryContainer to c.primaryContainer,
                c.onSecondary to c.secondary, c.onSecondaryContainer to c.secondaryContainer,
                c.onBackground to c.background, c.onSurface to c.surface,
                c.onSurfaceVariant to c.surfaceVariant, c.onSurface to c.surfaceContainerHigh,
                c.primary to c.surfaceContainer).forEach { (a,b) ->
                assertTrue("Premium palette minimum text contrast", contrast(a,b) >= 4.5f)
            }
            assertTrue("Classic remains a distinct choice",
                c.primary != novaColorScheme(NovaAppearanceStyle.CLASSIC, dark).primary)
        }
    }

    @Test fun permissionsDetailsExpandWithoutGrantingAndExistingAndroidRouteRemains() {
        var route: String? = null
        val full = "Review saved manual restrictions in AI provider settings. Every external question still requires the selected provider and exact content to be reviewed before sending."
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge()
            @Suppress("DEPRECATION")
            compose.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        compose.setContent {
            MaterialTheme(colorScheme = novaColorScheme(NovaAppearanceStyle.PREMIUM, true)) {
                androidx.compose.material3.Surface(androidx.compose.ui.Modifier.systemBarsPadding()) {
                CompositionLocalProvider(LocalNovaPremium provides true) {
                    NovaPermissionsContent(null, null, {}, { route = it }, {})
                }
                }
            }
        }
        captureNovaSystem("nova-111-permissions-cover")
        compose.onNodeWithText(full).assertDoesNotExist()
        compose.onNodeWithText("AI and cloud providers").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText(full).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(null, route) }
        compose.onNodeWithText("AI and cloud providers").performScrollTo().performClick()
        compose.onNodeWithText(full).assertDoesNotExist()
        compose.onNodeWithText("Manage default messaging app").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, route) }
    }
}
