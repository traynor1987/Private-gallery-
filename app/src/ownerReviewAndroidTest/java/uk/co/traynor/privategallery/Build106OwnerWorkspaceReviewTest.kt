package uk.co.traynor.privategallery

import androidx.compose.runtime.MutableState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.novaos2.captureNovaOwnerView
import uk.co.traynor.privategallery.novaos2.ownerInterfaceReviewEnabled
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class Build106OwnerWorkspaceReviewTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule val rules = RuleChain.outerRule(BrowserViewportRule {
        if (it.startsWith("inner")) 820 to 920 else 375 to 850
    }).around(compose)

    @Test fun coverOwnerWorkspace() = captureWorkspaces("cover")

    @Test fun innerOwnerWorkspace() = captureWorkspaces("inner")

    private fun captureWorkspaces(display: String) {
        assumeTrue(ownerInterfaceReviewEnabled())
        val activity = compose.activity
        val state = ViewModelProvider(activity)[ProtectedSessionState::class.java]
        val primaryKey = ByteArray(32) { 61 }
        try {
            compose.runOnIdle {
                check(BuildConfig.HIDDEN_PROTOTYPE && !state.session.isUnlocked && !state.hidden.session.isUnlocked)
                state.hidden.leave()
                state.key = primaryKey
                state.session.unlock()
                state.route = Route.VAULT
                @Suppress("UNCHECKED_CAST")
                val route = MainActivity::class.java.getDeclaredField("route\$delegate")
                    .apply { isAccessible = true }.get(activity) as MutableState<Route>
                route.value = Route.VAULT
                activity.returnPrivateHome()
            }
            captureSpace("primary", display, "Primary Space")
            compose.runOnIdle { openHiddenSpaceFixtureDashboard(activity, state, modern = true) }
            captureSpace("hidden", display, "Hidden Space")
        } finally {
            compose.runOnIdle { activity.panicExit() }
            primaryKey.fill(0)
        }
    }

    private fun captureSpace(space: String, display: String, title: String) {
        val activity = compose.activity
        val home = compose.onNodeWithTag("private-modern-workspace")
        compose.waitUntil(10_000) {
            compose.runOnIdle { !activity.privacyCoverVisible() } && home.isDisplayed()
        }
        compose.onNodeWithText(title).assertIsDisplayed()
        captureNovaOwnerView(activity, "modern-$space-$display")
        compose.onNodeWithTag("workspace-tab-workspace-apps").performClick()
        compose.onNodeWithTag("workspace-app-library").assertIsDisplayed()
        captureNovaOwnerView(activity, "apps-$space-$display")
        compose.onNodeWithTag("workspace-tab-home").performClick()
        compose.onNodeWithContentDescription("Open Settings").performClick()
        compose.onNodeWithText("Appearance").assertIsDisplayed()
        captureNovaOwnerView(activity, "settings-$space-$display")
        compose.onNodeWithTag("workspace-tab-home").performClick()
    }
}
