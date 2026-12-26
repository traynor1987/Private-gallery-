package uk.co.traynor.privategallery.intelligence

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.sanctuary.SanctuaryLauncherPolicy.Decision
import uk.co.traynor.privategallery.launcher.*
import uk.co.traynor.privategallery.ui.BrowserViewportRule

class IntelligenceLauncherUiTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rule = RuleChain.outerRule(BrowserViewportRule(fontScale = 1.15f) {
        if (it.startsWith("inner")) 820 to 920 else 375 to 850
    }).around(compose)

    private val app = LauncherApp("example.maps/.Main", "example.maps", "Maps")
    private val layout = LauncherLayout(
        pages = listOf(listOf(LauncherItem.Workspace), emptyList()),
        dock = listOf(LauncherItem.App(app.component)),
    )
    private val destinations = mutableListOf<IntelligenceDestination>()
    private var privateOpens = 0

    private fun show(
        protected: () -> Boolean = { false },
        foldWidth: () -> Dp? = { null },
        restoration: StateRestorationTester? = null,
    ) {
        val content: @Composable () -> Unit = {
            Box(foldWidth()?.let { Modifier.width(it) } ?: Modifier) {
                NovaLauncherScreen(
                    NovaLauncherState(configured = true, cover = layout, inner = layout, separateDisplays = true),
                    listOf(app), emptyList(), mapOf(app.component to Decision.APPROVED), true, false,
                    LauncherUiActions(save = { true }, launchApp = {}, launchShortcut = {}, openWorkspace = {},
                        selectHome = {}, continueWithCurrentHome = {}, emergencyPhone = {}, reviewSanctuary = {},
                        setOutsideProtection = {}, chooseWallpaper = {}, addWidget = {}, removeWidget = {},
                        exportLayout = {}, importLayout = {}, renderWidget = { _, _ -> }),
                    launcherProtected = protected(),
                    intelligence = LauncherIntelligenceActions(
                        openPrivate = { privateOpens++ },
                        openDestination = { destinations += it; true },
                        openEvidence = { false },
                    ),
                )
            }
        }
        if (restoration == null) compose.setContent(content) else restoration.setContent(content)
    }

    private fun swipeIntoBriefing(layoutTag: String) {
        val pager = compose.onNodeWithTag("launcher-home-pages")
        compose.onNodeWithTag("launcher-guardian-home").assertIsDisplayed()
        compose.onNodeWithTag("intelligence-incoming-briefing").assertDoesNotExist()
        // Hold the gesture open. A test that waits for the fling to finish misses the blank page.
        pager.performTouchInput {
            down(Offset(width * .05f, center.y))
            moveTo(Offset(width * .25f, center.y))
            moveTo(Offset(width * .94f, center.y))
        }
        try {
            compose.onNodeWithTag("intelligence-incoming-briefing").assertIsDisplayed()
            compose.onNodeWithText("Nova Intelligence").assertIsDisplayed()
            compose.onNodeWithTag("intelligence-input").assertDoesNotExist()
            compose.onNodeWithTag("intelligence-connection").assertDoesNotExist()
            compose.onNodeWithText("Unlock private briefing").assertDoesNotExist()
            compose.runOnIdle {
                assertEquals(0, privateOpens)
                assertTrue(destinations.isEmpty())
            }
        } finally {
            pager.performTouchInput { up() }
        }
        compose.onNodeWithTag(layoutTag).assertIsDisplayed()
        compose.onNodeWithText("Daily briefing").assertIsDisplayed()
        compose.onNodeWithTag("intelligence-incoming-briefing").assertDoesNotExist()
    }

    @Test fun coverColdAndRepeatSwipesShowBriefingBeforeReleaseAndAfterStateRestoration() {
        val restoration = StateRestorationTester(compose)
        show(restoration = restoration)
        val pager = compose.onNodeWithTag("launcher-home-pages")
        pager.performTouchInput { swipeRight() }
        swipeIntoBriefing("intelligence-cover")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("intelligence-cover").assertIsDisplayed()
        compose.onNodeWithText("Daily briefing").assertIsDisplayed()
        pager.performTouchInput { swipeLeft() }
        swipeIntoBriefing("intelligence-cover")
    }

    @Test fun innerSwipesKeepBriefingVisibleAfterUnfoldAndRefold() {
        var width by mutableStateOf(375.dp)
        show(foldWidth = { width })
        val pager = compose.onNodeWithTag("launcher-home-pages")
        pager.performTouchInput { swipeRight() }
        swipeIntoBriefing("intelligence-cover")
        for ((size, tag) in listOf(780.dp to "intelligence-inner", 375.dp to "intelligence-cover")) {
            compose.runOnIdle { width = size }
            compose.onNodeWithTag(tag).assertIsDisplayed()
            compose.onNodeWithText("Daily briefing").assertIsDisplayed()
            pager.performTouchInput { swipeLeft() }
            swipeIntoBriefing(tag)
        }
    }

    private fun openWithSwipes() {
        val pager = compose.onNodeWithTag("launcher-home-pages")
        pager.performTouchInput { swipeRight() }
        compose.onNodeWithTag("launcher-guardian-home").assertIsDisplayed()
        pager.performTouchInput { swipeRight() }
        compose.onNodeWithTag("nova-home-intelligence").assertIsDisplayed()
    }

    @Test fun coverKeepsGuardianNextToHomeAndOpensFullHeightIntelligence() {
        show()
        openWithSwipes()
        compose.onNodeWithTag("intelligence-cover").assertIsDisplayed()
        assertIntelligenceHasNoHomeControls()
        compose.onNodeWithText("No email provider connected").assertExists()
        compose.onNodeWithText("Unlock private briefing").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, privateOpens) }
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("launcher-dock-slot-0").assertIsDisplayed()
        compose.onNodeWithTag("launcher-open-drawer").assertIsDisplayed()
        compose.onNodeWithContentDescription("App Library page").performClick()
        compose.onNodeWithTag("launcher-app-library").assertIsDisplayed()
    }

    @Test fun innerShowsBriefingAndChatAndUsesLocalNavigation() {
        show()
        compose.onNodeWithContentDescription("Nova Intelligence page").performClick()
        compose.onNodeWithTag("intelligence-inner").assertIsDisplayed()
        compose.onNodeWithText("Daily briefing").assertIsDisplayed()
        send("Open Nova Notes")
        compose.runOnIdle { assertEquals(listOf(IntelligenceDestination.NOTES), destinations) }
        send("Open Hidden Vault")
        compose.onNodeWithText("That app is outside the assistant's approved destinations.").assertExists()
        send("Show my held messages")
        compose.onNodeWithText("Open held messages?").assertIsDisplayed()
        compose.onNodeWithText("Open Guardian").performClick()
        compose.runOnIdle { assertEquals(IntelligenceDestination.HELD, destinations.last()) }
    }

    @Test fun coverComposerStaysAtTheBottomOfTheConversation() {
        show()
        openWithSwipes()
        compose.onNodeWithText("Ask Nova").performClick()
        val field = compose.onNodeWithTag("intelligence-input").assertIsDisplayed()
        val screen = compose.onNodeWithTag("nova-home-intelligence").fetchSemanticsNode().boundsInRoot
        val fieldBottom = field.fetchSemanticsNode().boundsInRoot.bottom
        assertTrue(fieldBottom > screen.top + screen.height * .9f)
        repeat(4) { send("Open Nova Notes") }
        assertEquals(fieldBottom, field.fetchSemanticsNode().boundsInRoot.bottom, 2f)
        compose.runOnIdle { assertEquals(List(4) { IntelligenceDestination.NOTES }, destinations) }
    }

    @Test fun coverSanctuaryPausesPrivateAndCloudQuestions() {
        show(protected = { true })
        compose.onNodeWithContentDescription("Nova Intelligence page").performClick()
        compose.onNodeWithText("Private briefing paused during Sanctuary").assertExists()
        compose.onAllNodesWithText("Check cloud chat").assertCountEquals(0)
        compose.onNodeWithText("Ask Nova").performClick()
        send("What is a haiku?")
        compose.onNodeWithText("Cloud questions are paused during Sanctuary.", substring = true).assertExists()
        compose.onAllNodesWithText("Send question").assertCountEquals(0)
    }

    @Test fun innerUnfoldAndRefoldKeepFullHeightIntelligenceSelected() {
        var width by mutableStateOf(375.dp)
        show(foldWidth = { width })
        compose.onNodeWithContentDescription("Nova Intelligence page").performClick()
        compose.onNodeWithTag("intelligence-cover").assertIsDisplayed()
        assertIntelligenceHasNoHomeControls()
        compose.onNodeWithText("Ask Nova").performClick()
        send("Open Hidden Vault")
        compose.onNodeWithText("Open Hidden Vault").assertIsDisplayed()

        compose.runOnIdle { width = 780.dp }
        compose.onNodeWithTag("intelligence-inner").assertIsDisplayed()
        assertIntelligenceHasNoHomeControls()
        compose.onNodeWithText("Open Hidden Vault").assertIsDisplayed()

        compose.runOnIdle { width = 375.dp }
        compose.onNodeWithTag("intelligence-cover").assertIsDisplayed()
        assertIntelligenceHasNoHomeControls()
        compose.onNodeWithText("Open Hidden Vault").assertIsDisplayed()
    }

    @Test fun coverEnteringSanctuaryClearsChatAndDismissesCloudConsent() {
        assertOfflineBrainFixture()
        var protected by mutableStateOf(false)
        show(protected = { protected })
        compose.onNodeWithContentDescription("Nova Intelligence page").performClick()
        compose.onNodeWithText("Ask Nova").performClick()
        send("Open Hidden Vault")
        compose.onNodeWithText("Open Hidden Vault").assertIsDisplayed()
        send("Synthetic private question")
        compose.onNodeWithText("Send one question to Nova Brain Server?").assertIsDisplayed()

        compose.runOnIdle { protected = true }
        compose.onNodeWithText("Send one question to Nova Brain Server?").assertDoesNotExist()
        compose.onNodeWithText("Private briefing paused during Sanctuary").assertExists()
        compose.onNodeWithText("Ask Nova").performClick()
        compose.onNodeWithText("Open Hidden Vault").assertDoesNotExist()
        compose.onNodeWithText("Synthetic private question", substring = true).assertDoesNotExist()
    }

    @Test fun coverCloudDisconnectedLeavesOfflineCommandsAvailable() {
        assertOfflineBrainFixture()
        show()
        compose.onNodeWithContentDescription("Nova Intelligence page").performClick()
        compose.onNodeWithContentDescription("Intelligence settings").performClick()
        compose.onNodeWithText("Check connection").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Nova Brain Server is disconnected. Configure it in Settings.")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Ask Nova").performClick()
        send("What is a haiku?")
        compose.onNodeWithText("Send one question to Nova Brain Server?").assertIsDisplayed()
        compose.onNodeWithText("Send question").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Nova Brain Server is disconnected.", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        send("Open Nova Notes")
        compose.runOnIdle { assertEquals(listOf(IntelligenceDestination.NOTES), destinations) }
    }

    @Test fun ownerPreviewComposerRequiresTheFixedQuestionAndExplicitConsent() {
        val store = OwnerPreviewStore(compose.activity)
        check(!store.isEnabled())
        try {
            store.enable("a".repeat(64))
            show()
            compose.onNodeWithContentDescription("Nova Intelligence page").performClick()
            compose.onNodeWithText("Ask Nova").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("Ask Nova Owner Preview").fetchSemanticsNodes().isNotEmpty()
            }
            send("Tell me something else")
            compose.onNodeWithText("Owner Preview accepts only", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Send one question to Nova Brain Server?").assertDoesNotExist()
            send(OwnerPreviewTest.ASK_NOVA.fixture)
            compose.onNodeWithText("Send synthetic question to Owner Preview?").assertIsDisplayed()
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithText("Send synthetic question to Owner Preview?").assertDoesNotExist()
            compose.onNodeWithText("Nova Brain · cloud").assertDoesNotExist()
        } finally {
            store.disable()
        }
    }

    private fun assertIntelligenceHasNoHomeControls() {
        compose.onNodeWithTag("launcher-home-footer").assertDoesNotExist()
        compose.onNodeWithTag("launcher-dock-slot-0").assertDoesNotExist()
        compose.onNodeWithTag("launcher-open-drawer").assertDoesNotExist()
    }

    private fun assertOfflineBrainFixture() {
        val context = compose.activity
        val brain = uk.co.traynor.privategallery.core.brain.AssistantProvider.NOVA_BRAIN
        val gateway = uk.co.traynor.privategallery.core.brain.AssistantProvider.OPENAI_GATEWAY
        check(uk.co.traynor.privategallery.core.brain.AssistantProviderSelection(context).current() == brain)
        check(uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore(context, brain).read() == null)
        check(uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore(context, gateway).read() == null)
        check(!OwnerPreviewStore(context).isEnabled())
    }

    private fun send(message: String) {
        compose.onNodeWithTag("intelligence-input").performTextInput(message)
        compose.onNodeWithContentDescription("Send message").performClick()
    }

    @Test fun coverAskNovaLocalRetryAndClear() {
        assertOfflineBrainFixture()
        // No configured credential is allowed in this offline interaction.
        check(uk.co.traynor.privategallery.core.brain.NovaBrainConnectionStore(compose.activity).read() == null)
        show()
        compose.onNodeWithContentDescription("Nova Intelligence page").performClick()
        compose.onNodeWithText("Ask Nova").performClick()
        // Greeting is a conversational request for the selected Nova Brain provider,
        // not Help. It needs the same explicit consent as other cloud questions.
        send("Hello Nova")
        compose.onNodeWithText("Send one question to Nova Brain Server?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        send("Help")
        compose.onNodeWithText("Try “My day”", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Send question").assertDoesNotExist()
        send("What is a rainbow?")
        compose.onNodeWithText("Send question").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Retry with same request ID").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Retry with same request ID").performScrollTo().performClick()
        compose.onNodeWithText("Send one question to Nova Brain Server?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("New chat").performClick()
        compose.onNodeWithText("What can I help with?").assertIsDisplayed()
        compose.onNodeWithText("What is a rainbow?").assertDoesNotExist()
        compose.onNodeWithText("Retry with same request ID").assertDoesNotExist()
        compose.onNodeWithText("Insights").performClick()
        compose.onNodeWithText("On this device · no cloud request").assertIsDisplayed()
    }
}
