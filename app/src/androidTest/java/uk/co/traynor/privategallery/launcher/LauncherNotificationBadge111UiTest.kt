package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import uk.co.traynor.privategallery.core.guardian.*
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

    @Test fun dockMatchesEligibleProviderUnreadWithoutExposingProtectedOrPendingText() {
        val account = "MAIN_WHATSAPP"
        val all = "all_messages"
        val pending = GuardianInboxRow("fresh", 1L, GuardianInboxSection.PENDING, 0L,
            senderName = "Synthetic private sender", captureAccount = account, partialCapture = false,
            conversation = GuardianConversationKey("com.whatsapp", 1L, "person-key:fresh"))
        val ready = pending.copy(id = "ready", section = GuardianInboxSection.READY,
            assessment = GuardianAssessment.LOW_RISK, originalAssessment = GuardianAssessment.LOW_RISK)
        val short = pending.copy(id = "short", section = GuardianInboxSection.READY,
            assessment = GuardianAssessment.UNCERTAIN, originalAssessment = GuardianAssessment.UNCERTAIN,
            assessmentReason = GuardianAssessmentReason.INSUFFICIENT_CONTEXT)
        fun other(id: String) = pending.copy(id = id,
            conversation = GuardianConversationKey("com.whatsapp", 1L, "person-key:$id"))
        val excluded = listOf(other("paused"), other("concealed"), other("held").copy(whatsUpHeld = true),
            other("cooling").copy(section = GuardianInboxSection.COOLING, remainingMillis = 300L),
            other("protected").copy(section = GuardianInboxSection.PROTECTED),
            other("flagged").copy(patterns = setOf(NovaBrainPattern.THREAT)),
            other("label").copy(ownerLabel = GuardianAssessment.UPSETTING),
            other("unknown").copy(captureAccount = null), other("partial").copy(partialCapture = true),
            other("original").copy(originalAssessment = GuardianAssessment.UPSETTING))
        val eligible = mutableStateOf(listOf(pending, pending, ready, short))
        assertEquals(false, pending.mayShowWhatsUpBody())
        assertEquals(false, short.mayShowWhatsUpBody())
        compose.setContent {
            val reader = whatsUpUnreadByAccount(whatsUpConversationEntries(eligible.value, false))
            val count = capturedLauncherUnreadCount(eligible.value + excluded,
                mapOf("old-key" to setOf("concealed"))) { it.id == "paused" }
            Column {
                WhatsUpProviderBar(listOf(all, account), all, reader) {}
                CompositionLocalProvider(LocalLauncherUnreadCounts provides
                    (if (count > 0) mapOf(messages.component to count) else emptyMap())) {
                    val gestures = remember { LauncherIconGestures(false) { null } }
                    LauncherSharedDock(listOf(LauncherItem.App(messages.component)),
                        LauncherAppearance(), LauncherDockOptions(), apps, emptyMap(), compact = false,
                        gestures = gestures, open = {}, visible = { true },
                        smartMembers = { emptyList() }, active = true)
                }
            }
        }
        fun verify(n: Int) {
            for (provider in listOf(all, account)) {
                val tag = "whats-up-provider-unread-$provider"
                if (n == 0) compose.onNodeWithTag(tag, true).assertDoesNotExist()
                else compose.onNode(hasText(n.toString()) and hasAnyAncestor(hasTestTag(tag)), true)
                    .assertIsDisplayed()
            }
            compose.onAllNodes(SemanticsMatcher("dock unread") {
                it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)
                    ?.startsWith("launcher-carrier-unread-") == true
            }, true).assertCountEquals(if (n == 0) 0 else 1)
            if (n > 0) compose.onNodeWithTag("launcher-carrier-unread-$n", true).assertIsDisplayed()
            compose.onNodeWithText("Synthetic private sender", substring = true, useUnmergedTree = true)
                .assertDoesNotExist()
            compose.onNodeWithContentDescription("Synthetic private sender", substring = true,
                useUnmergedTree = true).assertDoesNotExist()
        }
        verify(3)
        compose.runOnIdle { eligible.value = eligible.value.map { it.copy(whatsUpRead = it.id == "ready") } }
        verify(2)
        compose.runOnIdle { eligible.value = eligible.value.map { it.copy(whatsUpRead = true) } }
        verify(0)
    }
}
