package uk.co.traynor.privategallery.launcher

import android.app.KeyguardManager
import android.app.Notification
import android.app.Person
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderSelection
import uk.co.traynor.privategallery.core.guardian.*
import uk.co.traynor.privategallery.core.security.ScreenPrivacyPreference
import uk.co.traynor.privategallery.novaos2.LauncherEnvironment
import uk.co.traynor.privategallery.novaos2.NovaSystemConfig
import uk.co.traynor.privategallery.ui.BrowserViewportRule
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

class WhatsUpLauncherTest {
    private val compose = createEmptyComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(BrowserViewportRule { method ->
        if (method == "compactRowsUseExactPreviewStatesAndKeepProtectedTextPrivate" ||
            method == "launcherOpensSecureLocalConversationsAndWithholdsHeldText" ||
            method == "openingAConversationClearsOnlyItsLocalBadge" ||
            method == "overviewAndExactLinkKeepTrustAndContentWithinTheirAccounts" ||
            method == "bulkVisibilityAndOpeningPreference" ||
            method == "brandedAuthenticationSearchAndAccountFilters" ||
            method == "notificationSwipeOpensAuthenticatedCentre" ||
            method == "guardianDashboardAndInbox" ||
            method == "capturesGuardianAnalysisConsent" ||
            method == "guardianLocalInsightsReviewASelectedExcerptAndItsFollowUp" ||
            method == "nativeBrandingPostsOnlySenderAndOpensAuthenticatedHeldThread" ||
            method == "notificationEntriesRequireCredentialAfterCancelAndOpenTheirOwnConversation" ||
            method == "settingsSaveEachNotificationRoutingChoice" ||
            method == "serviceCaptureSettingsRequireConfirmationAndKeepTheChoicesIndependent" ||
            method == "novaModeRequiresExplicitConsentAndRetainsReader" ||
            method == "webLinkConsentNeverOpensHiddenOrCoolingMessage" ||
            method == "novaTextGesturesSelectOnlyReadableMessages" ||
            method == "novaDateRangeDraftUsesUkDatesAndCanBeCancelled" ||
            method == "coverSearchFilterReturnAndLockRetireNavigation" ||
            method == "localSelectionReviewKeepsExactSourceDateAndRetiresOnLock" ||
            method == "activityCloudWizardIsReachableAndRefusesUnconfiguredProvider") 398 to 880 else null
    }).around(compose)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val keyguard = checkNotNull(context.getSystemService(KeyguardManager::class.java))
    private val launcher = NovaLauncherStore(context)
    private val store = GuardianCaptureStore(context)
    private val screenshotPreference = ScreenPrivacyPreference(context)
    private var inbox: GuardianInboxActivity? = null
    private val pin = "436891"

    @Test fun launcherOpensSecureLocalConversationsAndWithholdsHeldText() = fixture {
        val now = System.currentTimeMillis()
        val readableBody = "Could we sort this out after work? Synthetic unassessed fixture."
        val heldBody = "After everything I have done for you. Synthetic held fixture."
        val ordinary = seed("shortcut:synthetic-read", "Readable fixture", now - 1, readableBody, now)
        val held = seed("shortcut:synthetic-held", "Held fixture", now, heldBody, now)
        assertEquals(GuardianInboxSection.COOLING, held.section)
        val entry = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .setClass(context, NovaLauncherActivity::class.java)
        ActivityScenario.launch<NovaLauncherActivity>(entry).use { home ->
            home.onActivity { assertTrue(isSecure(it)) }
            // Use the real 108 home pager gesture, not a tap on its footer
            // (the footer's child page dots consume touch; its drawer action is accessibility-only).
            val pager = compose.onNodeWithTag("launcher-home-pages")
            val library = compose.onNodeWithTag("launcher-app-library")
            val savedLayout = launcher.read()
            val maxSwipes = maxOf(savedLayout.cover.pages.size, savedLayout.inner.pages.size, 1) + 2
            repeat(maxSwipes) {
                if (!library.isDisplayed()) pager.performTouchInput { swipeLeft() }
            }
            library.assertIsDisplayed()
            compose.onNodeWithTag("launcher-library-search").performClick().performTextInput("What")
            val component = LauncherBuiltIn.WHATS_UP.app(context.packageName).component
            val result = compose.onNode(hasTestTag("launcher-app-$component") and
                hasAnyAncestor(hasTestTag("launcher-app-library")))
            result.assertIsDisplayed().performClick()
            waitForLockScreen()
            compose.onNodeWithText("Readable fixture").assertDoesNotExist()
            compose.onNodeWithText(readableBody).assertDoesNotExist()
            assertSecureInbox()
            unlock()
            selectConversation("Readable fixture")
            compose.onNodeWithText(readableBody).assertDoesNotExist()
            compose.onNodeWithTag("whats-up-expand-${ordinary.id}", useUnmergedTree = true).performClick()
            compose.onNodeWithTag("whats-up-view-${ordinary.id}").performClick()
            waitFor(readableBody)
            compose.onNodeWithText(readableBody).assertIsDisplayed()
            compose.onNodeWithTag("whats-up-revealed-bubble").assertIsDisplayed()
            compose.onNodeWithText("Copy Message").assertDoesNotExist()
            compose.onNodeWithText("Save Screenshot").assertDoesNotExist()
            compose.onNodeWithText("Conceal").performClick()
            compose.onNodeWithText(readableBody).assertDoesNotExist()
            assertSecureInbox()
            backToConversations()
            selectConversation("Held fixture")
            compose.onNodeWithTag("whats-up-expand-${held.id}", useUnmergedTree = true).performClick()
            compose.onNodeWithTag("whats-up-view-${held.id}").assertDoesNotExist()
            compose.onNodeWithText(heldBody).assertDoesNotExist()
            compose.onNodeWithTag("whats-up-conversation-meter").assertIsDisplayed()
            compose.onNodeWithTag("whats-up-nova-composer").assertIsDisplayed()
            compose.onNodeWithTag("whats-up-nova-tag-${held.id}", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithText("Guardian · Protected", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithText(heldBody).assertDoesNotExist()
            compose.onNodeWithTag("whats-up-nova-tag-${held.id}", useUnmergedTree = true).performClick()
            compose.onNodeWithText(heldBody).assertDoesNotExist()
            assertLosesReaderWhenSystemShadeTakesFocus()
        }
    }

    // No website request is made: this checks the consent surface and focus boundaries only.
    @Test fun webLinkConsentNeverOpensHiddenOrCoolingMessage() = fixture {
        val now = System.currentTimeMillis()
        val readable = seed("shortcut:link-readable", "Link review fixture", now - 1,
            "Could we discuss this after work? https://example.com/a", now)
        val held = seed("shortcut:link-held", "Link held fixture", now,
            "After everything I have done for you. https://example.com/b", now)
        assertEquals(GuardianInboxSection.COOLING, held.section)
        ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
            waitForLockScreen()
            compose.onNodeWithTag("whats-up-link-${readable.id}").assertDoesNotExist()
            unlock()
            selectConversation("Link held fixture")
            compose.onNodeWithTag("whats-up-expand-${held.id}", useUnmergedTree = true).performClick()
            compose.onNodeWithTag("whats-up-link-${held.id}").assertDoesNotExist()
            backToConversations()
            selectConversation("Link review fixture")
            compose.onNodeWithTag("whats-up-link-${readable.id}").assertDoesNotExist()
            compose.onNodeWithTag("whats-up-expand-${readable.id}", useUnmergedTree = true).performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag("whats-up-view-${readable.id}", useUnmergedTree = true).fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithTag("whats-up-view-${readable.id}", useUnmergedTree = true).performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag("whats-up-link-${readable.id}").fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithTag("whats-up-link-${readable.id}").performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag("whats-up-link-confirm").fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithTag("whats-up-link-reader").assertIsDisplayed()
            compose.onNodeWithText("Back to conversation").performClick()
            compose.onNodeWithTag("whats-up-link-reader").assertDoesNotExist()
            compose.onNodeWithText("Conceal").performClick()
            compose.onNodeWithTag("whats-up-link-${readable.id}").assertDoesNotExist()
            assertSecureInbox()
            assertLosesReaderWhenSystemShadeTakesFocus()
        }
    }

    /** Fictional source only, on the existing credential/FLAG_SECURE path. No cloud call
     * is made, and the meter must not manufacture a score for an unverified history. */
    @Test fun premiumWhatsUpCoverAndInner115() = fixture {
        val now = System.currentTimeMillis()
        val name = "Sam Reed (test)"
        val body = "See you tomorrow."
        val protected = "After everything I have done for you. Synthetic protected fixture."
        val witness = GuardianWhatsUpIdentity(group = false, directAliases = setOf("person-key:fictional-115-sam"))
        val held = seed("shortcut:fictional-115-sam", name, now - 2_000, protected, now, witness = witness)
        val safe = seed("shortcut:fictional-115-sam", name, now - 1_000, body, now, witness = witness)
        assertEquals(GuardianInboxSection.COOLING, held.section)
        val trustKey = GuardianTrustedContactKey(GuardianConversationKey(GUARDIAN_WHATSAPP, 0, "person-key:fictional-115-sam"), "MAIN_WHATSAPP")
        val previousSize = displayOverride("size")
        val previousDensity = displayOverride("density")
        val capture = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") != null
        try {
            for ((width, file) in listOf(398 to "cover-whatsup-conversation", 790 to "inner-whatsup-conversation")) {
                setLayout(LauncherTheme.DARK, width)
                ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context, safe.id)).use {
                    waitForLockScreen()
                    compose.onNodeWithText(name).assertDoesNotExist()
                    assertSecureInbox()
                    unlock("whats-up-thread")
                    compose.onNodeWithTag("whats-up-thread-header").assertIsDisplayed()
                    if (width == 398) {
                        compose.onNodeWithText("Trust contact").performClick()
                        waitFor("Trusted contact")
                    }
                    compose.onNodeWithTag("whats-up-thread-trust").assertIsDisplayed()
                    assertEquals(setOf(trustKey), store.whatsUpTrustedContacts())
                    waitFor(body)
                    compose.onNodeWithText(body, useUnmergedTree = true).assertIsDisplayed()
                    compose.onNodeWithText(protected).assertDoesNotExist()
                    compose.onNodeWithTag("whats-up-conversation-spectrum").assertIsDisplayed()
                    compose.onNodeWithTag("whats-up-conversation-score").assertTextEquals("Score pending")
                    compose.onNodeWithTag("whats-up-conversation-details").performClick()
                    compose.onNodeWithText("Cumulative concern is separate from the recent score.").assertIsDisplayed()
                    compose.onNodeWithTag("whats-up-conversation-details").performClick()
                    if (capture) {
                        assertTrue(screenshotPreference.setAllowed(true))
                        try { preview(file, build115 = true) }
                        finally {
                            assertTrue(screenshotPreference.setAllowed(false))
                            compose.waitUntil(5_000) { currentSecureInbox() }
                        }
                    }
                    compose.onNodeWithTag("guardian-conversation-history")
                        .performScrollToNode(hasTestTag("whats-up-hidden-${held.id}"))
                    compose.onNodeWithTag("whats-up-nova-tag-${held.id}", useUnmergedTree = true).performClick()
                    compose.onNodeWithText(protected).assertDoesNotExist()
                    assertSecureInbox()
                }
            }
        } finally {
            store.setWhatsUpContactTrusted(setOf(trustKey), false)
            shell("wm size $previousSize")
            shell("wm density $previousDensity")
        }
    }

    @Test fun openingAConversationClearsOnlyItsLocalBadge() = fixture {
        val now = System.currentTimeMillis()
        val heldBody = "After everything I have done for you. Synthetic held fixture."
        val held = seed("shortcut:synthetic-held", "Held fixture", now, heldBody, now)
        val other = seed("shortcut:synthetic-other", "Other fixture", now - 1, "Hi there.", now)
        assertEquals(GuardianInboxSection.COOLING, held.section)

        ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
            waitForLockScreen()
            unlock()
            waitFor("Held fixture")
            compose.onAllNodesWithTag("whats-up-unread-count", useUnmergedTree = true).assertCountEquals(2)
            compose.onAllNodesWithTag("whats-up-total-count", useUnmergedTree = true).assertCountEquals(2)
            selectConversation("Held fixture")
            compose.onNodeWithText(heldBody).assertDoesNotExist()
            backToConversations()
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag("whats-up-unread-count", useUnmergedTree = true).fetchSemanticsNodes().size == 1
            }
            compose.onAllNodesWithTag("whats-up-total-count", useUnmergedTree = true).assertCountEquals(2)
            assertSecureInbox()

            val reopenedStore = GuardianCaptureStore(context)
            val rows = reopenedStore.whatsUpRows(7, guardianInboxClock(context)).associateBy { it.id }
            assertEquals(setOf(held.id, other.id), rows.keys)
            assertFalse(rows.getValue(other.id).whatsUpRead)
            assertEquals(GuardianInboxSection.COOLING, rows.getValue(held.id).section)
            assertFalse(rows.getValue(held.id).reviewed)
            assertTrue(rows.getValue(held.id).whatsUpRead)
        }
        ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
            waitForLockScreen()
            compose.onNodeWithText("Held fixture").assertDoesNotExist()
            unlock()
            waitFor("Held fixture")
            compose.onAllNodesWithTag("whats-up-unread-count", useUnmergedTree = true).assertCountEquals(1)
            compose.onAllNodesWithTag("whats-up-total-count", useUnmergedTree = true).assertCountEquals(2)
            compose.onNodeWithText("Overview").performClick()
            compose.onNodeWithTag("whats-up-overview-new").assertTextEquals("1")
            compose.onNodeWithTag("whats-up-overview-total").assertTextEquals("2")
            compose.onNodeWithTag("whats-up-overview-protected").assertIsDisplayed()
            compose.onNodeWithText(heldBody, substring = true).assertDoesNotExist()
            assertSecureInbox()
        }
    }

    @Test fun compactRowsUseExactPreviewStatesAndKeepProtectedTextPrivate() = fixture {
        val now = System.currentTimeMillis()
        val normal = "Good morning."
        val trustedBody = "Good evening!"
        val hidden = "After everything I have done for you. Synthetic held fixture."
        val concealedBody = "Thank you!"
        val witness = GuardianWhatsUpIdentity(false, setOf("person-key:compact-trusted"))
        val trustedRow = seed("shortcut:compact-trusted", "Trusted fixture", now - 1, trustedBody, now, witness = witness)
        val ordinary = seed("shortcut:compact-ordinary", "Ordinary fixture", now - 2, normal, now)
        val held = seed("shortcut:compact-held", "Protected fixture", now - 3, hidden, now)
        val concealed = seed("shortcut:compact-concealed", "Concealed fixture", now - 4, concealedBody, now)
        val uncertain = seed("shortcut:compact-uncertain", "Uncertain fixture", now - 5,
            "I found the blue notebook.", now)
        val entries = whatsUpConversationEntries(store.whatsUpRows(7, guardianInboxClock(context)), true)
        val trust = entries.single { trustedRow.id in it.sourceIds }.trustKeys
        val concealEntry = entries.single { concealed.id in it.sourceIds }
        assertTrue(trust.isNotEmpty())
        assertTrue(ordinary.mayShowWhatsUpBody())
        assertTrue(trustedRow.mayShowWhatsUpBody())
        assertEquals(GuardianInboxSection.COOLING, held.section)
        assertEquals(GuardianAssessment.UNCERTAIN, uncertain.assessment)
        assertFalse(uncertain.mayShowWhatsUpBody())
        try {
            store.setWhatsUpContactTrusted(trust, true)
            store.setWhatsUpConversationConcealed(concealEntry.stableId, concealEntry.sourceIds, true)
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
                waitForLockScreen()
                listOf(normal, trustedBody, hidden, concealedBody).forEach {
                    compose.onNodeWithText(it).assertDoesNotExist()
                }
                unlock()
                waitFor(normal)
                waitFor(trustedBody)
                compose.onAllNodesWithTag("whats-up-conversation-row", useUnmergedTree = true).assertCountEquals(5)
                compose.onNodeWithTag("whats-up-trusted-shield", useUnmergedTree = true).assertIsDisplayed()
                compose.onNodeWithContentDescription("Trusted contact", useUnmergedTree = true).assertIsDisplayed()
                compose.onAllNodesWithTag("whats-up-unread-count", useUnmergedTree = true).assertCountEquals(5)
                compose.onNodeWithText("Cooling down · protected").assertIsDisplayed()
                compose.onNodeWithText("Preview concealed").assertIsDisplayed()
                compose.onNodeWithText("Analysis not available").assertIsDisplayed()
                listOf(hidden, concealedBody, "I found the blue notebook.", "Hidden message").forEach {
                    compose.onNodeWithText(it).assertDoesNotExist()
                }
                assertSecureInbox()
            }
        } finally {
            store.setWhatsUpContactTrusted(trust, false)
            store.setWhatsUpConversationConcealed(concealEntry.stableId, concealEntry.sourceIds, false)
        }
    }

    @Test fun overviewAndExactLinkKeepTrustAndContentWithinTheirAccounts() = fixture {
        val now = System.currentTimeMillis()
        val identity = GuardianWhatsUpIdentity(group = false, directAliases = setOf("person-key:shared"))
        val heldBody = "After everything I have done for you. Synthetic held fixture."
        val normalBody = "See you tomorrow."
        val name = "Shared fixture"
        val held = seed("shortcut:shared", name, now - 2, heldBody, now, witness = identity)
        seed("shortcut:shared", name, now - 1, normalBody, now, witness = identity)
        val dual = seed("shortcut:shared", name, now, "Good evening!", now,
            account = "DUAL_MESSENGER", profile = 10, witness = identity)
        assertEquals(GuardianInboxSection.COOLING, held.section)
        val trustedKey = GuardianTrustedContactKey(GuardianConversationKey(GUARDIAN_WHATSAPP, 0, "person-key:shared"),
            "MAIN_WHATSAPP")
        try {
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context, dual.id)).use {
                waitForLockScreen()
                compose.onNodeWithText(name).assertDoesNotExist()
                assertSecureInbox()
                unlock(destination = "whats-up-thread")
                waitFor("Good evening!")
                compose.onNodeWithText(normalBody).assertDoesNotExist()

                backToConversations()
                compose.onNodeWithTag("whats-up-provider-MAIN_WHATSAPP").performClick().assertIsSelected()
                selectConversation(name)
                waitFor(normalBody)
                compose.onNodeWithText("Trust contact").performClick()
                waitFor("Trusted contact")
                assertEquals(setOf(trustedKey), GuardianCaptureStore(context).whatsUpTrustedContacts())

                compose.onNodeWithTag("whats-up-visibility").performClick()
                compose.onNodeWithText("Conceal all").performClick()
                compose.onNodeWithText(normalBody).assertDoesNotExist()
                backToConversations()
                compose.onNodeWithTag("whats-up-provider-DUAL_MESSENGER").performClick()
                selectConversation(name)
                waitFor("Good evening!")
                backToConversations()
                compose.onNodeWithTag("whats-up-provider-MAIN_WHATSAPP").performClick().assertIsSelected()
                selectConversation(name)
                compose.onNodeWithText(normalBody).assertDoesNotExist()
                compose.onNodeWithTag("whats-up-visibility").performClick()
                compose.onNodeWithText("Reveal all").performClick()
                waitFor(normalBody)
                compose.onNodeWithText(heldBody).assertDoesNotExist()

                backToConversations()
                compose.onNodeWithText("Overview").performClick()
                compose.onNodeWithTag("whats-up-overview").assertIsDisplayed()
                compose.onNodeWithTag("whats-up-overview-new").assertTextEquals("0")
                compose.onNodeWithTag("whats-up-overview-total").assertTextEquals("2")
                compose.onNodeWithTag("whats-up-overview-protected").assertIsDisplayed()
                compose.onNodeWithText(heldBody, substring = true).assertDoesNotExist()
                compose.onNodeWithTag("whats-up-provider-DUAL_MESSENGER").performClick()
                compose.onNodeWithText("Open a verified one-to-one conversation to add a trusted contact.").assertIsDisplayed()
                compose.onNodeWithText("Conversations").performClick()
                selectConversation(name)
                compose.onNodeWithText("Trust contact").assertIsDisplayed()

                backToConversations()
                compose.onNodeWithText("Overview").performClick()
                compose.onNodeWithText("Manage").performClick()
                compose.onNodeWithTag("whats-up-settings").assertIsDisplayed()
                compose.onNodeWithText("No trusted contacts for this account").assertIsDisplayed()
                val trustedFilter = compose.onNodeWithTag("whats-up-trusted-account")
                trustedFilter.performClick()
                compose.onNodeWithTag("whats-up-trusted-account-option-MAIN_WHATSAPP").performClick()
                trustedFilter.assertTextContains("Main WhatsApp")
                val search = compose.onNodeWithTag("whats-up-trusted-search")
                search.performTextInput("not a contact")
                compose.onNodeWithText("No matching trusted contacts").assertIsDisplayed()
                compose.onNodeWithContentDescription("Trusted contact actions").assertDoesNotExist()
                search.performTextClearance()
                search.performTextInput(name)
                compose.onNodeWithContentDescription("Trusted contact actions").performClick()
                compose.onNodeWithText("Remove trust").performClick()
                search.performTextClearance()
                waitFor("No trusted contacts for this account")
                assertTrue(GuardianCaptureStore(context).whatsUpTrustedContacts().isEmpty())
            }
        } finally {
            store.setWhatsUpContactTrusted(setOf(trustedKey), false)
        }
    }

    @Test fun conversationConcealmentSurvivesReopeningAndStaysWithinItsAccount() = fixture {
        val now = System.currentTimeMillis()
        val witness = GuardianWhatsUpIdentity(group = false, directAliases = setOf("person-key:persistence"))
        val main = seed("shortcut:persistence", "Fictional contact", now - 2, "Good evening!", now, witness = witness)
        val dual = seed("shortcut:persistence", "Fictional contact", now - 1, "Good evening!", now,
            "DUAL_MESSENGER", 10L, witness)
        val entries = whatsUpConversationEntries(store.whatsUpRows(7, guardianInboxClock(context)), true)
        val primary = entries.single { main.id in it.sourceIds }
        val friends = entries.single { dual.id in it.sourceIds }
        try {
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context, main.id)).use {
                waitForLockScreen()
                unlock("whats-up-thread")
                waitFor("Good evening!")
                compose.onNodeWithTag("whats-up-visibility").performClick()
                compose.onNodeWithText("Conceal all").performClick()
                compose.waitUntil(5_000) {
                    primary.isConcealed(GuardianCaptureStore(context).whatsUpConcealedConversations())
                }
                assertFalse(friends.isConcealed(store.whatsUpConcealedConversations()))
            }
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context, main.id)).use {
                waitForLockScreen()
                unlock("whats-up-thread")
                compose.onNodeWithTag("whats-up-hidden-${main.id}").assertIsDisplayed()
                compose.onNodeWithTag("whats-up-visibility").performClick()
                compose.onNodeWithText("Reveal all").performClick()
                waitFor("Good evening!")
            }
        } finally {
            store.setWhatsUpConversationConcealed(primary.stableId, primary.sourceIds, false)
        }
    }

    @Test fun bulkVisibilityAndOpeningPreference() = fixture {
        val now = System.currentTimeMillis()
        val witness = GuardianWhatsUpIdentity(group = false, directAliases = setOf("person-key:fictional-sam"))
        val key = GuardianTrustedContactKey(GuardianConversationKey(GUARDIAN_WHATSAPP, 0, "person-key:fictional-sam"),
            "MAIN_WHATSAPP")
        val prefs = context.getSharedPreferences(WHATS_UP_DISPLAY, android.content.Context.MODE_PRIVATE)
        check(prefs.all.isEmpty())
        val oldBody = "I found the blue notebook."
        val newBody = "The parcel is on the porch."
        val heldBody = "After everything I have done for you."
        val otherBody = "The library closes at six."
        val old = seed("shortcut:sam", "Sam Reed", now - 4, oldBody, now, witness = witness)
        assertEquals(GuardianAssessment.UNCERTAIN, old.assessment)
        check(store.reviewInboxMessage(old.id, GuardianInboxAction.ARCHIVE, 7, guardianInboxClock(context)))
        val held = seed("shortcut:sam", "Sam Reed", now - 3, heldBody, now, witness = witness)
        assertEquals(GuardianInboxSection.COOLING, held.section)
        val dual = seed("shortcut:sam", "Sam Reed", now - 2, otherBody, now, "DUAL_MESSENGER", 10, witness)
        val capture = InstrumentationRegistry.getArguments().getString("novaosBuild101Preview") == "true"
        try {
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
                waitForLockScreen()
                unlock()
                selectConversation("Sam Reed")
                compose.onNodeWithTag("whats-up-hidden-${old.id}").assertIsDisplayed()
                compose.onNodeWithText(oldBody).assertDoesNotExist()
                if (capture) check(screenshotPreference.setAllowed(true))
                preview("cover-before-reveal")
                compose.onNodeWithTag("whats-up-visibility").performClick()
                compose.onNodeWithText("Reveal all").performClick()
                waitFor(oldBody)
                compose.onNodeWithText(oldBody).assertIsDisplayed()
                compose.onNodeWithText(heldBody).assertDoesNotExist()
                compose.onNodeWithText("cooldown active", substring = true).assertIsDisplayed()
                preview("cover-after-reveal-before-conceal")
                compose.onNodeWithTag("whats-up-visibility").performClick()
                compose.onNodeWithText("Conceal all").performClick()
                compose.onNodeWithText(oldBody).assertDoesNotExist()
                compose.onNodeWithTag("whats-up-hidden-${old.id}").assertIsDisplayed()
                preview("cover-after-conceal")
                compose.onNodeWithText("Trust contact").performClick()
                waitFor("Trusted contact")
                compose.onNodeWithText(oldBody).assertDoesNotExist()
                compose.onNodeWithTag("whats-up-visibility").performClick()
                compose.onNodeWithText("Reveal all").performClick()
                waitFor(oldBody)
                val fresh = seed("shortcut:sam", "Sam Reed", now, newBody, now, witness = witness)
                assertEquals(GuardianAssessment.UNCERTAIN, fresh.assessment)
                waitFor(newBody)
                waitFor(oldBody)
                compose.onNodeWithText("Trusted contact").assertIsDisplayed()
                compose.onNodeWithText(heldBody).assertDoesNotExist()
                compose.onNodeWithText(otherBody).assertDoesNotExist()
                preview("cover-trusted-history-and-new")
                backToConversations()
                compose.onNodeWithContentDescription("What’s Up settings").performClick()
                compose.onNodeWithTag("whats-up-settings").performScrollToNode(hasTestTag("whats-up-settings-appearance"))
                compose.onNodeWithTag("whats-up-settings-appearance").performClick()
                compose.onNodeWithText("Conversations").assertIsSelected()
                compose.onNodeWithText("Overview").performClick().assertIsSelected()
                preview("cover-opening-settings")
            }
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
                waitForLockScreen()
                unlock("whats-up-overview")
                compose.onNodeWithContentDescription("What’s Up settings").performClick()
                compose.onNodeWithTag("whats-up-settings").performScrollToNode(hasTestTag("whats-up-settings-appearance"))
                compose.onNodeWithTag("whats-up-settings-appearance").performClick()
                compose.onNodeWithText("Remember last opened tab").performClick().assertIsSelected()
                repeat(2) { compose.onNodeWithContentDescription("Back from What’s Up settings").performClick() }
                compose.onNodeWithText("Conversations").performClick()
            }
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
                waitForLockScreen()
                unlock()
                compose.onNodeWithText("Overview").performClick()
            }
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context, dual.id)).use {
                waitForLockScreen()
                unlock("whats-up-thread")
                compose.onNodeWithText("Trust contact").assertIsDisplayed()
                compose.onNodeWithTag("whats-up-hidden-${dual.id}").assertIsDisplayed()
                compose.onNodeWithText(otherBody).assertDoesNotExist()
                compose.onNodeWithText(oldBody).assertDoesNotExist()
                backToConversations()
                compose.onNodeWithTag("whats-up-overview").assertIsDisplayed()
            }
        } finally {
            check(prefs.edit().remove("opening").remove("last_overview").commit())
            store.setWhatsUpContactTrusted(setOf(key), false)
        }
    }

    @Test fun nativeBrandingPostsOnlySenderAndOpensAuthenticatedHeldThread() = fixture {
        val manager = checkNotNull(context.getSystemService(android.app.NotificationManager::class.java))
        val profile = checkNotNull(context.getSystemService(android.os.UserManager::class.java))
            .getSerialNumberForUser(android.os.Process.myUserHandle())
        val prefs = GuardianSafeNotifications.prefs(context)
        val listener = android.content.ComponentName(context, GuardianNotificationListener::class.java).flattenToString()
        val hadAccess = GuardianNotificationListener.hasAccess(context)
        val now = System.currentTimeMillis()
        val sender = "Sample courier"
        val safeBody = "Good morning."
        val heldBody = "After everything I have done for you. Synthetic held fixture."
        val witness = GuardianWhatsUpIdentity(false, setOf("person-key:test-courier"))
        val key = GuardianTrustedContactKey(GuardianConversationKey(GUARDIAN_WHATSAPP, profile, "person-key:test-courier"),
            "MAIN_WHATSAPP")
        val safe = seed("shortcut:courier", sender, now - 3, safeBody, now, profile = profile, witness = witness)
        val held = seed("shortcut:courier", sender, now - 2, heldBody, now, profile = profile, witness = witness)
        val dual = seed("shortcut:courier", sender, now - 1, "Good evening.", now,
            account = "DUAL_MESSENGER", profile = profile + 10, witness = witness)
        val sanctuary = uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.get(context)
        check(sanctuary.refresh() == null)
        check(prefs.all.isEmpty() && store.whatsUpTrustedContacts().isEmpty())
        fun alerts() = manager.activeNotifications.filter { it.tag?.startsWith("guardian-safe:") == true }
        fun posted(row: GuardianInboxRow) = alerts().singleOrNull { it.tag == "guardian-safe:${row.id}" }?.notification
        fun post(row: GuardianInboxRow, expectedText: String?, visibility: Int): Notification {
            assertTrue(GuardianSafeNotifications.post(context, row))
            compose.waitUntil(8_000) {
                posted(row)?.let { it.visibility == visibility &&
                    it.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() == expectedText } == true
            }
            val alert = checkNotNull(posted(row))
            assertEquals("What’s Up", alert.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
            assertEquals(uk.co.traynor.privategallery.R.drawable.ic_whats_up_notice, checkNotNull(alert.smallIcon).resId)
            assertTrue(alert.contentIntent.isImmutable)
            assertEquals(context.packageName, alert.contentIntent.creatorPackage)
            assertTrue(alert.actions.isNullOrEmpty())
            assertNull(alert.extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
            assertNull(alert.extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT))
            if (expectedText == sender || expectedText == null) assertNull(alert.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
            return alert
        }
        try {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
            if (!hadAccess) shell("cmd notification allow_listener $listener")
            compose.waitUntil(10_000) { GuardianNotificationListener.hasAccess(context) && GuardianNotificationListener.state.value.connected }
            check(prefs.edit().putBoolean("enabled", true).putBoolean("main", true).putBoolean("heads_up", false)
                .putBoolean("alert_validated_preview", true).putString("alert_sender", "NAME")
                .putString("alert_lock_screen", "FOLLOW").commit())
            // Smart filtering makes the trusted-contact path responsible for a routine preview.
            GuardianSafeNotifications.setPresentationMode(context, GuardianPresentationMode.SMART)
            GuardianSafeNotifications.setAlertRouting(context, GuardianAlertRouting.SMART)
            GuardianSafeNotifications.setWhatsAppBrand(context, GuardianWhatsAppBrand.WHATS_UP)
            assertFalse(GuardianSafeNotifications.whatsUpLockPreview(context))
            assertEquals(GuardianInboxSection.COOLING, held.section)
            assertEquals(GuardianAssessmentReason.ROUTINE, safe.assessmentReason)
            val untrusted = post(safe, sender, Notification.VISIBILITY_PRIVATE)
            assertEquals(sender, untrusted.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
            assertNull(untrusted.publicVersion.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
            store.setWhatsUpContactTrusted(setOf(key), true)
            val trusted = post(safe, "$sender · $safeBody", Notification.VISIBILITY_SECRET)
            assertNull(trusted.publicVersion)
            assertEquals(1, alerts().size)
            GuardianSafeNotifications.setWhatsUpLockPreview(context, true)
            post(safe, "$sender · $safeBody", Notification.VISIBILITY_PUBLIC)
            assertTrue(sanctuary.startFoldTest(uk.co.traynor.privategallery.core.sanctuary.SanctuaryMode.PANIC))
            compose.waitUntil(8_000) { alerts().isEmpty() }
            post(safe, null, Notification.VISIBILITY_PUBLIC)
            assertTrue(sanctuary.end(uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.END_PHRASE))
            compose.waitUntil(8_000) { sanctuary.refresh() == null }
            store.setWhatsUpContactTrusted(setOf(key), false)
            post(safe, sender, Notification.VISIBILITY_PUBLIC)
            post(safe.copy(senderName = null), null, Notification.VISIBILITY_PUBLIC)
            store.setWhatsUpContactTrusted(setOf(key), true)
            val heldNotice = post(held, sender, Notification.VISIBILITY_PUBLIC)
            val entry = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClass(context, NovaLauncherActivity::class.java)
            ActivityScenario.launch<NovaLauncherActivity>(entry).use { home ->
                home.onActivity { heldNotice.contentIntent.send() }
                waitForLockScreen()
                assertSecureInbox()
                compose.onNodeWithText(sender).assertDoesNotExist()
                unlock(destination = "whats-up-thread")
                compose.onNodeWithTag("whats-up-hidden-${held.id}").assertIsDisplayed()
                compose.onNodeWithText(heldBody).assertDoesNotExist()
                compose.onNodeWithText("Good evening.").assertDoesNotExist()
                assertFalse(store.whatsUpRows(7, guardianInboxClock(context)).single { it.id == dual.id }.whatsUpRead)
            }
        } finally {
            if (sanctuary.refresh() != null) sanctuary.end(uk.co.traynor.privategallery.core.sanctuary.SanctuaryStore.END_PHRASE)
            GuardianSafeNotifications.cancel(context)
            store.setWhatsUpContactTrusted(setOf(key), false)
            check(prefs.edit().clear().commit())
            if (!hadAccess) shell("cmd notification disallow_listener $listener")
        }
    }

    @Test fun settingsSaveEachNotificationRoutingChoice() = fixture {
        val prefs = GuardianSafeNotifications.prefs(context)
        val previous = prefs.getString("alert_routing", null)
        val previousRoutes = GuardianAlertService.entries.associateWith { prefs.getString(it.routingKey, null) }
        val brand = prefs.getString("whatsapp_brand", null)
        val hadLockPreview = prefs.contains("whats_up_lock_preview")
        val lockPreview = GuardianSafeNotifications.whatsUpLockPreview(context)
        try {
            val edit = prefs.edit().remove("alert_routing").remove("whatsapp_brand").remove("whats_up_lock_preview")
            GuardianAlertService.entries.forEach { edit.remove(it.routingKey) }
            check(edit.commit())
            val now = System.currentTimeMillis()
            val profile = checkNotNull(context.getSystemService(android.os.UserManager::class.java))
                .getSerialNumberForUser(android.os.Process.myUserHandle())
            val main = seed("shortcut:routing-fixture", "Routing fixture", now, "Fictional routing message.", now,
                profile = profile)
            val phone = main.copy(conversation = GuardianConversationKey("com.google.android.apps.messaging", profile, "phone"))
            val messenger = main.copy(conversation = GuardianConversationKey(GUARDIAN_MESSENGER, profile, "messenger"))
            val phoneSetting = "whats-up-routing-PHONE_MESSAGES"
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
                waitForLockScreen()
                compose.onNodeWithContentDescription("What’s Up settings").assertDoesNotExist()
                unlock()
                compose.onNodeWithContentDescription("What’s Up settings").performClick()
                compose.onNodeWithTag("whats-up-settings").performScrollToNode(hasTestTag("whats-up-settings-notifications"))
                compose.onNodeWithTag("whats-up-settings-notifications").performClick()
                val routingMenu = compose.onNodeWithTag("whats-up-default-routing")
                routingMenu.assertTextContains(GuardianAlertRouting.SMART.label)
                for (choice in listOf(GuardianAlertRouting.CLASSIC, GuardianAlertRouting.SMART, GuardianAlertRouting.WHATS_UP)) {
                    routingMenu.performClick()
                    compose.onNodeWithTag("whats-up-default-option-${choice.name}").performClick()
                    routingMenu.assertTextContains(choice.label)
                    assertEquals(choice, GuardianSafeNotifications.alertRouting(context))
                }
                val brandMenu = compose.onNodeWithTag("whatsapp-brand-current")
                compose.onNodeWithTag("whats-up-settings").performScrollToNode(hasTestTag("whatsapp-brand-current"))
                brandMenu.assertTextContains(GuardianWhatsAppBrand.GUARDIAN.label).performClick()
                compose.onNodeWithTag("whatsapp-brand-WHATS_UP").performClick()
                brandMenu.assertTextContains(GuardianWhatsAppBrand.WHATS_UP.label)
                assertEquals(GuardianWhatsAppBrand.WHATS_UP, GuardianSafeNotifications.whatsAppBrand(context))
                compose.onNodeWithTag("whats-up-settings").performScrollToNode(hasTestTag("whats-up-lock-preview"))
                compose.onNodeWithTag("whats-up-lock-preview").assertIsOff().performClick().assertIsOn()
                compose.onNodeWithTag("whats-up-settings").performScrollToNode(hasTestTag(phoneSetting))
                compose.onNodeWithTag(phoneSetting).performClick()
                compose.onNodeWithTag("whats-up-route-option-CLASSIC").performClick()
                assertEquals(GuardianAlertTarget.GUARDIAN_INBOX, GuardianSafeNotifications.alertTarget(context, phone))
                assertEquals(GuardianAlertTarget.WHATS_UP, GuardianSafeNotifications.alertTarget(context, messenger))
                assertEquals(GuardianAlertTarget.WHATS_UP_CONVERSATION, GuardianSafeNotifications.alertTarget(context, main))
                GuardianSafeNotifications.setServiceAlertRouting(context, GuardianAlertService.MAIN_WHATSAPP,
                    GuardianAlertRouting.CLASSIC)
                assertEquals(GuardianAlertTarget.GUARDIAN_INBOX, GuardianSafeNotifications.alertTarget(context, main))
                assertEquals(GuardianAlertTarget.WHATS_UP, GuardianSafeNotifications.alertTarget(context, messenger))
            }
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
                waitForLockScreen()
                unlock()
                compose.onNodeWithContentDescription("What’s Up settings").performClick()
                compose.onNodeWithTag("whats-up-settings").performScrollToNode(hasTestTag("whats-up-settings-notifications"))
                compose.onNodeWithTag("whats-up-settings-notifications").performClick()
                compose.onNodeWithTag("whats-up-default-routing").assertTextContains(GuardianAlertRouting.WHATS_UP.label)
                val brandMenu = compose.onNodeWithTag("whatsapp-brand-current")
                compose.onNodeWithTag("whats-up-settings").performScrollToNode(hasTestTag("whatsapp-brand-current"))
                brandMenu.assertTextContains(GuardianWhatsAppBrand.WHATS_UP.label)
                compose.onNodeWithTag("whats-up-settings").performScrollToNode(hasTestTag("whats-up-lock-preview"))
                compose.onNodeWithTag("whats-up-lock-preview").assertIsOn()
                compose.onNodeWithTag("whats-up-settings").performScrollToNode(hasTestTag("whatsapp-brand-current"))
                brandMenu.performClick()
                compose.onNodeWithTag("whatsapp-brand-GUARDIAN").performClick()
                brandMenu.assertTextContains(GuardianWhatsAppBrand.GUARDIAN.label)
                assertEquals(GuardianWhatsAppBrand.GUARDIAN, GuardianSafeNotifications.whatsAppBrand(context))
                assertEquals(GuardianAlertRouting.CLASSIC,
                    GuardianSafeNotifications.serviceAlertRouting(context, GuardianAlertService.PHONE_MESSAGES))
                compose.onNodeWithTag("whats-up-settings").performScrollToNode(hasTestTag(phoneSetting))
                compose.onNodeWithTag(phoneSetting).performClick()
                compose.onNodeWithTag("whats-up-route-option-DEFAULT").performClick()
                assertNull(GuardianSafeNotifications.serviceAlertRouting(context, GuardianAlertService.PHONE_MESSAGES))
                assertEquals(GuardianAlertTarget.WHATS_UP, GuardianSafeNotifications.alertTarget(context, phone))
            }
        } finally {
            val edit = prefs.edit().putString("whatsapp_brand", brand)
            if (hadLockPreview) edit.putBoolean("whats_up_lock_preview", lockPreview) else edit.remove("whats_up_lock_preview")
            if (previous == null) edit.remove("alert_routing") else edit.putString("alert_routing", previous)
            previousRoutes.forEach { (service, value) -> edit.putString(service.routingKey, value) }
            check(edit.commit())
        }
    }

    @Test fun notificationEntriesRequireCredentialAfterCancelAndOpenTheirOwnConversation() = fixture {
        val now = System.currentTimeMillis()
        val cold = seed("shortcut:notification-cold", "Cold notification", now - 2, "Fictional first thread.", now)
        val active = seed("shortcut:notification-active", "Active notification", now - 1, "Fictional second thread.", now)
        val background = seed("shortcut:notification-background", "Background notification", now, "Fictional third thread.", now)
        fun notification(row: GuardianInboxRow) = android.app.PendingIntent.getActivity(context, 0,
            GuardianInboxActivity.whatsUpIntent(context, row.id).setIdentifier("test-auth:${row.id}"),
            android.app.PendingIntent.FLAG_IMMUTABLE)
        val entry = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .setClass(context, NovaLauncherActivity::class.java)
        ActivityScenario.launch<NovaLauncherActivity>(entry).use { home ->
            home.onActivity { notification(cold).send() }
            waitForLockScreen()
            val coldReader = checkNotNull(inbox)
            compose.onNodeWithTag("whats-up-thread").assertDoesNotExist()
            compose.onNodeWithText("Cold notification").assertDoesNotExist()
            assertSecureInbox()
            compose.onNodeWithText("Use device PIN").performClick()
            compose.waitUntil(15_000) { credentialFocused() }
            // Give System UI the same input handoff as unlock(). Rapid global BACK
            // during the prompt's input-window transition can finish the reader itself.
            SystemClock.sleep(1_000)
            check(credentialFocused()) { "System PIN challenge lost focus before cancellation." }
            fun checkReaderRetained() {
                instrumentation.runOnMainSync {
                    check(!coldReader.isFinishing && !coldReader.isDestroyed) {
                        "The notification reader was dismissed instead of the system credential prompt."
                    }
                }
            }
            checkReaderRetained()
            shell("input -d 0 keyevent KEYCODE_BACK")
            try {
                compose.waitUntil(5_000) { !credentialFocused() }
            } catch (_: ComposeTimeoutException) {
                // First Back may only dismiss the credential keyboard. Retry only
                // after System UI had time to settle and still owns the input focus.
                checkReaderRetained()
                check(credentialFocused()) { "Unexpected system PIN focus transition." }
                shell("input -d 0 keyevent KEYCODE_BACK")
                compose.waitUntil(5_000) { !credentialFocused() }
            }
            waitForLockScreen()
            assertTrue("Cancellation must return to the original locked notification reader.", inbox === coldReader)
            compose.onNodeWithTag("whats-up-thread").assertDoesNotExist()
            compose.onNodeWithText("Cold notification").assertDoesNotExist()
            assertSecureInbox()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("Use device PIN") and isEnabled())
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).size == 1
            }
            unlock(destination = "whats-up-thread")
            compose.onNodeWithText("Cold notification").assertIsDisplayed()
            compose.onNodeWithText("Active notification").assertDoesNotExist()
            compose.onNodeWithText("Background notification").assertDoesNotExist()

            instrumentation.runOnMainSync { notification(active).send() }
            waitForLockScreen()
            compose.onNodeWithText("Cold notification").assertDoesNotExist()
            compose.onNodeWithText("Active notification").assertDoesNotExist()
            compose.onNodeWithTag("whats-up-thread").assertDoesNotExist()
            assertSecureInbox()
            unlock(destination = "whats-up-thread")
            compose.onNodeWithText("Active notification").assertIsDisplayed()
            compose.onNodeWithText("Cold notification").assertDoesNotExist()
            compose.onNodeWithText("Background notification").assertDoesNotExist()

            ActivityScenario.launch<NovaLauncherActivity>(entry).use { resumedHome ->
                resumedHome.onActivity { notification(background).send() }
                waitForLockScreen()
                compose.onNodeWithText("Active notification").assertDoesNotExist()
                compose.onNodeWithText("Background notification").assertDoesNotExist()
                compose.onNodeWithTag("whats-up-thread").assertDoesNotExist()
                assertSecureInbox()
                unlock(destination = "whats-up-thread")
                compose.onNodeWithText("Background notification").assertIsDisplayed()
                compose.onNodeWithText("Cold notification").assertDoesNotExist()
                compose.onNodeWithText("Active notification").assertDoesNotExist()
                instrumentation.runOnMainSync { inbox?.finish() }
            }
        }
    }

    @Test fun serviceCaptureSettingsRequireConfirmationAndKeepTheChoicesIndependent() = fixture {
        check(!GuardianCapture.isEnabled(context))
        val listener = ComponentName(context, GuardianNotificationListener::class.java).flattenToString()
        val noticePreferences = GuardianSafeNotifications.prefs(context)
        val duplicateKey = "messenger_duplicate"
        val previousDuplicate = if (noticePreferences.contains(duplicateKey)) noticePreferences.getBoolean(duplicateKey, false) else null
        try {
            shell("cmd notification allow_listener $listener")
            compose.waitUntil(10_000) { GuardianNotificationListener.hasAccess(context) }
            GuardianCapture.setEnabled(context, true)
            compose.waitUntil(5_000) { GuardianCapture.state.value.enabled }
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use { scenario ->
                scenario.onActivity { inbox = it }
                waitForLockScreen()
                unlock()
                compose.onNodeWithContentDescription("What’s Up settings").performClick()
                val settings = compose.onNodeWithTag("whats-up-settings")
                settings.performScrollToNode(hasTestTag("whats-up-settings-privacy"))
                compose.onNodeWithTag("whats-up-settings-privacy").performClick()
                settings.performScrollToNode(hasTestTag("whats-up-capture-messenger"))
                val messenger = compose.onNodeWithTag("whats-up-capture-messenger")
                val phone = compose.onNodeWithTag("whats-up-capture-phone_messages")
                messenger.assertIsOff().performClick()
                messenger.assertIsOff()
                settings.performScrollToNode(hasText("Enable capture"))
                if (InstrumentationRegistry.getArguments().getString("novaosBuild101Preview") == "true") {
                    check(screenshotPreference.setAllowed(true))
                    preview("cover-messenger-capture-consent")
                }
                compose.onNodeWithText("Enable capture").performClick()
                compose.waitUntil(5_000) {
                    GuardianNotificationSource.MESSENGER in GuardianCapture.state.value.optedInSources
                }
                settings.performScrollToNode(hasTestTag("whats-up-capture-messenger"))
                messenger.assertIsOn()
                phone.assertIsOff()
                compose.onNodeWithContentDescription("Back from What’s Up settings").performClick()
                settings.performScrollToNode(hasTestTag("whats-up-settings-friends"))
                compose.onNodeWithTag("whats-up-settings-friends").performClick()
                settings.performScrollToNode(hasTestTag("whats-up-capture-friends"))
                val friends = compose.onNodeWithTag("whats-up-capture-friends")
                friends.assertIsOff()
                if (GuardianNotificationListener.configuredFriendsSerial(context) == null) {
                    friends.assertIsNotEnabled()
                    compose.onNodeWithText("Enroll Friends WhatsApp in Sanctuary first.").assertIsDisplayed()
                } else {
                    friends.performClick()
                    friends.assertIsOff()
                    settings.performScrollToNode(hasText("Cancel"))
                    compose.onNodeWithText("Cancel").performClick()
                    friends.assertIsOff()
                }
                assertFalse(GuardianCapture.hasFriendsCaptureConsent(context))
            }
        } finally {
            GuardianCapture.setEnabled(context, false)
            // Disabling capture also persists a disabled duplicate-notice flag on its worker.
            // Await completion before restoring the exact prior preference presence.
            compose.waitUntil(5_000) { !GuardianCapture.isEnabled(context) && !GuardianCapture.state.value.busy }
            val restore = noticePreferences.edit()
            if (previousDuplicate == null) restore.remove(duplicateKey) else restore.putBoolean(duplicateKey, previousDuplicate)
            check(restore.commit())
            shell("cmd notification disallow_listener $listener")
        }
    }

    @Test fun novaTextGesturesSelectOnlyReadableMessages() = fixture {
        val now = System.currentTimeMillis()
        val first = seed("shortcut:gesture", "Selection fixture", now - 2, "Good morning.", now)
        val second = seed("shortcut:gesture", "Selection fixture", now - 1, "Good evening!", now)
        val cooldownBody = "After everything I have done for you."
        val cooldown = seed("shortcut:gesture", "Selection fixture", now, cooldownBody, now)
        assertEquals(GuardianInboxSection.COOLING, cooldown.section)
        val gesture = { id: String -> compose.onNodeWithTag("whats-up-message-select-gesture-$id", useUnmergedTree = true) }
        val history = compose.onNodeWithTag("guardian-conversation-history")
        fun bringMessageIntoView(id: String, hidden: Boolean = false) {
            history.performScrollToNode(hasTestTag(if (hidden) "whats-up-hidden-$id" else "whats-up-message-$id"))
        }
        fun selectByTouch(id: String, hold: Boolean) {
            bringMessageIntoView(id)
            compose.waitUntil(15_000) {
                compose.onAllNodesWithTag("whats-up-message-select-gesture-$id", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            gesture(id).performScrollTo().assertIsDisplayed().performTouchInput {
                if (hold) longClick() else click()
            }
        }
        fun assertSelectedInView(id: String) {
            bringMessageIntoView(id)
            compose.onNodeWithTag("whats-up-nova-select-$id", useUnmergedTree = true)
                .performScrollTo().assertIsSelected()
        }
        ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
            waitForLockScreen()
            unlock()
            selectConversation("Selection fixture")
            bringMessageIntoView(first.id)
            // The visible metadata row can precede its asynchronously decrypted readable text.
            // Wait for the actual gesture, not the placeholder; the assertion remains mandatory.
            compose.waitUntil(15_000) { gesture(first.id).isDisplayed() }
            gesture(first.id).assertIsDisplayed()
            compose.onNodeWithTag("whats-up-nova-select-${first.id}", useUnmergedTree = true).assertDoesNotExist()
            bringMessageIntoView(cooldown.id, hidden = true)
            gesture(cooldown.id).assertDoesNotExist()
            compose.onNodeWithText(cooldownBody).assertDoesNotExist()
            selectByTouch(first.id, hold = true)
            assertSelectedInView(first.id)
            compose.onNodeWithText("1 selected", substring = true).assertIsDisplayed()
            selectByTouch(second.id, hold = false)
            assertSelectedInView(second.id)
            compose.onNodeWithText("2 selected", substring = true).assertIsDisplayed()
            selectByTouch(second.id, hold = false)
            compose.onNodeWithText("1 selected", substring = true).assertIsDisplayed()
            selectByTouch(first.id, hold = true)
            listOf(first.id, second.id).forEach { id ->
                bringMessageIntoView(id)
                compose.onNodeWithTag("whats-up-nova-select-$id", useUnmergedTree = true).assertDoesNotExist()
            }
            bringMessageIntoView(cooldown.id, hidden = true)
            gesture(cooldown.id).assertDoesNotExist()
            compose.onNodeWithTag("whats-up-nova-approve").assertDoesNotExist()
            assertSecureInbox()
        }
    }

    @Test fun novaDateRangeDraftUsesUkDatesAndCanBeCancelled() = fixture {
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val body = "Good morning. Date fixture."
        seed("shortcut:date-fixture", "Date range fixture", now, body, now)
        ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
            waitForLockScreen()
            unlock()
            selectConversation("Date range fixture")
            compose.onNodeWithTag("whats-up-nova-review-messages").performClick()
            compose.onNodeWithTag("whats-up-nova-range-menu").performClick()
            compose.onNodeWithText("Custom date range").performClick()
            val open = compose.onNodeWithTag("whats-up-nova-date-range")
            open.performClick()
            compose.onNodeWithTag("whats-up-nova-date-apply").assertIsNotEnabled()
            compose.onNodeWithTag("whats-up-nova-date-yesterday").performScrollTo().performClick()
            compose.onNodeWithTag("whats-up-nova-date-apply").assertIsEnabled()
            compose.onNodeWithTag("whats-up-nova-date-cancel").performClick()
            open.assertTextContains("Choose dates")
            open.performClick()
            compose.onNodeWithTag("whats-up-nova-date-day-$today").performScrollTo().performClick()
            compose.onNodeWithTag("whats-up-nova-date-apply").assertIsNotEnabled()
            compose.onNodeWithTag("whats-up-nova-date-day-$today").performScrollTo().performClick()
            compose.onNodeWithTag("whats-up-nova-date-apply").assertIsEnabled().performClick()
            val label = NovaCapturedDateRangePolicy.label(today)
            open.assertTextContains("$label – $label")
            open.performClick()
            compose.onNodeWithTag("whats-up-nova-date-week").performScrollTo().performClick()
            compose.onNodeWithTag("whats-up-nova-date-cancel").performClick()
            open.assertTextContains("$label – $label")
            compose.onNodeWithTag("whats-up-nova-approve").assertDoesNotExist()
            assertSecureInbox()
        }
    }

    @Test fun novaModeRequiresExplicitConsentAndRetainsReader() = fixture {
        val now = System.currentTimeMillis()
        val body = "Good morning."
        val captured = seed("shortcut:nova-mode", "Nova mode fixture", now, body, now)
        ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
            waitForLockScreen()
            compose.onNodeWithTag("whats-up-nova-composer").assertDoesNotExist()
            unlock()
            selectConversation("Nova mode fixture")
            compose.onNodeWithTag("whats-up-nova-composer").assertIsDisplayed()
            compose.onNodeWithTag("whats-up-nova-tag-${captured.id}", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithTag("whats-up-nova-approve").assertDoesNotExist()
            compose.onNodeWithTag("whats-up-nova-select-${captured.id}", useUnmergedTree = true).assertDoesNotExist()
            val readableGesture = compose.onNodeWithTag("whats-up-message-select-gesture-${captured.id}", useUnmergedTree = true)
            compose.waitUntil(15_000) { readableGesture.isDisplayed() }
            readableGesture.assertIsDisplayed().performTouchInput { longClick() }
            compose.onNodeWithTag("whats-up-nova-select-${captured.id}", useUnmergedTree = true).assertIsSelected()
            compose.onNodeWithText("1 selected", substring = true).assertIsDisplayed()
            compose.onNodeWithTag("whats-up-nova-range-menu").performClick()
            compose.onNodeWithText("Custom date range").performClick()
            compose.onNodeWithTag("whats-up-nova-date-range").performClick()
            compose.onNodeWithTag("whats-up-nova-date-picker").assertIsDisplayed()
            compose.onNodeWithTag("whats-up-nova-date-cancel").performClick()
            compose.onNodeWithText("Cancel", substring = false).performClick()
            val question = "What is a kind boundary?"
            compose.onNodeWithTag("whats-up-nova-input").performTextInput(question)
            compose.onNodeWithTag("whats-up-nova-review").performClick()
            compose.waitUntil(15_000) {
                    compose.onAllNodesWithTag("whats-up-nova-preview-expand").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithTag("whats-up-nova-approve").assertIsNotEnabled()
                compose.onNodeWithTag("whats-up-nova-preview-expand").performClick()
                compose.onNodeWithTag("whats-up-nova-payload").assertTextContains(body, substring = true)
            compose.onNodeWithTag("whats-up-nova-reply").assertDoesNotExist()
            val providers = AssistantProviderSelection(context)
            val original = providers.current()
            val next = if (original == AssistantProvider.OPENAI_GATEWAY) AssistantProvider.NOVA_BRAIN
                else AssistantProvider.OPENAI_GATEWAY
            try {
                compose.onNodeWithTag("whats-up-nova-settings-during-review").performClick()
                compose.onNodeWithTag("assistant-provider-picker").performClick()
                compose.onNodeWithTag("assistant-provider-${next.name}").performClick()
                assertEquals(next, providers.current())
                compose.onNodeWithTag("whats-up-nova-approve").assertDoesNotExist()
                compose.onNodeWithTag("whats-up-nova-input").assertTextContains(question)
                compose.onNodeWithTag("whats-up-nova-review").performClick()
                compose.waitUntil(15_000) {
                    compose.onAllNodesWithTag("whats-up-nova-preview-expand").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithTag("whats-up-nova-approve").assertIsNotEnabled()
                compose.onNodeWithTag("whats-up-nova-preview-expand").performClick()
                compose.onNodeWithTag("whats-up-nova-payload").assertTextContains(body, substring = true)
                compose.onNodeWithText("Cancel", substring = false).performClick()
            } finally {
                assertTrue(providers.select(original))
            }
            compose.onNodeWithTag("whats-up-nova-composer").assertIsDisplayed()
            compose.onNodeWithTag("whats-up-nova-tag-${captured.id}", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithTag("guardian-conversation-history").assertIsDisplayed()
        }
    }

    @Test fun rendersFictionalThreadsOnCoverAndInnerDisplays() = fixture {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val yesterday = LocalDate.now(zone).minusDays(1).atTime(18, 3).atZone(zone).toInstant().toEpochMilli()
        val historyBodies = listOf("Hi!", "Good morning.", "How are you doing?", "Thank you!",
            "Hope you’re well.", "You’re welcome.", "See you soon.", "Good afternoon.",
            "Could you call me?", "Have a good day.", "Are you free to talk?", "Good night.")
        for (offset in 0..35) {
            seed("shortcut:jamie", "Jamie Lee", yesterday + offset * 30_000,
                historyBodies[offset % historyBodies.size], now)
        }
        seed("shortcut:jamie", "Jamie Lee", now - 6_000, "How are you?", now)
        seed("shortcut:jamie", "Jamie Lee", now - 4_000, "Thanks so much!", now)
        val latest = seed("shortcut:jamie", "Jamie Lee", now - 1_000, "See you tomorrow.", now)
        seed("shortcut:morgan", "Morgan Tate", now - 80_000, "Hey!", now)
        val viewable = seed("shortcut:morgan", "Morgan Tate", now - 70_000, "Can we talk about yesterday?", now)
        seed("shortcut:morgan", "Morgan Tate", now - 60_000, "See you later.", now)
        val remainsHidden = seed("shortcut:morgan", "Morgan Tate", now - 50_000, "After everything I have done for you.", now)
        seed("shortcut:cycling", "Sunday cycling", now - 160_000, "Thanks!", now,
            witness = GuardianWhatsUpIdentity(group = true, groupName = "Sunday cycling"))
        val alexPerson = "person-key:fictional-alex"
        seed("shortcut:alex", "Alex Reyes", now - 240_000, "Have a good day!", now,
            witness = GuardianWhatsUpIdentity(group = false, directAliases = setOf(alexPerson)))
        seed("shortcut:robin", "Robin Nolan", yesterday - 60_000, "Nice to hear from you!", now)
        seed("shortcut:jamie", "Jamie Lee", now - 2_000, "Good evening!", now,
            account = "DUAL_MESSENGER", profile = 10L)
        val isPreview = InstrumentationRegistry.getArguments().getString("novaosBuild101Preview") == "true"
        val previewTrust = setOf(GuardianTrustedContactKey(GuardianConversationKey(GUARDIAN_WHATSAPP, 0, alexPerson), "MAIN_WHATSAPP"))
        val previousSize = displayOverride("size")
        val previousDensity = displayOverride("density")
        try {
            val build = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
            setLayout(if (isPreview && build >= 104) LauncherTheme.DARK else LauncherTheme.LIGHT, 398)
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
                waitForLockScreen()
                assertSecureInbox()
                unlock()
                waitFor("Jamie Lee")
                compose.onAllNodesWithText("Jamie Lee").assertCountEquals(1)
                if (isPreview) assertTrue(screenshotPreference.setAllowed(true))
                preview("cover-conversations")
                if (isPreview) {
                    selectConversation("Alex Reyes")
                    compose.onNodeWithText("Trust contact").performClick()
                    waitFor("Trusted contact")
                    backToConversations()
                    compose.onNodeWithText("Overview").performClick()
                    compose.onNodeWithTag("whats-up-overview").assertIsDisplayed()
                    compose.onNodeWithTag("whats-up-overview-protected").assertIsDisplayed()
                    preview("cover-overview")
                    compose.onNodeWithText("Conversations").performClick()
                }
                selectConversation("Jamie Lee")
                val latestBubble = hasAnyAncestor(hasTestTag("whats-up-message-${latest.id}")) and
                    hasText("See you tomorrow.")
                compose.waitUntil(15_000) {
                    compose.onAllNodes(latestBubble, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() &&
                        compose.onAllNodesWithText("Loading message…").fetchSemanticsNodes().isEmpty()
                }
                compose.onNode(latestBubble, useUnmergedTree = true).assertIsDisplayed()
                preview("cover-thread")
                if (isPreview && build >= 104) {
                    compose.onNodeWithTag("whats-up-nova-composer").assertIsDisplayed()
                    preview("cover-nova-conversation")
                }
                val history = compose.onNodeWithTag("guardian-conversation-history")
                history.performScrollToIndex(12)
                compose.onNodeWithTag("whats-up-jump-latest").performClick()
                compose.onNodeWithTag("whats-up-message-${latest.id}").assertIsDisplayed()
                backToConversations()
                selectConversation("Morgan Tate")
                compose.onNodeWithText("Can we talk about yesterday?").assertDoesNotExist()
                // The Guardian tag is independently clickable in Build 108; tapping the
                // centre of the parent bubble can hit the tag rather than message review.
                history.performScrollToNode(hasTestTag("whats-up-hidden-${viewable.id}"))
                compose.onNodeWithTag("whats-up-expand-${viewable.id}", useUnmergedTree = true)
                    .performScrollTo().assertIsDisplayed().performClick()
                history.performScrollToNode(hasTestTag("whats-up-view-${viewable.id}"))
                val viewButton = compose.onNodeWithTag("whats-up-view-${viewable.id}", useUnmergedTree = true)
                viewButton.assertIsDisplayed()
                compose.onNodeWithText("Can we talk about yesterday?").assertDoesNotExist()
                preview("cover-hidden")
                viewButton.performClick()
                waitFor("Can we talk about yesterday?")
                compose.onNodeWithTag("whats-up-revealed-bubble").assertIsDisplayed()
                history.performScrollToNode(hasTestTag("whats-up-hidden-${remainsHidden.id}"))
                compose.onNodeWithTag("whats-up-hidden-${remainsHidden.id}").assertIsDisplayed()
                compose.onNodeWithText("After everything I have done for you.").assertDoesNotExist()
                preview("cover-revealed")
                backToConversations()
                compose.onNodeWithTag("whats-up-provider-DUAL_MESSENGER").performClick()
                waitFor("Good evening!")
                compose.onNodeWithText("Morgan Tate").assertDoesNotExist()
            }
            setLayout(LauncherTheme.DARK, 790)
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
                waitForLockScreen()
                assertSecureInbox()
                unlock()
                selectConversation("Morgan Tate")
                compose.onNodeWithTag("whats-up-conversations").assertIsDisplayed()
                compose.onNodeWithTag("whats-up-thread").assertIsDisplayed()
                compose.onNodeWithText("Can we talk about yesterday?").assertDoesNotExist()
                preview("inner-dark")
                if (isPreview && context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode >= 104) {
                    compose.onNodeWithTag("whats-up-nova-composer").assertIsDisplayed()
                    preview("inner-nova-conversation")
                }
                if (isPreview) {
                    assertTrue(screenshotPreference.setAllowed(false))
                    compose.waitUntil(5_000) { currentSecureInbox() }
                }
            }
        } finally {
            try {
                if (isPreview) store.setWhatsUpContactTrusted(previewTrust, false)
            } finally {
                shell("wm size $previousSize")
                shell("wm density $previousDensity")
            }
        }
    }

    @Test fun brandedAuthenticationSearchAndAccountFilters() = fixture {
        val now = System.currentTimeMillis()
        seed("shortcut:west", "Avery West", now - 3, "Good morning.", now)
        seed("shortcut:club", "Avery West", now - 2, "Hi!", now,
            witness = GuardianWhatsUpIdentity(true, groupName = "Running club (7 messages)"))
        seed("shortcut:west", "Other identity", now - 1, "Thanks!", now,
            account = "DUAL_MESSENGER", profile = 7L)
        ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
            waitForLockScreen()
            assertSecureInbox()
            compose.onNodeWithTag("whats-up-auth").assertIsDisplayed()
            compose.onNodeWithTag("whats-up-mark").assertIsDisplayed()
            for (privateText in listOf("Avery West", "Running club", "Good morning.", "1 new", "1 total")) {
                compose.onNodeWithText(privateText).assertDoesNotExist()
            }
            compose.onNodeWithContentDescription("Search conversations").assertDoesNotExist()
            unlock()
            waitFor("Avery West")
            compose.onNodeWithText("Running club").assertIsDisplayed()
            val providers = listOf("all_messages", "MAIN_WHATSAPP", "DUAL_MESSENGER",
                GUARDIAN_MESSENGER_ACCOUNT, GUARDIAN_PHONE_MESSAGES_ACCOUNT)
            providers.forEach { account ->
                compose.onNodeWithTag("whats-up-provider-$account").assertIsDisplayed()
            }
            fun assertProviderUnreadTotals() {
                compose.onNodeWithTag("whats-up-provider-unread-all_messages", useUnmergedTree = true)
                    .assert(hasText("3") or hasAnyDescendant(hasText("3")))
                compose.onNodeWithTag("whats-up-provider-unread-MAIN_WHATSAPP", useUnmergedTree = true)
                    .assert(hasText("2") or hasAnyDescendant(hasText("2")))
                compose.onNodeWithTag("whats-up-provider-unread-DUAL_MESSENGER", useUnmergedTree = true)
                    .assert(hasText("1") or hasAnyDescendant(hasText("1")))
                compose.onNodeWithTag("whats-up-provider-unread-$GUARDIAN_MESSENGER_ACCOUNT", useUnmergedTree = true)
                    .assertDoesNotExist()
                compose.onNodeWithTag("whats-up-provider-unread-$GUARDIAN_PHONE_MESSAGES_ACCOUNT", useUnmergedTree = true)
                    .assertDoesNotExist()
            }
            assertProviderUnreadTotals()
            val conversations = compose.onNodeWithTag("whats-up-conversations").fetchSemanticsNode().boundsInRoot
            val bottomProviders = compose.onNodeWithTag("whats-up-provider-bar").fetchSemanticsNode().boundsInRoot
            assertTrue(bottomProviders.top >= conversations.bottom - 1)
            compose.onNodeWithTag("whats-up-provider-all_messages").performClick().assertIsSelected()
            waitFor("Other identity")
            compose.onNodeWithText("Avery West").assertIsDisplayed()
            compose.onNodeWithTag("whats-up-provider-MAIN_WHATSAPP").performClick().assertIsSelected()
            compose.onNodeWithText("Other identity").assertDoesNotExist()
            assertProviderUnreadTotals()
            compose.onNodeWithContentDescription("Search conversations").performClick()
            compose.onNodeWithTag("whats-up-search").performTextInput("aVeRy")
            compose.onNodeWithText("Running club").assertDoesNotExist()
            compose.onNodeWithText("Avery West").assertIsDisplayed()
            compose.onNodeWithContentDescription("Close search").performClick()
            compose.onNodeWithTag("whats-up-filter").performClick()
            compose.onNodeWithTag("whats-up-filter-GROUPS").performClick()
            compose.onNodeWithText("Running club").assertIsDisplayed()
            compose.onNodeWithText("Avery West").assertDoesNotExist()
            compose.onNodeWithTag("whats-up-provider-DUAL_MESSENGER").performClick()
            waitFor("Other identity")
            compose.onNodeWithText("Running club").assertDoesNotExist()
            compose.onNodeWithTag("whats-up-provider-MAIN_WHATSAPP").performClick()
            waitFor("Avery West")
            compose.onAllNodesWithTag("whats-up-unread-count", useUnmergedTree = true).assertCountEquals(2)
            assertSecureInbox()
        }
    }

    @Test fun coverSearchFilterReturnAndLockRetireNavigation() = fixture {
        val now = System.currentTimeMillis()
        seed("shortcut:journey", "Fictional journey", now - 2, "A synthetic note.", now,
            witness = GuardianWhatsUpIdentity(true, groupName = "Fictional journey"))
        seed("shortcut:other", "Unrelated fixture", now - 1, "Another synthetic note.", now)
        ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
            waitForLockScreen()
            unlock()
            waitFor("Fictional journey")
            compose.onNodeWithContentDescription("Search conversations").performClick()
            compose.onNodeWithTag("whats-up-search").performTextInput("journey")
            compose.onNodeWithTag("whats-up-filter").performClick()
            compose.onNodeWithTag("whats-up-filter-GROUPS").performClick()
            compose.onNodeWithText("Unrelated fixture").assertDoesNotExist()
            selectConversation("Fictional journey")
            backToConversations()
            compose.onNodeWithTag("whats-up-search").assertTextContains("journey")
            compose.onNodeWithTag("whats-up-filter").assertTextContains("Groups")
            compose.onNodeWithText("Unrelated fixture").assertDoesNotExist()
            compose.onNodeWithTag("whats-up-provider-DUAL_MESSENGER").performClick().assertIsSelected()
            compose.onNodeWithTag("whats-up-search").assertDoesNotExist()
            compose.onNodeWithTag("whats-up-provider-MAIN_WHATSAPP").performClick().assertIsSelected()
            waitFor("Unrelated fixture")
            compose.onNodeWithContentDescription("Search conversations").performClick()
            compose.onNodeWithTag("whats-up-search").performTextInput("journey")
            assertLosesReaderWhenSystemShadeTakesFocus()
            compose.onNodeWithTag("whats-up-search").assertDoesNotExist()
            unlock()
            waitFor("Unrelated fixture")
            compose.onNodeWithTag("whats-up-search").assertDoesNotExist()
        }
    }

    @Test fun activityCloudWizardIsReachableAndRefusesUnconfiguredProvider() = fixture {
        val providers = AssistantProviderSelection(context)
        val previous = providers.current()
        assertTrue(providers.select(AssistantProvider.LOCAL_ONLY))
        try {
            val now = System.currentTimeMillis()
            seed("shortcut:cloud-entry", "Cloud entry fixture", now, "Good morning.", now)
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
                waitForLockScreen()
                unlock()
                compose.onNodeWithContentDescription("What’s Up settings").performClick()
                compose.onNodeWithTag("whats-up-settings").performScrollToNode(hasTestTag("whats-up-history-open"))
                compose.onNodeWithTag("whats-up-history-open").performClick()
                compose.onNodeWithTag("whats-up-cloud-review").assertIsDisplayed()
                compose.onNodeWithText("Automatic", substring = false).performClick()
                compose.onNodeWithTag("whats-up-cloud-review-list").performScrollToNode(hasTestTag("whats-up-cloud-grant"))
                compose.onNodeWithTag("whats-up-cloud-grant").assertIsNotEnabled()
                compose.onNodeWithTag("whats-up-cloud-review-list").performScrollToNode(hasText("Cloud consent needs a configured remote provider", substring = true))
                compose.onNodeWithText("Cloud consent needs a configured remote provider", substring = true).assertIsDisplayed()
            }
        } finally {
            assertTrue(providers.select(previous))
        }
    }

    @Test fun localSelectionReviewKeepsExactSourceDateAndRetiresOnLock() = fixture {
        val providers = AssistantProviderSelection(context)
        val previous = providers.current()
        assertTrue(providers.select(AssistantProvider.LOCAL_ONLY))
        try {
            val now = System.currentTimeMillis()
            // Use the same naturally low-risk wording exercised by the selection-mode fixtures.
            // A distinct earlier local date makes the exact-source date check meaningful.
            val body = "Good morning."
            val sourceDate = java.time.Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().minusDays(1)
            val sourceTime = sourceDate.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val first = seed("shortcut:source-review", "Source review fixture", sourceTime, body, now)
            val other = seed("shortcut:source-review", "Source review fixture", now - 1, "Good evening!", now)
            val held = seed("shortcut:source-review", "Source review fixture", now, "After everything I have done for you.", now)
            assertEquals(GuardianInboxSection.COOLING, held.section)
            // Verify actual authenticated-store classification, not a test-only access override.
            assertEquals(mapOf(first.id to body, other.id to "Good evening!"),
                store.whatsUpSafeBodies(setOf(first.id, other.id, held.id), 7, guardianInboxClock(context)))
            val date = NovaCapturedDateRangePolicy.label(sourceDate)
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
                waitForLockScreen()
                unlock()
                selectConversation("Source review fixture")
                compose.onNodeWithTag("whats-up-nova-composer").assertIsDisplayed()
                // Navigate to the actual durable source's stable lazy item key, not a conditional
                // presentation tag whose spelling depends on its current protection/loading state.
                compose.onNodeWithTag("guardian-conversation-history")
                    .performScrollToKey("message-${first.id}")
                compose.waitUntil(15_000) {
                    compose.onAllNodesWithTag("whats-up-message-select-gesture-${first.id}", useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithTag("whats-up-message-select-gesture-${first.id}", useUnmergedTree = true)
                    .performScrollTo().assertIsDisplayed().performTouchInput { longClick() }
                compose.onNodeWithTag("whats-up-nova-review").assertIsDisplayed().performClick()
                compose.onNodeWithTag("whats-up-nova-approve").assertIsNotEnabled()
                compose.onNodeWithTag("whats-up-nova-preview-expand").performScrollTo().performClick()
                compose.onNodeWithTag("whats-up-nova-payload").assertTextEquals(body)
                compose.onNodeWithTag("whats-up-nova-source-dates").assertTextEquals("[E1] $date")
                compose.onNodeWithTag("whats-up-nova-approve").performClick()
                waitFor("On-device wording review")
                compose.onNodeWithText("Review 1 source excerpts").performScrollTo().performClick()
                compose.onNodeWithTag("whats-up-nova-source-date-1").assertTextEquals(date)
                compose.onNodeWithText("[E1] $body").assertIsDisplayed()
                assertLosesReaderWhenSystemShadeTakesFocus()
                compose.onNodeWithTag("whats-up-nova-source-date-1").assertDoesNotExist()
                compose.onNodeWithTag("whats-up-nova-reply").assertDoesNotExist()
            }
        } finally {
            assertTrue(providers.select(previous))
        }
    }

    @Test fun messagingStyleIdentityReconcilesOnlyWitnessedDirectMessages() = fixture {
        val now = System.currentTimeMillis()
        val self = Person.Builder().setKey("self").setName("Owner").build()
        val sender = Person.Builder().setKey("remote").setName("Alex").setUri("tel:+447700900087").build()
        val keyOnly = Person.Builder().setKey("remote").setName("Alex (2 messages)").build()
        fun incoming(second: Person, shortcut: String? = null): GuardianCaptureEvent {
            val style = Notification.MessagingStyle(self).setGroupConversation(false)
                .addMessage("Good morning.", now - 3, sender)
                .addMessage("Outgoing", now - 2, self)
                .addMessage("Hi!", now - 1, second)
            val payload = Notification.Builder(context, "fictional").setStyle(style)
                .setCategory(Notification.CATEGORY_MESSAGE).apply { if (shortcut != null) setShortcutId(shortcut) }.build()
            return checkNotNull(guardianMainNotificationEvent(payload, ProbeAccount.MAIN, GUARDIAN_WHATSAPP,
                true, 0L, "ephemeral", now))
        }
        val mixed = incoming(keyOnly)
        assertEquals(listOf("Good morning.", "Hi!"), mixed.entries.map { it.text })
        assertEquals(setOf("person-key:remote", "person-uri:tel:+447700900087"), mixed.whatsUpIdentity?.directAliases)
        assertNull(incoming(Person.Builder().setName("Alex").setKey("stranger").build()).whatsUpIdentity)
        assertNull(incoming(Person.Builder().setName("Alex").build()).whatsUpIdentity)
        val groupStyle = Notification.MessagingStyle(self).setConversationTitle("Fictional group")
            .addMessage("Good morning.", now - 3, sender)
            .addMessage("Hi!", now - 1, Person.Builder().setName("Casey").setKey("casey").build())
        val groupNotification = Notification.Builder(context, "fictional").setStyle(groupStyle)
            .setCategory(Notification.CATEGORY_MESSAGE).setShortcutId("fictional-group").build()
        groupNotification.extras.remove(Notification.EXTRA_IS_GROUP_CONVERSATION)
        val groupEvent = checkNotNull(guardianMainNotificationEvent(groupNotification, ProbeAccount.MAIN,
            GUARDIAN_WHATSAPP, true, 0L, "group-fixture", now))
        assertEquals(GuardianWhatsUpIdentity(group = true, groupName = "Fictional group"), groupEvent.whatsUpIdentity)
        val clock = guardianInboxClock(context)
        val legacy = seed("person-uri:tel:+447700900087", "Before rename", now - 8, "Hello.", now)
        seed("person-key:another", "Alex", now - 7, "Same display name.", now)
        for (event in listOf(mixed, incoming(keyOnly, "current"), mixed)) {
            check(store.append(event, 7, now, assess = false, clock = clock).allDurable)
        }
        val rows = GuardianCaptureStore(context).whatsUpRows(7, guardianInboxClock(context))
        val entries = whatsUpConversationEntries(rows, showSenders = true)
        assertEquals(2, entries.size)
        val joined = entries.single { legacy.id in it.sourceIds }
        assertEquals(5, joined.sourceIds.size)
        assertEquals(3, joined.count)
        assertEquals(3, joined.unreadCount)
        assertEquals("Alex", joined.title)
        assertEquals(2, joined.trustKeys.size)
        assertEquals(1, entries.single { legacy.id !in it.sourceIds }.count)
        check(store.markWhatsUpRead(joined.sourceIds, 7, guardianInboxClock(context)))
        val reopened = whatsUpConversationEntries(GuardianCaptureStore(context).whatsUpRows(7, guardianInboxClock(context)), true)
        assertEquals(0, reopened.single { legacy.id in it.sourceIds }.unreadCount)
        assertEquals(1, reopened.single { legacy.id !in it.sourceIds }.unreadCount)
    }

    @Test fun groupUpdatesUseTheRankedConversationAndStaySeparateAcrossAccounts() = fixture {
        val now = System.currentTimeMillis()
        val owner = Person.Builder().setName("Owner").setKey("owner").build()
        val alex = Person.Builder().setName("Alex").setUri("tel:+447700900061").build()
        val casey = Person.Builder().setName("Casey").setUri("tel:+447700900062").build()

        fun payload(updated: Boolean, summary: Boolean = false): Notification {
            val style = Notification.MessagingStyle(owner).setConversationTitle("Fictional group")
                .setGroupConversation(true)
                .addMessage("Outgoing", now - 1, owner)
                .addMessage("First", now - 3, alex)
            if (updated) style.addMessage("Second", now - 2, casey)
            return Notification.Builder(context, "fictional").setStyle(style)
                .setCategory(Notification.CATEGORY_MESSAGE).setGroup("synthetic-notifications")
                .setGroupSummary(summary).build()
        }

        fun main(notification: Notification, notificationKey: String) = guardianMainNotificationEvent(
            notification, ProbeAccount.MAIN, GUARDIAN_WHATSAPP, true, 0L, notificationKey, now, "group-id")

        val first = checkNotNull(main(payload(false), "first-post"))
        val inferredGroup = payload(true)
        inferredGroup.extras.remove(Notification.EXTRA_IS_GROUP_CONVERSATION)
        val update = checkNotNull(main(inferredGroup, "later-post"))
        val friends = checkNotNull(guardianFriendsNotificationEvent(payload(true), 12L, now, "group-id"))
        assertEquals("shortcut:group-id", first.conversation)
        assertEquals(first.conversation, update.conversation)
        assertEquals(first.whatsUpIdentity, update.whatsUpIdentity)
        assertEquals(listOf("Alex", "Casey"), update.entries.map { it.displayName })
        assertEquals(listOf("First", "Second"), update.entries.map { it.text })
        assertEquals("DUAL_MESSENGER", friends.captureAccount)
        assertTrue(friends.requiresContactConsent)
        assertNull(main(payload(true, summary = true), "summary"))
        assertNull(guardianFriendsNotificationEvent(payload(true, summary = true), 12L, now, "group-id"))
        assertNull(guardianFriendsNotificationEvent(payload(true), 12L, now, null))

        val clock = guardianInboxClock(context)
        listOf(first, update, friends).forEach {
            check(store.append(it, 7, now, assess = false, clock = clock).allDurable)
        }
        val groups = whatsUpConversationEntries(store.whatsUpRows(7, clock), showSenders = true)
        assertEquals(2, groups.size)
        assertTrue(groups.all { it.title == "Fictional group" && it.count == 2 })
        assertTrue(groups.all { it.messages.map { message -> message.senderName } == listOf("Alex", "Casey") })
        assertEquals(setOf(0L, 12L), groups.map { it.key.thread?.profile }.toSet())
    }

    @Test fun supportedMessengerCaptureUsesItsOwnServiceIdentityAndExplicitContactScope() = fixture {
        val now = System.currentTimeMillis()
        val owner = Person.Builder().setName("Owner").setKey("owner").build()
        val sender = Person.Builder().setName("Shared sender").setKey("same-sender").build()
        val style = Notification.MessagingStyle(owner).setGroupConversation(false)
            .addMessage("Outgoing", now - 2, owner).addMessage("Incoming", now - 1, sender)
        val notification = Notification.Builder(context, "fictional")
            .setCategory(Notification.CATEGORY_MESSAGE).setStyle(style).build()
        assertNull(guardianMessengerNotificationEvent(notification, 0L, now, null))
        val messenger = checkNotNull(guardianMessengerNotificationEvent(notification, 0L, now, "shared-thread"))
        val whatsapp = checkNotNull(guardianMainNotificationEvent(notification, ProbeAccount.MAIN,
            GUARDIAN_WHATSAPP, true, 0L, "notification", now, "shared-thread"))
        assertEquals(GUARDIAN_MESSENGER, messenger.app)
        assertEquals(GUARDIAN_MESSENGER_ACCOUNT, messenger.captureAccount)
        assertEquals(listOf("Incoming"), messenger.entries.map { it.text })
        assertTrue(messenger.requiresContactConsent)
        val key = GuardianConversationKey(messenger.app, messenger.profileSerial, messenger.conversation)
        assertFalse(guardianCaptureAllowed(false, key, null))
        assertTrue(guardianCaptureAllowed(false, key, GuardianContact(key, "Fictional contact")))
        val secret = notification.clone().apply { visibility = Notification.VISIBILITY_SECRET }
        assertNull(guardianMessengerNotificationEvent(secret, 0L, now, "shared-thread"))
        val clock = guardianInboxClock(context)
        listOf(messenger, whatsapp).forEach { check(store.append(it, 7, now, assess = false, clock = clock).allDurable) }
        val groups = whatsUpConversationEntries(store.whatsUpRows(7, clock), showSenders = true)
        assertEquals(setOf(GUARDIAN_MESSENGER_ACCOUNT, "MAIN_WHATSAPP"), groups.map { it.key.captureAccount }.toSet())
        assertEquals(2, groups.map { it.stableId }.distinct().size)
        val whatsAppTrust = groups.single { it.key.captureAccount == "MAIN_WHATSAPP" }.trustKeys
        val messengerTrust = groups.single { it.key.captureAccount == GUARDIAN_MESSENGER_ACCOUNT }.trustKeys
        assertTrue(whatsAppTrust.isNotEmpty())
        assertEquals(1, messengerTrust.size)
        try {
            val savedWhatsApp = store.setWhatsUpContactTrusted(whatsAppTrust, true)
            assertTrue(savedWhatsApp.none { it in messengerTrust })
            val both = store.setWhatsUpContactTrusted(messengerTrust, true)
            assertTrue(both.any { it in whatsAppTrust })
            assertTrue(both.containsAll(messengerTrust))
            val reread = GuardianCaptureStore(context).whatsUpTrustedContacts()
            assertEquals(both, reread)
            assertTrue(store.setWhatsUpContactTrusted(messengerTrust, false).any { it in whatsAppTrust })
        } finally {
            store.setWhatsUpContactTrusted(messengerTrust, false)
            store.setWhatsUpContactTrusted(whatsAppTrust, false)
        }
    }

    @Test fun standaloneDrivingHomeBlocksSmsComposeWithoutAnActiveShift() = fixture {
        val previous = LauncherEnvironment.current(context)
        val working = NovaSystemConfig(context, "working-mode")
        val previousShift = working.read()
        try {
            working.clear()
            LauncherEnvironment.DRIVING.activate(context)
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.whatsUpIntent(context)).use {
                waitForLockScreen()
                unlock()
                compose.onNodeWithContentDescription("Send SMS").performClick()
                waitFor("Exit Driving Mode to prepare an SMS.")
                compose.onNodeWithTag("whats-up-sms-composer").assertDoesNotExist()
            }
        } finally {
            if (previousShift == null) working.clear() else working.write(previousShift)
            previous.activate(context)
        }
    }

    private fun setLayout(theme: LauncherTheme, width: Int) {
        val previous = launcher.read()
        check(launcher.save(previous.copy(appearance = previous.appearance.copy(theme = theme))))
        shell("wm density 160")
        shell("wm size ${width}x880")
    }

    private fun displayOverride(property: String) = shell("wm $property").lineSequence()
        .firstOrNull { it.startsWith("Override") }?.substringAfter(": ")?.trim() ?: "reset"

    private fun fixture(run: () -> Unit) {
        check(Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk_gphone"))
        check(Build.VERSION.SDK_INT == 37 && context.packageName.endsWith(".hiddenprototype"))
        val baseline = launcher.read()
        val defaultHome = launcher.askForDefaultHome()
        val previousCapture = screenshotPreference.isAllowed
        // Several tests switch tabs. Restore both display choices after the activity exits
        // so the next test sees the original installation, even in a shared shard.
        val display = context.getSharedPreferences(WHATS_UP_DISPLAY, android.content.Context.MODE_PRIVATE)
        val opening = display.getString("opening", null)
        val overview = if (display.contains("last_overview")) display.getBoolean("last_overview", false) else null
        check(store.inboxRows(7, guardianInboxClock(context)).isEmpty()) { "Provide a disposable, empty Android test installation." }
        withSyntheticCredentialCleanup(keyguard, pin, ::shell,
            { instrumentation.runOnMainSync { inbox?.finish() } },
            { store.clear() }, { check(launcher.save(baseline)) },
            { check(launcher.setAskForDefaultHome(defaultHome)) },
            { check(screenshotPreference.setAllowed(previousCapture)) },
            {
                val edit = display.edit().putString("opening", opening)
                if (overview == null) edit.remove("last_overview") else edit.putBoolean("last_overview", overview)
                check(edit.commit())
                check(display.getString("opening", null) == opening)
                check(display.contains("last_overview") == (overview != null))
                if (overview != null) check(display.getBoolean("last_overview", !overview) == overview)
            },
        ) {
            check(screenshotPreference.setAllowed(false))
            assertTrue(shell("locksettings set-pin $pin").contains("Pin set", ignoreCase = true))
            compose.waitUntil(5_000) { keyguard.isDeviceSecure }
            check(launcher.setAskForDefaultHome(false))
            check(launcher.save(baseline.copy(configured = true)))
            run()
        }
    }

    private fun seed(
        identity: String, name: String, time: Long, body: String, now: Long,
        account: String = "MAIN_WHATSAPP", profile: Long = 0L,
        witness: GuardianWhatsUpIdentity? = null,
    ): GuardianInboxRow {
        val event = GuardianCaptureEvent(profile, identity, now,
            listOf(GuardianCaptureEntry(time, identity, body, name)), captureAccount = account, whatsUpIdentity = witness)
        val clock = guardianInboxClock(context)
        check(store.append(event, 7, now, assess = false, clock = clock).allDurable)
        store.assessCaptured(event, 7, clock, classifyWithoutExamples = true)
        return store.notificationRows(event, 7, clock).single()
    }

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command),
    ).bufferedReader().use { it.readText() }

    private fun waitFor(text: String) {
        compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun selectConversation(title: String) {
        waitFor(title)
        compose.onNodeWithText(title).performClick()
        compose.onNodeWithTag("whats-up-thread").assertIsDisplayed()
    }

    private fun backToConversations() = compose.onNodeWithContentDescription("Back to conversations").performClick()

    @Test fun capturesGuardianAnalysisConsent() = fixture {
        val now = System.currentTimeMillis()
        val body = "Could we talk about this tomorrow?"
        val captured = seed("shortcut:analysis-fixture", "Fictional contact", now - 1, body, now)
        ActivityScenario.launch<GuardianInboxActivity>(
            GuardianInboxActivity.notificationInboxIntent(context, captured.id),
        ).use { scenario ->
            scenario.onActivity { inbox = it }
            waitFor("Unlock Guardian Inbox")
            assertSecureInbox()
            unlock("guardian-conversation-history", "Unlock Guardian Inbox")
            waitFor("Review message")
            compose.onNodeWithText(body).assertDoesNotExist()
            compose.onNodeWithText("Review message").performScrollTo().performClick()
            waitFor("Analyse with Nova")
            compose.onNodeWithText("Analyse with Nova").performScrollTo().performClick()
            val approve = compose.onNodeWithTag("whats-up-nova-approve")
            val payload = compose.onNodeWithTag("whats-up-nova-payload")
            approve.performScrollTo().assertIsDisplayed().assertIsNotEnabled()
            compose.onNodeWithTag("whats-up-nova-preview-expand").performScrollTo().performClick()
            payload.assertTextContains(body, substring = true)
            payload.assertTextContains("without diagnosing anyone", substring = true)
            compose.onNodeWithTag("whats-up-nova-reply").assertDoesNotExist()
            if (InstrumentationRegistry.getArguments().getString("novaosBuild101Preview") == "true") {
                check(screenshotPreference.setAllowed(true))
                payload.performTouchInput { swipeUp() }
                preview("cover-guardian-analysis-consent")
            }
            compose.onNodeWithText("Cancel", substring = false).performScrollTo().performClick()
            approve.assertDoesNotExist()
            compose.onNodeWithTag("whats-up-nova-reply").assertDoesNotExist()
        }
    }

    @Test fun guardianLocalInsightsReviewASelectedExcerptAndItsFollowUp() = fixture {
        val providers = AssistantProviderSelection(context)
        val previous = providers.current()
        assertTrue(providers.select(AssistantProvider.LOCAL_ONLY))
        try {
            val now = System.currentTimeMillis()
            val body = "Could we talk about this tomorrow?"
            val captured = seed("shortcut:local-insights-fixture", "Fictional contact", now - 1, body, now)
            ActivityScenario.launch<GuardianInboxActivity>(GuardianInboxActivity.notificationInboxIntent(context, captured.id))
                .use { scenario ->
                    scenario.onActivity { inbox = it }
                    waitFor("Unlock Guardian Inbox")
                    unlock("guardian-conversation-history", "Unlock Guardian Inbox")
                    waitFor("Review message")
                    compose.onNodeWithText("Review message").performScrollTo().performClick()
                    waitFor("Analyse with Nova")
                    compose.onNodeWithText("Analyse with Nova").performScrollTo().performClick()

                    fun review() {
                        // A follow-up re-reads the authenticated excerpt on Dispatchers.IO.
                        // Compose idle alone does not imply that the encrypted read finished.
                        // Wait for the actual review sheet, then require a fresh exact-preview
                        // confirmation exactly as for the initial review.
                        waitFor("Review on this device")
                        val approve = compose.onNodeWithText("Review on this device")
                        approve.performScrollTo().assertIsDisplayed()
                        compose.onNodeWithTag("whats-up-nova-approve").assertIsNotEnabled()
                        compose.onNodeWithTag("whats-up-nova-payload").assertDoesNotExist()
                        compose.onNodeWithTag("whats-up-nova-preview-expand").performScrollTo().performClick()
                        compose.onNodeWithTag("whats-up-nova-payload").assertTextEquals(body)
                        compose.onNodeWithText("Send to Nova").assertDoesNotExist()
                        approve.performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
                    }
                    review()
                    waitFor("On-device wording review")
                    compose.onNodeWithText("None evident").performScrollTo().assertIsDisplayed()
                    compose.onNodeWithText("[E1] $body").assertDoesNotExist()
                    compose.onNodeWithText("Review 1 source excerpts").performScrollTo().performClick()
                    waitFor("[E1] $body")
                    compose.onNodeWithText("[E1] $body").performScrollTo().assertIsDisplayed()
                    compose.onNodeWithText("Hide reviewed sources").performScrollTo().performClick()
                    compose.onNodeWithText("[E1] $body").assertDoesNotExist()
                    if (InstrumentationRegistry.getArguments().getString("novaosBuild101Preview") == "true") {
                        check(screenshotPreference.setAllowed(true))
                        preview("cover-local-behaviour-insights")
                    }

                    val input = compose.onNodeWithTag("whats-up-nova-input")
                    input.performScrollTo().performTextInput("What was reviewed?")
                    compose.onNodeWithTag("whats-up-nova-review").performScrollTo().performClick()
                    review()
                    compose.waitUntil(5_000) {
                        compose.onAllNodesWithText("On-device wording review").fetchSemanticsNodes().size == 2
                    }
                }
        } finally {
            assertTrue(providers.select(previous))
        }
    }

    @Test fun guardianDashboardAndInbox() = fixture {
        val now = System.currentTimeMillis()
        val held = "After everything I have done for you. Synthetic protected fixture."
        seed("shortcut:local-ready", "Jamie", now - 1, "Good morning", now)
        seed("shortcut:local-cooling", "Morgan", now, held, now)
        val capture = InstrumentationRegistry.getArguments().getString("novaosBuild101Preview") == "true"
        val entry = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .setClass(context, NovaLauncherActivity::class.java)
        ActivityScenario.launch<NovaLauncherActivity>(entry).use { scenario ->
            val pager = compose.onNodeWithTag("launcher-home-pages")
            compose.waitUntil(15_000) { pager.isDisplayed() }
            pager.performTouchInput { swipeRight() }
            val ready = compose.onNodeWithTag("guardian-ready-tile")
            val cooling = compose.onNodeWithTag("guardian-cooling-tile")
            compose.waitUntil(15_000) {
                runCatching { ready.assertTextContains("1"); cooling.assertTextContains("1") }.isSuccess
            }
            ready.assertIsDisplayed()
            cooling.assertIsDisplayed()
            compose.onNodeWithText(held).assertDoesNotExist()
            if (capture) {
                check(screenshotPreference.setAllowed(true))
                scenario.onActivity { check(it.hasWindowFocus()) }
                var home: NovaLauncherActivity? = null
                scenario.onActivity { home = it }
                preview("cover-guardian-dashboard", checkNotNull(home))
                check(screenshotPreference.setAllowed(false))
            }
            ready.performClick()
            compose.waitUntil(15_000) {
                instrumentation.runOnMainSync {
                    inbox = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<GuardianInboxActivity>().singleOrNull()
                }
                inbox != null && compose.onAllNodesWithText("Unlock Guardian Inbox")
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
            assertSecureInbox()
            unlock("guardian-tab-Inbox", "Unlock Guardian Inbox")
            waitFor("Ready")
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("2 retained", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Good morning").assertDoesNotExist()
            compose.onNodeWithText(held).assertDoesNotExist()
            if (capture) {
                check(screenshotPreference.setAllowed(true))
                preview("cover-guardian-inbox")
            }
            compose.onNodeWithText("Cooling").performClick()
            waitFor("Message protected")
            compose.onNodeWithText(held).assertDoesNotExist()
            compose.onNodeWithTag("guardian-tab-Learning").performClick()
            waitFor("Collect personal impact feedback")
            compose.onNodeWithText("Use feedback for local personalisation").assertDoesNotExist()
        }
    }

    @Test fun notificationSwipeOpensAuthenticatedCentre() = fixture {
        val original = launcher.read()
        val component = LauncherBuiltIn.CALCULATOR.app(context.packageName).component
        val configured = original.copy(
            workspaceGesture = LauncherGesture.NONE,
            cover = LauncherLayout(pages = listOf(listOf(LauncherItem.App(component)))),
            homeOptions = original.homeOptions.copy(showHeading = false, showSanctuaryBanner = false),
        )
        check(launcher.save(configured))
        assertEquals(LauncherGesture.NONE, launcher.read().workspaceGesture)
        val entry = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .setClass(context, NovaLauncherActivity::class.java)
        ActivityScenario.launch<NovaLauncherActivity>(entry).use {
            val icon = compose.onNode(hasTestTag("launcher-app-$component") and
                !hasAnyAncestor(hasTestTag("launcher-app-library")))
            compose.waitUntil(15_000) { icon.isDisplayed() }
            val pager = compose.onNodeWithTag("launcher-home-pages")
            val start = icon.fetchSemanticsNode().boundsInRoot.center - pager.fetchSemanticsNode().boundsInRoot.topLeft
            pager.performTouchInput { swipe(start, start + androidx.compose.ui.geometry.Offset(0f, height * .35f), 240L) }
            compose.onNodeWithTag("notification-centre-cover").assertIsDisplayed()
            compose.onNodeWithText("Safe Notifications history").performScrollTo().performClick()
            compose.waitUntil(15_000) {
                instrumentation.runOnMainSync {
                    inbox = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<GuardianInboxActivity>().singleOrNull()
                }
                inbox != null && compose.onAllNodesWithText("Unlock Guardian Inbox")
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
            compose.onNodeWithText("Safe Notifications").assertIsDisplayed()
            compose.onNodeWithTag("guardian-safe-centre").assertDoesNotExist()
            assertSecureInbox()
            unlock(destination = "guardian-safe-centre", action = "Unlock Guardian Inbox")
            compose.onNodeWithText("Protected notifications").assertIsDisplayed()
            if (InstrumentationRegistry.getArguments().getString("novaosBuild101Preview") == "true") {
                check(screenshotPreference.setAllowed(true))
                preview("cover-notification-centre")
            }
        }
    }

    private fun waitForLockScreen() {
        compose.waitUntil(15_000) {
            var focused = false
            instrumentation.runOnMainSync {
                inbox = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<GuardianInboxActivity>().singleOrNull()
                focused = inbox?.hasWindowFocus() == true
            }
            focused && compose.onAllNodesWithText("Use device PIN")
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    private fun unlock(destination: String = "whats-up-conversations", action: String = "Use device PIN") {
        compose.onNodeWithText(action).performClick()
        try {
            compose.waitUntil(15_000) { credentialFocused() }
        } catch (timeout: ComposeTimeoutException) {
            val focus = shell("dumpsys window").lineSequence().firstOrNull { "mCurrentFocus=" in it }
            throw AssertionError("System device credential prompt did not gain focus. ${focus.orEmpty().trim()}", timeout)
        }
        SystemClock.sleep(1_000)
        fun submit() {
            shell("input -d 0 text $pin")
            SystemClock.sleep(250)
            if (credentialFocused()) shell("input -d 0 keyevent KEYCODE_ENTER")
        }
        fun returned(): Boolean {
            var resumed = false
            instrumentation.runOnMainSync {
                val focused = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<GuardianInboxActivity>().singleOrNull { it.hasWindowFocus() }
                if (focused != null) {
                    inbox = focused
                    resumed = true
                }
            }
            return resumed
        }
        submit()
        try {
            compose.waitUntil(7_000) { returned() }
        } catch (_: ComposeTimeoutException) {
            if (credentialFocused()) {
                shell("input -d 0 keyevent KEYCODE_MOVE_END ${"KEYCODE_DEL ".repeat(pin.length)}")
                if (credentialFocused()) submit()
            }
            try {
                compose.waitUntil(15_000) { returned() }
            } catch (timeout: ComposeTimeoutException) {
                val focus = shell("dumpsys window displays").lineSequence().firstOrNull { "mCurrentFocus=" in it }
                throw AssertionError("System credential did not return to the reader. ${focus.orEmpty().trim()}", timeout)
            }
        }
        compose.waitUntil(15_000) {
            compose.onAllNodesWithTag(destination).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNodeWithTag(destination).assertIsDisplayed()
    }

    private fun credentialFocused() = shell("dumpsys window").lineSequence().any {
        "mCurrentFocus=" in it && ("ConfirmLock" in it || "BiometricPrompt" in it)
    }

    private fun assertLosesReaderWhenSystemShadeTakesFocus() {
        val active = checkNotNull(inbox)
        try {
            shell("cmd statusbar expand-notifications")
            compose.waitUntil(5_000) {
                var focused = true
                instrumentation.runOnMainSync { focused = active.hasWindowFocus() }
                !focused
            }
            assertSecureInbox()
        } finally {
            shell("cmd statusbar collapse")
        }
        waitForLockScreen()
        compose.onNodeWithTag("whats-up-conversations").assertDoesNotExist()
    }

    private fun isSecure(activity: android.app.Activity) =
        activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    private fun currentSecureInbox(): Boolean {
        var secured = false
        instrumentation.runOnMainSync { secured = inbox?.let(::isSecure) == true }
        return secured
    }

    private fun assertSecureInbox() = assertTrue(currentSecureInbox())

    private fun preview(name: String, home: NovaLauncherActivity? = null, build115: Boolean = false) {
        val args = InstrumentationRegistry.getArguments()
        if (!build115 && args.getString("novaosBuild101Preview") != "true") return
        val output = File(requireNotNull(args.getString("additionalTestOutputDir")))
        val root = (if (build115) File(output, "nova115-updates-about") else output).apply { mkdirs() }
        check((home != null) == (name == "cover-guardian-dashboard"))
        fun captureAllowed(): Boolean {
            if (home == null) return !currentSecureInbox()
            var allowed = false
            instrumentation.runOnMainSync { allowed = home.hasWindowFocus() && !isSecure(home) }
            return allowed
        }
        compose.waitUntil(5_000) { captureAllowed() }
        instrumentation.waitForIdleSync()
        fun focusedWindow() = shell("dumpsys window displays").lineSequence().map(String::trim)
            .single { it.startsWith("mCurrentFocus=") }
        val window = focusedWindow()
        check(window.contains("${context.packageName}/") && window.contains(if (home == null) "GuardianInboxActivity" else "NovaLauncherActivity"))
        // Allow the already-settled Compose frame to reach the Android compositor.
        SystemClock.sleep(300)
        val width = if (name.startsWith("inner")) 790 else 398
        val height = 880
        val deadline = SystemClock.elapsedRealtime() + 8_000
        var observation = "no screenshot"
        do {
            check(focusedWindow() == window && captureAllowed()) { "Preview window lost capture authority." }
            val image = instrumentation.uiAutomation.takeScreenshot()
            if (image != null) {
                try {
                    val frame = ByteArrayOutputStream()
                    if (image.width == width && image.height == height && previewHasContent(image)) {
                        check(image.compress(Bitmap.CompressFormat.PNG, 100, frame))
                    }
                    observation = "${image.width}x${image.height}, ${frame.size()} verified PNG bytes"
                    if (frame.size() >= 8192) {
                        check(focusedWindow() == window && captureAllowed())
                        File(root, "$name.png").outputStream().use(frame::writeTo)
                        return
                    }
                } finally {
                    image.recycle()
                }
            }
            // Window capture eligibility is committed by the compositor after the Activity updates its flags.
            SystemClock.sleep(120)
        } while (SystemClock.elapsedRealtime() < deadline)
        error("Android did not render a complete ${width}x$height fictional screenshot for $name: $observation")
    }

    private fun previewHasContent(image: Bitmap): Boolean {
        val colours = hashSetOf<Int>()
        // Ignore Android status/gesture bars, which can still be visible over a blank compositor frame.
        for (y in 45 until image.height - 45 step 11) {
            for (x in 6 until image.width - 6 step 7) {
                colours += image.getPixel(x, y)
                if (colours.size > 12) return true
            }
        }
        return false
    }
}

