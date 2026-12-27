package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.Decision
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class LauncherUnreadBadge107UiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules = RuleChain.outerRule(BrowserViewportRule {
        if (it.startsWith("inner")) 820 to 920 else 375 to 850
    }).around(compose)
    private val messages = LauncherBuiltIn.WHATS_UP.app("example.nova")
    private val other = LauncherApp("example.other/.Main", "example.other", "Other")
    private val apps = listOf(messages, other).associateBy(LauncherApp::component)

    @Test fun capturedBadgeDefaultsOnButPreservesAnExplicitOwnerOptOut() {
        val context = compose.activity.applicationContext
        val preferences = context.getSharedPreferences("nova_launcher_unread_display", android.content.Context.MODE_PRIVATE)
        val key = "captured-safe-unread-home"
        val previous = if (preferences.contains(key)) preferences.getBoolean(key, false) else null
        try {
            preferences.edit().remove(key).commit()
            assertEquals(true, LauncherCapturedUnreadBadgePreference.enabled(context))
            LauncherCapturedUnreadBadgePreference.set(context, false)
            assertEquals(false, LauncherCapturedUnreadBadgePreference.enabled(context))
            // Simulate a subsequent read of the saved setting (no in-memory migration that re-enables it).
            assertEquals(false, preferences.getBoolean(key, true))
            assertEquals(false, LauncherCapturedUnreadBadgePreference.enabled(context))
        } finally {
            if (previous == null) preferences.edit().remove(key).commit()
            else preferences.edit().putBoolean(key, previous).commit()
        }
    }

    @Test fun coverFolderAndDockUseExactKnownUnreadWithoutChangingLaunch() = verifyTileAndDock()

    @Test fun innerFolderAndDockUseExactKnownUnreadWithoutChangingLaunch() = verifyTileAndDock()

    @Test fun coverAlphabeticalLibraryUsesTheSameCountAndRemovesItWhenUnavailable() {
        val counts = mutableStateOf(mapOf(messages.component to 12))
        val decisions = mutableStateOf(emptyMap<String, Decision>())
        var launched: LauncherApp? = null
        compose.setContent {
            CompositionLocalProvider(LocalLauncherUnreadCounts provides counts.value) {
                val gestures = remember { LauncherIconGestures(false) { null } }
                LauncherLibrary(
                    LauncherAppearance(), launcherLibraryGroups(apps.values.toList()),
                    selectedCategory = null, query = "What", onQuery = {},
                    onCategory = {}, onBack = {}, onDrawer = {}, onApp = { launched = it },
                    decisions = decisions.value, gestures = gestures, embedded = true,
                )
            }
        }
        val tag = "launcher-library-unread-${messages.component}"
        compose.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("What’s Up, 12 unread messages").performClick()
        compose.runOnIdle { assertEquals(messages, launched) }
        compose.runOnIdle { decisions.value = mapOf(messages.component to Decision.UNAPPROVED) }
        compose.onNodeWithTag(tag, useUnmergedTree = true).assertDoesNotExist()
        compose.runOnIdle { decisions.value = emptyMap(); counts.value = emptyMap() }
        compose.onNodeWithTag(tag, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("What’s Up").assertIsDisplayed()
    }

    private fun verifyTileAndDock() {
        val counts = mutableStateOf(mapOf(messages.component to 12))
        val decisions = mutableStateOf(emptyMap<String, Decision>())
        val folder = LauncherItem.Folder("Inbox", listOf(messages.component, other.component))
        val smart = LauncherItem.SmartFolder(LauncherCategory.RECENTLY_USED)
        var opened: LauncherItem? = null
        compose.setContent {
            CompositionLocalProvider(LocalLauncherUnreadCounts provides counts.value) {
                Column {
                    Box(Modifier.width(96.dp)) {
                        LauncherTile(folder, LauncherAppearance(), apps, decisions.value, { opened = folder })
                    }
                    Box(Modifier.width(96.dp)) {
                        LauncherTile(smart, LauncherAppearance(), apps, decisions.value, { opened = smart },
                            smartMembers = { listOf(messages, messages, other) })
                    }
                    val gestures = remember { LauncherIconGestures(false) { null } }
                    LauncherSharedDock(listOf(LauncherItem.App(messages.component), LauncherItem.App(other.component)),
                        LauncherAppearance(), LauncherDockOptions(), apps, decisions.value, compact = false, gestures = gestures,
                        open = { opened = it }, visible = { true }, smartMembers = { emptyList() }, active = true)
                }
            }
        }
        // Assert actual drawn numeric text and badge nodes, not only parent descriptions.
        compose.onAllNodesWithTag("launcher-carrier-unread-12", useUnmergedTree = true).assertCountEquals(3)
        compose.onAllNodesWithText("12", useUnmergedTree = true).assertCountEquals(3)
        compose.onNodeWithContentDescription("Inbox, 12 unread messages").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(folder, opened) }
        compose.onNodeWithContentDescription("${smart.name}, 12 unread messages").assertIsDisplayed()
        compose.onNodeWithTag("launcher-shared-dock").assertIsDisplayed()
        compose.onNodeWithContentDescription("What’s Up, 12 unread messages").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(LauncherItem.App(messages.component), opened) }
        compose.onNodeWithContentDescription("Other").assertIsDisplayed()
        compose.runOnIdle { decisions.value = mapOf(messages.component to Decision.UNAPPROVED, messages.packageName to Decision.UNAPPROVED) }
        compose.onNodeWithContentDescription("Inbox, 12 unread messages").assertDoesNotExist()
        compose.onNodeWithContentDescription("${smart.name}, 12 unread messages").assertDoesNotExist()
        compose.onNodeWithContentDescription("What’s Up, 12 unread messages").assertDoesNotExist()
        compose.runOnIdle { decisions.value = emptyMap(); counts.value = emptyMap() }
        compose.onNodeWithContentDescription("Inbox").assertIsDisplayed()
        compose.onNodeWithContentDescription("What’s Up").assertIsDisplayed()
    }
}

