package uk.co.traynor.privategallery

import android.view.WindowManager
import android.graphics.Bitmap
import android.graphics.Color
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.hidden.HiddenRepository
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.home2.HiddenFavouritePhotoPreference
import uk.co.traynor.privategallery.home2.PrivateWorkspaceAppearance
import uk.co.traynor.privategallery.home2.PrivateWorkspaceLayout
import uk.co.traynor.privategallery.home2.PrivateWorkspacePreference
import androidx.compose.runtime.MutableState
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.browser.hidden.HiddenConnectionPolicy
import uk.co.traynor.privategallery.core.security.ScreenPrivacyPreference
import uk.co.traynor.privategallery.ui.BrowserBetaAcknowledgement

class HiddenSpaceDashboardUiTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: org.junit.rules.TestRule = org.junit.rules.RuleChain
        .outerRule(IsolatedHomeStorageRule(includeHiddenMedia = true)).around(compose)

    @Test fun hiddenDashboardOpensSharedNotesAndLocksWithoutExposingPrivateTiles() {
        val activity = compose.activity
        val state = ViewModelProvider(activity)[ProtectedSessionState::class.java]
        val preferences = ScreenPrivacyPreference(activity)
        val previousCapture = preferences.isAllowed
        try {
            compose.onNodeWithTag("hidden-space-apps").assertDoesNotExist()
            compose.runOnIdle {
                check(preferences.setAllowed(true))
                openHiddenSpaceFixtureDashboard(activity, state)
            }
            openOverviewFromWorkspace()
            compose.onNodeWithTag("hidden-app-nova-notes-draft").assertIsDisplayed().performClick()
            compose.onNodeWithText("Nova Notes").assertIsDisplayed()
            compose.runOnIdle {
                assertTrue((activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0)
            }
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithTag("hidden-space-apps").assertIsDisplayed()
            compose.onNodeWithContentDescription("Lock Space").performClick()
            compose.onNodeWithTag("hidden-space-apps").assertDoesNotExist()
            compose.runOnIdle { assertFalse(state.hidden.session.isUnlocked) }
        } finally {
            compose.runOnIdle {
                check(preferences.setAllowed(previousCapture))
                activity.panicExit()
            }
        }
    }

    @Test fun modernWorkspaceHeartPicksAndReopensTheProtectedViewer() {
        val activity = compose.activity
        check(activity.packageName.endsWith(".hiddenprototype"))
        val state = ViewModelProvider(activity)[ProtectedSessionState::class.java]
        val screenshot = ScreenPrivacyPreference(activity)
        val allowBefore = screenshot.isAllowed
        val fileName = "fixture-favourite-${UUID.randomUUID()}.png"
        var imported: String? = null
        fun visible(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        try {
            compose.runOnIdle {
                check(screenshot.setAllowed(false))
                openHiddenSpaceFixtureDashboard(activity, state, modern = true)
                val image = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
                val bytes = try {
                    image.eraseColor(Color.MAGENTA)
                    ByteArrayOutputStream().use { stream ->
                        check(image.compress(Bitmap.CompressFormat.PNG, 100, stream))
                        stream.toByteArray()
                    }
                } finally { image.recycle() }
                try {
                    imported = HiddenRepository(activity, state.hidden.session)
                        .importMedia(fileName, "image/png", ByteArrayInputStream(bytes)).id
                } finally { bytes.fill(0) }
                EvidenceAccess.hidden(activity, state.hidden.session) { true }.use { access ->
                    SpaceContext(activity, access).use { space ->
                        val shortcut = HiddenFavouritePhotoPreference(space)
                        assertTrue(shortcut.remove())
                        assertTrue(shortcut.show(true))
                    }
                }
            }
            compose.waitUntil(15_000) { visible("hidden-favourite-photo") }
            compose.onNodeWithContentDescription(fileName).assertDoesNotExist()
            compose.onNodeWithTag("hidden-favourite-photo").performClick()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithContentDescription(fileName).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription(fileName).performClick()
            compose.onNodeWithText("Set favourite photo").performClick()
            compose.waitUntil(15_000) { visible("hidden-favourite-photo") }
            compose.onNodeWithTag("hidden-favourite-photo").performClick()
            compose.waitUntil(15_000) { visible("viewer-image") }
            compose.onNodeWithTag("viewer-image").assertIsDisplayed()
            compose.runOnIdle {
                assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                activity.onBackPressedDispatcher.onBackPressed()
            }
            compose.waitUntil(15_000) { visible("hidden-favourite-photo") }
            compose.onNodeWithContentDescription(fileName).assertDoesNotExist()
        } finally {
            compose.runOnIdle {
                if (state.hidden.session.isUnlocked) {
                    val repository = HiddenRepository(activity, state.hidden.session)
                    imported?.let { id -> repository.trash(listOf(id)); repository.deletePermanently(id) }
                    EvidenceAccess.hidden(activity, state.hidden.session) { true }.use { access ->
                        SpaceContext(activity, access).use { HiddenFavouritePhotoPreference(it).remove() }
                    }
                }
                check(screenshot.setAllowed(allowBefore))
                activity.panicExit()
            }
        }
    }

    @Test fun modernDeviceGalleryAndVaultRemainDistinctWithinAuthenticatedHiddenSpace() {
        val activity = compose.activity
        val state = ViewModelProvider(activity)[ProtectedSessionState::class.java]
        fun visible(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        try {
            compose.runOnIdle { openHiddenSpaceFixtureDashboard(activity, state, modern = true) }
            val hiddenAuthority = state.hidden.session.authentication()
            compose.waitUntil(15_000) { visible("private-modern-workspace") }
            compose.onNodeWithTag("workspace-session-status").assertIsDisplayed()
            compose.onNodeWithTag("workspace-search-action").assertHasClickAction()
            compose.onNodeWithTag("workspace-section-private-library").assertExists()
            compose.onNodeWithTag("workspace-navigation").assertIsDisplayed()
            compose.onNodeWithTag("private-modern-workspace")
                .performScrollToNode(hasTestTag("workspace-destination-photos"))
            compose.onNodeWithTag("workspace-destination-photos").assertIsDisplayed().performClick()
            compose.waitUntil(15_000) { visible("device-gallery") }
            compose.onNodeWithTag("device-gallery").assertIsDisplayed()
            compose.onNodeWithText("Device Gallery").assertIsDisplayed()

            fun assertOnlyHiddenAuthenticated() {
                assertTrue(state.hidden.selected)
                assertTrue(state.hidden.authenticated)
                assertTrue(state.hidden.session.isAuthenticationCurrent(hiddenAuthority))
                assertFalse(state.primaryGallery)
                assertFalse(state.session.isUnlocked)
                assertNull(state.key)
            }
            compose.runOnIdle {
                assertOnlyHiddenAuthenticated()
                assertFalse(state.hidden.visible)
            }

            // The very same source switch must work from either gallery without
            // requiring a Primary credential or admitting a different owner.
            compose.onNodeWithContentDescription("Gallery sources").performClick()
            compose.onNodeWithText("Hidden Gallery").performClick()
            compose.waitUntil(15_000) { !visible("device-gallery") }
            compose.runOnIdle {
                assertOnlyHiddenAuthenticated()
                assertTrue(state.hidden.visible)
                assertEquals(Route.VAULT, state.hidden.destination)
            }
            compose.onNodeWithContentDescription("Gallery sources").performClick()
            compose.onNodeWithText("Device Gallery").performClick()
            compose.waitUntil(15_000) { visible("device-gallery") }
            compose.onNodeWithTag("device-gallery").assertIsDisplayed()
            compose.runOnIdle {
                assertOnlyHiddenAuthenticated()
                assertFalse(state.hidden.visible)
            }
        } finally {
            compose.runOnIdle { activity.panicExit() }
        }
    }

    private fun openOverviewFromWorkspace() {
        compose.waitUntil(5_000) { compose.onNodeWithTag("hidden-workspace-pager").isDisplayed() }
        compose.onNodeWithTag("hidden-space-apps").assertDoesNotExist()
        compose.onNodeWithContentDescription("Home menu").performClick()
        compose.onNodeWithText("Hidden overview").performClick()
        compose.onNodeWithTag("hidden-space-apps").assertIsDisplayed()
    }

    @Test fun workspaceDrawerOpensLabsAndHomeReturnsToTheWorkspace() {
        val activity = compose.activity
        val state = ViewModelProvider(activity)[ProtectedSessionState::class.java]
        try {
            compose.onNodeWithTag("hidden-workspace-pager").assertDoesNotExist()
            compose.runOnIdle { openHiddenSpaceFixtureDashboard(activity, state) }
            compose.onNodeWithTag("hidden-workspace-pager").assertIsDisplayed()
            compose.onNodeWithTag("open-apps").performClick()
            compose.onNodeWithTag("drawer-search").performTextInput("Nova Notes")
            compose.onNodeWithTag("app-nova-notes-draft").performClick()
            compose.onNodeWithText("Nova Notes").assertIsDisplayed()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithTag("drawer-sheet").assertIsDisplayed()
            compose.onNodeWithContentDescription("Close app drawer").performClick()
            compose.onNodeWithTag("hidden-workspace-pager").assertIsDisplayed()
            compose.onNodeWithContentDescription("Home menu").performClick()
            compose.onNodeWithText("Lock Space").performClick()
            compose.onNodeWithTag("hidden-workspace-pager").assertDoesNotExist()
            compose.runOnIdle { assertFalse(state.hidden.session.isUnlocked) }
        } finally {
            compose.runOnIdle { activity.panicExit() }
        }
    }

    @Test fun dashboardRoutesBuiltInBrowserAndTorThroughSeparateAdmissions() {
        val activity = compose.activity
        val state = ViewModelProvider(activity)[ProtectedSessionState::class.java]
        val primaryNotice = activity.getSharedPreferences("nova-browser-beta", 0)
        val hiddenNotice = activity.getSharedPreferences("nova-hidden-browser-beta", 0)
        val previous = listOf(primaryNotice, hiddenNotice).map { it.getInt("notice-revision", -1) }
        try {
            compose.runOnIdle {
                assertTrue(BrowserBetaAcknowledgement(activity).accept())
                assertTrue(hiddenNotice.edit().remove("notice-revision").commit())
                openHiddenSpaceFixtureDashboard(activity, state)
            }
            openOverviewFromWorkspace()
            val dashboard = compose.onNodeWithTag("hidden-space-apps")
            for ((tag, mode) in listOf(
                "hidden-app-browser-v1" to HiddenConnectionPolicy.Mode.VPN_ONLY,
                "hidden-app-hidden-tor" to HiddenConnectionPolicy.Mode.TOR_ONLY,
            )) {
                dashboard.performScrollToNode(hasTestTag(tag))
                compose.onNodeWithTag(tag).assertIsDisplayed().performClick()
                compose.onNodeWithText("Beta browser privacy").assertIsDisplayed()
                compose.runOnIdle {
                    assertEquals(mode, activity.novaHiddenBrowserMode)
                    assertEquals(Route.BROWSER, state.hidden.destination)
                    assertNull("Hidden requires its own acknowledgement before network admission", activity.hiddenBrowserOwner)
                }
                compose.onNodeWithText("Return Home").performClick()
                compose.onNodeWithTag("hidden-workspace-pager").assertIsDisplayed()
                openOverviewFromWorkspace()
                dashboard.assertIsDisplayed()
            }
        } finally {
            compose.runOnIdle {
                listOf(primaryNotice, hiddenNotice).zip(previous).forEach { (prefs, value) ->
                    prefs.edit().apply {
                        if (value == -1) remove("notice-revision") else putInt("notice-revision", value)
                    }.commit()
                }
                activity.panicExit()
            }
        }
    }
}

internal fun openHiddenSpaceFixtureDashboard(activity: MainActivity, state: ProtectedSessionState, modern: Boolean = false) {
    state.session.lock()
    state.key = null
    assertTrue(state.hidden.session.complete(state.hidden.session.beginAuthentication(), ByteArray(32) { HIDDEN_HOME_TEST_KEY_BYTE }))
    EvidenceAccess.hidden(activity, state.hidden.session) { true }.use { access ->
        SpaceContext(activity, access).use { space ->
            val layout = if (modern) PrivateWorkspaceLayout.MODERN else PrivateWorkspaceLayout.LEGACY
            check(PrivateWorkspacePreference(space).save(PrivateWorkspaceAppearance(layout)))
        }
    }
    state.hidden.select(Route.VAULT)
    state.hidden.authenticated = true
    state.homeVisible = true
    state.homeHiddenAuthentication = state.hidden.session.authentication()
    state.route = Route.VAULT
    @Suppress("UNCHECKED_CAST")
    val route = MainActivity::class.java.getDeclaredField("route\$delegate")
        .apply { isAccessible = true }.get(activity) as MutableState<Route>
    route.value = Route.VAULT
}
