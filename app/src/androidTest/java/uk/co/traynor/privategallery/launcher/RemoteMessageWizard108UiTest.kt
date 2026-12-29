package uk.co.traynor.privategallery.launcher

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisScope
import uk.co.traynor.privategallery.core.guardian.*
import java.util.UUID

/** Fictional UI only: injected callbacks never access a gateway or account. */
class RemoteMessageWizard108UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun futureConsentDoesNotSendHistoryAndHistoryRequiresSeparateConfirmation() {
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "synthetic-selection", "synthetic-connection")
        val row = GuardianInboxRow("synthetic-capture", 10L, GuardianInboxSection.READY, 0L,
            assessment = GuardianAssessment.LOW_RISK,
            conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, 0L, "person:synthetic"),
            captureAccount = "MAIN_WHATSAPP", partialCapture = false)
        val entries = whatsUpConversationEntries(listOf(row), false)
        val id = entries.single().stableId
        var grant: AutomaticMessageAnalysisScope? = null
        var grantCount = 0
        var historyCount = 0
        var revokeCount = 0
        compose.setContent {
            MaterialTheme {
                WhatsUpHistoryReviewWizard(entries, { true }, { _, _, _ -> error("Not local review") }, {},
                    RemoteMessageReviewActions(
                        status = { RemoteMessageReviewStatus(choice, true, grant, grant != null) },
                        grant = { selected, targets, all, allowed ->
                            assertTrue(all)
                            assertEquals(choice, selected)
                            assertEquals(setOf(id), targets)
                            assertTrue(allowed())
                            grantCount++
                            grant = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(), choice.provider,
                                "synthetic-selection", "synthetic-connection", targets, all)
                            true
                        },
                        revoke = { revokeCount++; grant = null; true },
                        review = { scope, capture, includeProtected, allowed ->
                            assertTrue(!includeProtected)
                            assertEquals(grant, scope)
                            assertEquals(row.id, capture)
                            assertTrue(allowed())
                            historyCount++
                            ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.SAVED)
                        },
                        plan = { scope, targets, all, includeProtected, allowed ->
                            assertEquals(grant, scope)
                            assertEquals(setOf(id), targets)
                            assertTrue(all && !includeProtected && allowed())
                            HistoryReviewPlan(mapOf(row.id to if (historyCount == 0) HistoryCaptureStatus.READY else HistoryCaptureStatus.SAVED))
                        }))
            }
        }
        fun reveal(tag: String): SemanticsNodeInteraction {
            compose.onNodeWithTag("whats-up-cloud-review-list").performScrollToNode(hasTestTag(tag))
            return compose.onNodeWithTag(tag).performScrollTo()
        }
        reveal("whats-up-cloud-history-start").assertIsNotEnabled()
        compose.onNodeWithTag("whats-up-intelligence-tab-automatic").performClick()
        reveal("whats-up-cloud-grant").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(0, grantCount); assertEquals(0, historyCount) }
        reveal("whats-up-cloud-grant-future").assertIsOff().performClick().assertIsOn()
        reveal("whats-up-cloud-grant").assertIsNotEnabled()
        reveal("whats-up-cloud-grant-consent").performClick()
        reveal("whats-up-cloud-grant").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, grantCount); assertEquals(0, historyCount) }
        compose.onNodeWithTag("whats-up-intelligence-tab-history").performClick()
        reveal("whats-up-cloud-history-start").assertIsNotEnabled()
        reveal("whats-up-cloud-history-consent").performClick()
        reveal("whats-up-cloud-history-start").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, historyCount) }
        compose.onNodeWithTag("whats-up-history-modal-count").assertTextContains("1 of 1 checked", substring = true)
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithTag("whats-up-intelligence-tab-automatic").performClick()
        reveal("whats-up-cloud-revoke").performClick()
        compose.runOnIdle { assertEquals(1, revokeCount); assertEquals(1, historyCount) }
        compose.onNodeWithTag("whats-up-intelligence-tab-history").performClick()
        reveal("whats-up-cloud-history-start").assertIsNotEnabled()
    }

    @Test fun retryDoesNotAdvanceProgressUntilCaptureIsActuallyProcessed() {
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "synthetic-selection", "synthetic-connection")
        val row = GuardianInboxRow("synthetic-retry", 10L, GuardianInboxSection.READY, 0L,
            assessment = GuardianAssessment.LOW_RISK,
            conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, 0L, "person:retry"),
            captureAccount = "MAIN_WHATSAPP", partialCapture = false)
        val entries = whatsUpConversationEntries(listOf(row), false)
        val grant = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(), choice.provider,
            "synthetic-selection", "synthetic-connection", setOf(entries.single().stableId))
        var attempts = 0
        compose.setContent {
            MaterialTheme {
                WhatsUpHistoryReviewWizard(entries, { true }, { _, _, _ -> error("Not local review") }, {},
                    RemoteMessageReviewActions(
                        status = { RemoteMessageReviewStatus(choice, true, grant, true) },
                        grant = { _, _, _, _ -> error("Already granted") },
                        revoke = { error("Not revoked") },
                        review = { scope, capture, includeProtected, allowed ->
                            assertEquals(grant, scope)
                            assertTrue(!includeProtected)
                            assertTrue(allowed())
                            assertEquals(row.id, capture)
                            attempts++
                            if (attempts < 3) ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.UNAVAILABLE) else ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.SAVED)
                        },
                        plan = { scope, targets, all, includeProtected, allowed ->
                            assertEquals(grant, scope)
                            assertEquals(grant.conversationIds, targets)
                            assertTrue(all && !includeProtected && allowed())
                            HistoryReviewPlan(mapOf(row.id to if (attempts < 3) HistoryCaptureStatus.READY else HistoryCaptureStatus.SAVED))
                        }))
            }
        }
        fun reveal(tag: String): SemanticsNodeInteraction {
            compose.onNodeWithTag("whats-up-cloud-review-list").performScrollToNode(hasTestTag(tag))
            return compose.onNodeWithTag(tag).performScrollTo()
        }
        reveal("whats-up-cloud-history-consent").performClick()
        reveal("whats-up-cloud-history-start").performClick()
        repeat(2) {
            compose.onNodeWithTag("whats-up-history-modal-count").assertTextContains("0 of 1 checked", substring = true)
            compose.onNodeWithText("Unavailable · 1").assertIsDisplayed()
            compose.onNodeWithText("Resume").performClick()
        }
        compose.onNodeWithTag("whats-up-history-modal-count").assertTextContains("1 of 1 checked", substring = true)
        compose.onNodeWithText("Done").performClick()
        reveal("whats-up-cloud-history-progress").assertTextContains("1 of 1 checked", substring = true)
        compose.runOnIdle { assertEquals(3, attempts) }
    }

    @Test fun protectedRemoteHistoryRequiresSeparateConsentAndNeverQueuesExcludedRows() {
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "synthetic-selection", "synthetic-connection")
        val row = GuardianInboxRow("synthetic-protected", 10L, GuardianInboxSection.READY, 0L,
            assessment = GuardianAssessment.UPSETTING,
            conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, 0L, "person:protected-fixture"),
            captureAccount = "MAIN_WHATSAPP", partialCapture = false)
        val entries = whatsUpConversationEntries(listOf(row), false)
        val grant = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(), choice.provider,
            "synthetic-selection", "synthetic-connection", setOf(entries.single().stableId))
        var submitted = false
        val excluded = mapOf("fixture-held" to HistoryCaptureStatus.HELD,
            "fixture-concealed" to HistoryCaptureStatus.CONCEALED,
            "fixture-paused" to HistoryCaptureStatus.PAUSED,
            "fixture-partial" to HistoryCaptureStatus.PARTIAL,
            "fixture-accountless" to HistoryCaptureStatus.UNKNOWN_ACCOUNT,
            "fixture-sensitive" to HistoryCaptureStatus.SENSITIVE)
        compose.setContent {
            MaterialTheme {
                WhatsUpHistoryReviewWizard(entries, { true }, { _, _, _ -> error("Not local review") }, {},
                    RemoteMessageReviewActions(
                        status = { RemoteMessageReviewStatus(choice, true, grant, true) },
                        grant = { _, _, _, _ -> error("Already granted") },
                        revoke = { error("Not revoked") },
                        review = { scope, capture, includeProtected, allowed ->
                            assertEquals(grant, scope)
                            assertEquals(row.id, capture)
                            assertTrue(includeProtected && allowed())
                            assertTrue(!submitted)
                            submitted = true
                            ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.SAVED)
                        },
                        plan = { scope, targets, all, includeProtected, allowed ->
                            assertEquals(grant, scope)
                            assertEquals(grant.conversationIds, targets)
                            assertTrue(all && allowed())
                            HistoryReviewPlan(excluded + (row.id to when {
                                submitted -> HistoryCaptureStatus.SAVED
                                includeProtected -> HistoryCaptureStatus.READY
                                else -> HistoryCaptureStatus.PROTECTED
                            }))
                        }))
            }
        }
        fun reveal(tag: String): SemanticsNodeInteraction {
            compose.onNodeWithTag("whats-up-cloud-review-list").performScrollToNode(hasTestTag(tag))
            return compose.onNodeWithTag(tag).performScrollTo()
        }
        val protectedConsent = "whats-up-cloud-protected-history-consent"
        val historyConsent = "whats-up-cloud-history-consent"
        reveal(protectedConsent).assertIsOff()
        reveal(historyConsent).assertIsOff()
        reveal("whats-up-cloud-history-start").assertIsNotEnabled()

        // General history consent alone may not submit the protected source.
        reveal(historyConsent).assertIsEnabled().performClick()
        reveal(protectedConsent).assertIsOff()
        reveal("whats-up-cloud-history-start").assertIsNotEnabled()
        compose.runOnIdle { assertTrue(!submitted) }

        // Expanding to otherwise-hidden captures invalidates even prior history consent.
        reveal(protectedConsent).assertIsOff().performClick().assertIsOn()
        reveal(historyConsent).assertIsOff()
        reveal("whats-up-cloud-history-start").assertIsNotEnabled()
        compose.runOnIdle { assertTrue(!submitted) }

        // Removing the additional consent must also retire the exact history selection.
        reveal(historyConsent).assertIsEnabled().performClick().assertIsOn()
        reveal("whats-up-cloud-history-start").assertIsEnabled()
        reveal(protectedConsent).performClick().assertIsOff()
        reveal(historyConsent).assertIsOff()
        reveal("whats-up-cloud-history-start").assertIsNotEnabled()
        compose.runOnIdle { assertTrue(!submitted) }

        reveal(protectedConsent).performClick().assertIsOn()
        reveal(historyConsent).assertIsOff().performClick().assertIsOn()
        reveal("whats-up-cloud-history-start").assertIsEnabled().performClick()
        compose.runOnIdle { assertTrue(submitted) }
        compose.onNodeWithTag("whats-up-history-modal-count").assertTextContains("1 of 1 checked", substring = true)
        compose.onNodeWithText("Done").performClick()
        reveal("whats-up-cloud-history-progress").assertTextContains("1 of 1 checked", substring = true)
    }
    @Test fun allHistoryDrainsAcrossConversationsAndDoesNotResendAnUnconfirmedClaim() {
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "synthetic-selection", "synthetic-connection")
        val rows = (0 until 30).map { index ->
            val account = if (index < 15) "MAIN_WHATSAPP" else "DUAL_MESSENGER"
            GuardianInboxRow("synthetic-all-$index", 100L + index, GuardianInboxSection.READY, 0L,
                assessment = GuardianAssessment.LOW_RISK,
                conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, if (index < 15) 0L else 7L, "person:fixture-$account"),
                captureAccount = account, partialCapture = false)
        }
        val entries = whatsUpConversationEntries(rows, false)
        val grant = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(), choice.provider,
            "synthetic-selection", "synthetic-connection", entries.mapTo(linkedSetOf()) { it.stableId }, true)
        val attempted = linkedSetOf<String>()
        val unconfirmed = rows.first().id
        val excluded = mapOf("held-fixture" to HistoryCaptureStatus.HELD, "private-fixture" to HistoryCaptureStatus.CONCEALED)
        compose.setContent {
            MaterialTheme {
                WhatsUpHistoryReviewWizard(entries, { true }, { _, _, _ -> error("Not local review") }, {},
                    RemoteMessageReviewActions(
                        status = { RemoteMessageReviewStatus(choice, true, grant, true) },
                        grant = { _, _, _, _ -> error("Already granted") },
                        revoke = { error("Not revoked") },
                        review = { scope, capture, includeProtected, allowed ->
                            assertEquals(grant, scope)
                            assertTrue(allowed() && !includeProtected)
                            assertTrue(rows.any { it.id == capture })
                            assertTrue("No repeat charge", attempted.add(capture))
                            ScopedMessageDispatchResult(if (capture == unconfirmed) ScopedMessageDispatchOutcome.UNCONFIRMED
                                else ScopedMessageDispatchOutcome.SAVED)
                        },
                        plan = { scope, _, all, includeProtected, allowed ->
                            assertEquals(grant, scope)
                            assertTrue(all && !includeProtected && allowed())
                            HistoryReviewPlan(excluded + rows.associate { row ->
                                row.id to when {
                                    row.id !in attempted -> HistoryCaptureStatus.READY
                                    row.id == unconfirmed -> HistoryCaptureStatus.CLAIMED
                                    else -> HistoryCaptureStatus.SAVED
                                }
                            })
                        }))
            }
        }
        fun reveal(tag: String): SemanticsNodeInteraction {
            compose.onNodeWithTag("whats-up-cloud-review-list").performScrollToNode(hasTestTag(tag))
            return compose.onNodeWithTag(tag).performScrollTo()
        }
        reveal("whats-up-cloud-history-consent").performClick()
        reveal("whats-up-cloud-history-start").performClick()
        compose.onNodeWithTag("whats-up-history-modal-count").assertTextContains("30 of 30 checked", substring = true)
        compose.onNodeWithText("Unconfirmed · 1").assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()
        reveal("whats-up-cloud-history-progress").assertTextContains("30 of 30 checked", substring = true)
        compose.runOnIdle { assertEquals(rows.map { it.id }.toSet(), attempted) }
        reveal("whats-up-cloud-history-start").assertIsNotEnabled()
    }


    @Test fun individualHistoryNeverGrantsOrRevealsAndNeedsBothConsents() {
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "synthetic-selection", "synthetic-connection")
        val target = GuardianInboxRow("individual-hidden", 10L, GuardianInboxSection.READY, 0L,
            assessment = GuardianAssessment.UPSETTING,
            conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, 0L, "person:exact-review"),
            captureAccount = "MAIN_WHATSAPP", partialCapture = false)
        val held = target.copy(id = "individual-held", whatsUpHeld = true)
        val other = target.copy(id = "individual-other", captureAccount = "DUAL_MESSENGER",
            conversation = GuardianConversationKey(GUARDIAN_WHATSAPP, 7L, "person:exact-review"))
        val entries = whatsUpConversationEntries(listOf(target, held, other), false)
        val exact = entries.single { it.messages.any { row -> row.id == target.id } }.stableId
        val grant = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(), choice.provider,
            "synthetic-selection", "synthetic-connection", entries.mapTo(linkedSetOf()) { it.stableId }, true)
        val submitted = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                WhatsUpHistoryReviewWizard(entries, { true }, { _, _, _ -> error("No on-device review") }, {},
                    RemoteMessageReviewActions(
                        status = { RemoteMessageReviewStatus(choice, true, grant, true) },
                        grant = { _, _, _, _ -> error("Thread review may not grant new scope") },
                        revoke = { error("Thread review may not revoke existing scope") },
                        plan = { scope, targets, all, includeHidden, allowed ->
                            assertEquals(grant, scope)
                            assertEquals(setOf(exact), targets)
                            assertTrue(!all && allowed())
                            HistoryReviewPlan(linkedMapOf(
                                target.id to when {
                                    submitted.isNotEmpty() -> HistoryCaptureStatus.SAVED
                                    includeHidden -> HistoryCaptureStatus.READY
                                    else -> HistoryCaptureStatus.PROTECTED
                                },
                                held.id to HistoryCaptureStatus.HELD,
                                other.id to HistoryCaptureStatus.READY)) // Defensive exact filtering of an overbroad response.
                        },
                        review = { scope, capture, includeHidden, allowed ->
                            assertEquals(grant, scope)
                            assertEquals(target.id, capture)
                            assertTrue(includeHidden && allowed())
                            submitted += capture
                            ScopedMessageDispatchResult(ScopedMessageDispatchOutcome.SAVED)
                        }), exactConversation = exact)
            }
        }
        fun reveal(tag: String): SemanticsNodeInteraction {
            compose.onNodeWithTag("whats-up-cloud-review-list").performScrollToNode(hasTestTag(tag))
            return compose.onNodeWithTag(tag).performScrollTo()
        }
        compose.onNodeWithTag("whats-up-intelligence-tab-automatic").assertDoesNotExist()
        reveal("whats-up-history-exact-conversation").assertExists()
        reveal("whats-up-cloud-protected-history-consent").assertIsOff()
        reveal("whats-up-cloud-history-consent").performClick()
        reveal("whats-up-cloud-history-start").assertIsNotEnabled()
        reveal("whats-up-cloud-protected-history-consent").performClick()
        reveal("whats-up-cloud-history-consent").assertIsOff()
        reveal("whats-up-cloud-history-start").assertIsNotEnabled()
        compose.runOnIdle { assertTrue(submitted.isEmpty()) }
        reveal("whats-up-cloud-history-consent").performClick()
        reveal("whats-up-cloud-history-start").assertIsEnabled().performClick()
        compose.onNodeWithTag("whats-up-history-modal-count").assertTextContains("1 of 1 checked", substring = true)
        compose.runOnIdle { assertEquals(listOf(target.id), submitted) }
    }

}

