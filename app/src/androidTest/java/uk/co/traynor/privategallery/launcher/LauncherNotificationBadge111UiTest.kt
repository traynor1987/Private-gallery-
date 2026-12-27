package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.Decision
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class LauncherNotificationBadge111UiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules = RuleChain.outerRule(BrowserViewportRule { 375 to 850 }).around(compose)
    private val nomi = LauncherApp("example.nomi/.Main", "example.nomi", "Nomi.ai")
    private val messenger = LauncherApp("example.messenger/.Main", "example.messenger", "Messenger")
    private val messages = LauncherBuiltIn.WHATS_UP.app("example.nova")
    private val apps = listOf(nomi, messenger, messages).associateBy(LauncherApp::component)
    private val nomiSource = LauncherNotificationBadgePolicy.Source(nomi.packageName, null)
    private val messengerSource = LauncherNotificationBadgePolicy.Source(messenger.packageName, null)

    @Test fun coverHomeFolderDockShareNumericAndDotBadgesAndDismissalWithoutChangingLaunch() {
        val active = mutableStateOf(mapOf(
            nomiSource to LauncherNotificationBadgePolicy.Badge(null, false),
            messengerSource to LauncherNotificationBadgePolicy.Badge(3, false)))
        val decisions = mutableStateOf(emptyMap<String, Decision>())
        val folder = LauncherItem.Folder("Social", listOf(nomi.component, messenger.component))
        var launched: LauncherItem? = null
        compose.setContent {
            CompositionLocalProvider(LocalLauncherNotificationBadges provides active.value,
                LocalLauncherUnreadCounts provides mapOf(messages.component to 7)) {
                Column {
                    Box(Modifier.width(96.dp)) {
                        LauncherTile(LauncherItem.App(nomi.component), LauncherAppearance(), apps, decisions.value, {})
                    }
                    Box(Modifier.width(96.dp)) {
                        LauncherTile(folder, LauncherAppearance(), apps, decisions.value, { launched = folder })
                    }
                    val gestures = remember { LauncherIconGestures(false) { null } }
                    LauncherSharedDock(listOf(LauncherItem.App(messenger.component), LauncherItem.App(messages.component)),
                        LauncherAppearance(), LauncherDockOptions(), apps, decisions.value, compact = false,
                        gestures = gestures, open = { launched = it }, visible = { true },
                        smartMembers = { emptyList() }, active = true)
                }
            }
        }
        compose.onAllNodesWithTag("launcher-notification-dot", useUnmergedTree = true).assertCountEquals(2)
        compose.onNodeWithContentDescription("Nomi.ai, new notifications").assertIsDisplayed()
        compose.onNodeWithContentDescription("Social, new notifications").performClick()
        compose.runOnIdle { assertEquals(folder, launched) }
        compose.onNodeWithTag("launcher-notification-badge-3", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Messenger, 3 notifications").performClick()
        compose.runOnIdle { assertEquals(LauncherItem.App(messenger.component), launched) }
        compose.onNodeWithTag("launcher-carrier-unread-7", useUnmergedTree = true).assertIsDisplayed()
        compose.runOnIdle { active.value = mapOf(messengerSource to LauncherNotificationBadgePolicy.Badge(3, false)) }
        compose.onAllNodesWithTag("launcher-notification-dot", useUnmergedTree = true).assertCountEquals(0)
        compose.onAllNodesWithTag("launcher-notification-badge-3", useUnmergedTree = true).assertCountEquals(2)
        compose.runOnIdle { decisions.value = mapOf(messenger.component to Decision.UNAPPROVED) }
        compose.onAllNodesWithTag("launcher-notification-badge-3", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun coverAlphabeticalLibraryRendersNomiDotAndMessengerNumber() {
        val active = mutableStateOf(mapOf(
            nomiSource to LauncherNotificationBadgePolicy.Badge(null, false),
            messengerSource to LauncherNotificationBadgePolicy.Badge(5, false)))
        val query = mutableStateOf("Nomi")
        compose.setContent {
            CompositionLocalProvider(LocalLauncherNotificationBadges provides active.value) {
                val gestures = remember { LauncherIconGestures(false) { null } }
                LauncherLibrary(LauncherAppearance(), launcherLibraryGroups(apps.values.toList()),
                    selectedCategory = null, query = query.value, onQuery = {}, onCategory = {},
                    onBack = {}, onDrawer = {}, onApp = {}, decisions = emptyMap(),
                    gestures = gestures, embedded = true)
            }
        }
        compose.onNodeWithTag("launcher-library-notification-${nomi.component}", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Nomi.ai, new notifications").assertIsDisplayed()
        compose.runOnIdle { query.value = "Messenger" }
        compose.onNodeWithTag("launcher-library-notification-${messenger.component}", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Messenger, 5 notifications").assertIsDisplayed()
        compose.runOnIdle { active.value = emptyMap() }
        compose.onNodeWithTag("launcher-library-notification-${messenger.component}", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Messenger").assertIsDisplayed()
    }
}
