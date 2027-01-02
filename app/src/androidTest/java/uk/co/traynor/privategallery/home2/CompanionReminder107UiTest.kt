package uk.co.traynor.privategallery.home2

import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import uk.co.traynor.privategallery.ACTION_OPEN_TASK_REMINDER_DRAFT
import uk.co.traynor.privategallery.core.evidence.EvidenceAccess
import uk.co.traynor.privategallery.core.home2.SpaceContext
import uk.co.traynor.privategallery.core.companion.CompanionReminderPolicy
import uk.co.traynor.privategallery.core.companion.CompanionMessageReminderPolicy
import uk.co.traynor.privategallery.core.companion.CompanionReminderTransfer
import uk.co.traynor.privategallery.core.companion.CompanionMessageTarget
import uk.co.traynor.privategallery.core.guardian.*
import uk.co.traynor.privategallery.launcher.whatsUpConversationEntries
import uk.co.traynor.privategallery.core.home2.NovaCoreApp
import uk.co.traynor.privategallery.privateCoreAppEntryIntent
import uk.co.traynor.privategallery.privateTaskReminderDraftIntent

class CompanionReminder107UiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun routeCarriesNoPrivatePayload() {
        val request = privateTaskReminderDraftIntent(compose.activity)
        assertEquals(ACTION_OPEN_TASK_REMINDER_DRAFT, request.action)
        assertNull(request.extras)
        assertNull(request.data)
        assertNull(request.clipData)
        assertNull(request.selector)
        assertTrue(request.categories.isNullOrEmpty())
        assertEquals(compose.activity.packageName, request.component?.packageName)
    }

    @Test fun persistentNotificationReviewIsExactAuthenticatedTasksRouteWithoutPayload() {
        val request = NovaReminders.persistentReviewIntent(compose.activity)
        val expected = privateCoreAppEntryIntent(compose.activity, NovaCoreApp.TASKS)
        assertTrue(expected.filterEquals(request))
        assertEquals(expected.flags, request.flags)
        assertNull(request.extras)
        assertNull(request.data)
        assertNull(request.clipData)
        assertNull(request.selector)
        assertTrue(request.categories.isNullOrEmpty())
    }

    @Test fun authenticatedDraftRequiresSaveAndPersistsThroughExistingTaskStore() = verifyDraft(false)

    @Test fun companionBreadPhraseRequiresExplicitApplyAndOneDurableTask() = verifyDraft(true)

    @Test fun ownerEnteredMessageRequiresReviewApplyAndOneDurableTask() = verifyDraft(false, ownerText = true)

    @Test fun approvedIncomingTitleRequiresPrimaryApplyAndOneDurableTask() = verifyDraft(false, transferred = true)

    @Test fun capturedBreadFromMainWhatsAppRequiresExplicitApplyAndOneDurableTask115() =
        verifyDraft(false, transferred = true, capturedItem = "bread")

    @Test fun capturedMilkFromFriendsWhatsAppRequiresExplicitApplyAndOneDurableTask115() =
        verifyDraft(false, transferred = true, capturedItem = "milk")

    @Test fun capturedReminderMustRejectDifferentThreadEvenWhenBodyMatches115() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "synthetic-exact-reminder-" + UUID.randomUUID()).also { check(it.mkdir()) }
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
        }
        try { capturedSuggestion(context, "bread", rejectWrongThread = true) }
        finally { check(root.deleteRecursively()) }
    }

    @Test fun dueReminderSnoozeAndCompleteThroughActualTasksUi() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "companion-due-${UUID.randomUUID()}")
        val fixture = ReminderCertificationFixture(base, root)
        val isolated = fixture.context()
        val owner = Any()
        try {
            EvidenceAccess.primary(isolated, owner, { owner }, { true }, { ByteArray(32) { 41 } }, Any()).use { lease ->
                SpaceContext(isolated, lease).use { space ->
                    val task = NovaTask(UUID.randomUUID().toString(), "Synthetic due reminder",
                        due = LocalDate.now().minusDays(1), remindAt = LocalTime.NOON, persistentReminder = true)
                    val library = NovaTaskLibrary(space)
                    val initial = checkNotNull(library.save(library.read(), listOf(task)))
                    val equivalent = library.read()
                    assertTrue(initial !== equivalent)
                    assertEquals(initial, equivalent)
                    val state = TaskDeliverySnapshot(initial, mapOf(task.id to CompanionReminderPolicy.DeliveryState.DUE))
                    assertEquals(CompanionReminderPolicy.DeliveryState.DUE, state.statesFor(equivalent)[task.id])
                    assertTrue(state.statesFor(equivalent.copy(revision = (equivalent.revision ?: 0L) + 1L)).isEmpty())
                    compose.setContent { NovaTasksScreen(space, onBack = {}) }
                    try {
                        compose.waitUntil(10_000) {
                            compose.onAllNodesWithTag("task-reminder-snooze", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                        }
                    } catch (timeout: androidx.compose.ui.test.ComposeTimeoutException) {
                        val backend = runCatching { NovaReminders.taskDeliveryStates(space, listOf(task))[task.id] }
                            .getOrNull()
                        val hasStatus = compose.onAllNodesWithTag("task-reminder-delivery-state",
                            useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                        throw AssertionError("Expected real due reminder: backend=$backend, statusNode=$hasStatus, authority=${space.current()}", timeout)
                    }
                    compose.onNodeWithTag("task-reminder-delivery-state", useUnmergedTree = true)
                        .assertTextContains("Reminder due")
                    assertEquals(CompanionReminderPolicy.DeliveryState.DUE,
                        NovaReminders.taskDeliveryStates(space, listOf(task))[task.id])
                    val snooze = compose.onNodeWithTag("task-reminder-snooze", useUnmergedTree = true).assertIsEnabled()
                    snooze.performSemanticsAction(SemanticsActions.OnClick) { click -> assertTrue(click()) }
                    compose.waitUntil(10_000) {
                        compose.onAllNodesWithText("Reminder snoozed for 15 minutes").fetchSemanticsNodes().isNotEmpty() &&
                            compose.onAllNodesWithTag("task-reminder-snooze", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
                    }
                    assertEquals(task, library.read().tasks.single())
                    assertEquals(CompanionReminderPolicy.DeliveryState.SNOOZED,
                        NovaReminders.taskDeliveryStates(space, listOf(task))[task.id])
                    assertTrue(NovaReminders.nextScheduledAt(isolated, ZoneId.systemDefault()) != null)
                    compose.onNodeWithTag("task-completion", useUnmergedTree = true).assertIsEnabled()
                        .performSemanticsAction(SemanticsActions.OnClick) { click -> assertTrue(click()) }
                    compose.waitUntil(10_000) {
                        library.read().tasks.singleOrNull()?.completed == true &&
                            NovaReminders.nextScheduledAt(isolated, ZoneId.systemDefault()) == null
                    }
                    assertTrue(NovaReminders.taskDeliveryStates(space, library.read().tasks).isEmpty())
                    assertEquals(1, library.read().tasks.size)
                }
            }
        } finally { fixture.close() }
    }

    /**
     * Exercises the real encrypted archive and exact local review path, not a fabricated
     * message in a policy callback. Source IDs must survive archive re-open and a newer
     * unrelated message must not replace the requested source. This is intentionally the
     * owner-reviewed, offline path: it does not manufacture a connected listener or saved
     * cloud authority and is not evidence of an incoming proactive or paid-provider flow.
     */
    private fun capturedSuggestion(context: Context, item: String,
                                   rejectWrongThread: Boolean = false): CompanionMessageReminderPolicy.Suggestion {
        val now = guardianInboxClock(context)
        val days = GuardianCapture.retention(context)
        val archive = GuardianCaptureStore(context)
        val sources = listOf("MAIN_WHATSAPP", "DUAL_MESSENGER", "FACEBOOK_MESSENGER", "DEVICE_MESSAGES")
        val sourceLabels = listOf("Main WhatsApp", "Friends WhatsApp", "Messenger", "SMS")
        val bodyBySource = sources.zip(listOf(
            "Can you buy bread?", "Can you buy milk?", "Could you collect my parcel?", "Please bring the keys."
        )).toMap()
        val ids = linkedMapOf<String, String>()
        for ((index, source) in sources.withIndex()) {
            val app = when (source) {
                "FACEBOOK_MESSENGER" -> GUARDIAN_MESSENGER
                "DEVICE_MESSAGES" -> "example.approved.sms"
                else -> GUARDIAN_WHATSAPP
            }
            val event = GuardianCaptureEvent(
                if (source == "DUAL_MESSENGER") 11L else 10L, "shortcut:same-conversation", now.wall,
                listOf(GuardianCaptureEntry(now.wall - 1000L + index, "fixture-sender",
                    bodyBySource.getValue(source), displayName = "Synthetic Leo")),
                app = app, captureAccount = source)
            val inserted = archive.append(event, days, now.wall, assess = false, clock = now)
            assertTrue(inserted.allDurable)
            ids[source] = inserted.addedIds.single()
            // Exercise an explicit owner review, not an artificial saved cloud result.
            assertEquals(bodyBySource.getValue(source),
                archive.prepareInboxReview(ids.getValue(source), days, now)?.second)
            assertTrue(archive.reviewInboxMessage(ids.getValue(source), GuardianInboxAction.READY, days, now))
        }
        assertEquals(4, ids.values.toSet().size)
        val reopened = GuardianCaptureStore(context)
        val newer = reopened.append(GuardianCaptureEvent(11L, "shortcut:unrelated", now.wall,
            listOf(GuardianCaptureEntry(now.wall, "other-fixture-sender", "An unrelated newer note.",
                displayName = "Synthetic Bob")), captureAccount = "DUAL_MESSENGER"),
            days, now.wall, assess = false, clock = now)
        assertTrue(newer.allDurable)
        val threads = whatsUpConversationEntries(reopened.whatsUpRows(days, now), false)
        val sourceToThread = sources.zip(sourceLabels).associate { (source, label) ->
            val target = checkNotNull(CompanionMessageTarget.parse("What did Synthetic Leo ask me to buy on $label?"))
            val exact = companionContextTargetThreads(threads, target).single()
            val id = ids.getValue(source)
            assertEquals(source, exact.captureAccount)
            assertEquals(setOf(id), exact.sourceIds.toSet())
            assertNull(exact.preview)
            val body = reopened.whatsUpThreadBodies(setOf(id), days, now, setOf(id)) { true }
            assertEquals(mapOf(id to bodyBySource.getValue(source)), body)
            assertTrue(reopened.whatsUpThreadBodies(setOf(id), days, now, setOf(id)) { false }.isEmpty())
            // No provider/connected capture authority: body was locally reviewed, not
            // a permission to silently build an outgoing Companion cloud context.
            assertNull(reopened.companionLatestConversationContext(days, now, { false }, target, true))
            source to exact
        }
        val source = if (item == "bread") sources.first() else sources[1]
        val sourceId = ids.getValue(source)
        val thread = sourceToThread.getValue(source)
        val exactBody = bodyBySource.getValue(source)
        val wrongBody = bodyBySource.getValue(if (item == "bread") sources[1] else sources.first())
        assertNull(reopened.companionReminderSuggestion(sourceId, wrongBody, thread.stableId, days, now) { true })
        assertNull(reopened.companionReminderSuggestion(sourceId, exactBody, thread.stableId, days, now) { false })
        val exactRow = thread.messages.single()
        assertEquals(GuardianAssessment.LOW_RISK, exactRow.assessment)
        assertEquals(GuardianAssessment.LOW_RISK, exactRow.originalAssessment)
        assertEquals(GuardianAssessmentReason.ROUTINE, exactRow.assessmentReason)
        assertTrue(exactRow.companionReminderEligible())
        assertNull(reopened.companionReminderSuggestion(sourceId, exactBody, thread.stableId, days, now,
            automatic = true) { true })
        // Explicit local opening of unflagged uncertain content still does not
        // grant reminder eligibility. Keep the original conservative gate.
        val uncertainThread = sourceToThread.getValue("FACEBOOK_MESSENGER")
        val uncertainId = ids.getValue("FACEBOOK_MESSENGER")
        assertEquals(GuardianAssessment.UNCERTAIN, uncertainThread.messages.single().assessment)
        assertNull(reopened.companionReminderSuggestion(uncertainId, bodyBySource.getValue("FACEBOOK_MESSENGER"),
            uncertainThread.stableId, days, now) { true })
        val suggestion = checkNotNull(reopened.companionReminderSuggestion(sourceId, exactBody, thread.stableId, days, now) { true })
        assertEquals("buy $item", suggestion.excerpt())
        val other = sourceToThread.getValue(if (item == "bread") sources[1] else sources.first())
        if (rejectWrongThread) {
            // The selected visible thread is an independent provenance boundary, not
            // merely a concealment lookup key. A different thread must not authorize
            // a reminder even when the capture ID and raw body are otherwise genuine.
            assertNull("A receipt outside the selected thread cannot create a suggestion",
                reopened.companionReminderSuggestion(sourceId, exactBody, other.stableId, days, now) { true })
        }
        assertTrue(other.stableId in reopened.setWhatsUpConversationConcealed(other.stableId, other.sourceIds, true))
        assertNull(reopened.companionReminderSuggestion(ids.getValue(other.captureAccount!!), wrongBody,
            other.stableId, days, now) { true })
        assertTrue(context.noBackupFilesDir.walkTopDown().filter { it.isFile && it.extension == "enc" }.none { file ->
            val ciphertext = file.readBytes().decodeToString()
            bodyBySource.values.any { it in ciphertext }
        })
        return suggestion
    }

    private fun verifyDraft(quickPhrase: Boolean, ownerText: Boolean = false, transferred: Boolean = false,
                            capturedItem: String? = null) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "companion-reminder-${UUID.randomUUID()}")
        val fixture = ReminderCertificationFixture(context, root)
        val isolated = fixture.context()
        val owner = Any()
        val gate = Any()
        try {
            EvidenceAccess.primary(isolated, owner, { owner }, { true }, { ByteArray(32) { 41 } }, gate).use { lease ->
                SpaceContext(isolated, lease).use { space ->
                    val navigation = NovaTaskNavigation()
                    val date = LocalDate.now().plusDays(1)
                    val time = LocalTime.NOON
                    val ticket = if (transferred) {
                        val suggestion = if (capturedItem != null) capturedSuggestion(isolated, capturedItem)
                        else CompanionMessageReminderPolicy.suggest(
                            CompanionMessageReminderPolicy.ReviewState(true, true, true, true, false, false, false)
                        ) { "Can you buy bread?" }.orElseThrow()
                        checkNotNull(CompanionReminderTransfer.issue(suggestion, true, true, SystemClock.elapsedRealtime()))
                    } else null
                    compose.setContent {
                        if (ticket != null) TransferredCompanionReminderScreen(space, ticket, close = {}, allowed = { space.current() })
                        else NovaTasksScreen(space, onBack = {}, navigation = navigation, initialReminderDraft = true)
                    }
                    if (transferred) {
                        compose.waitUntil(10_000) {
                            compose.onAllNodesWithTag("companion-transferred-title").fetchSemanticsNodes().isNotEmpty()
                        }
                        compose.onNodeWithTag("companion-transferred-title").assertTextContains("buy ${capturedItem ?: "bread"}", substring = false)
                        compose.onNodeWithText("Save reminder").assertDoesNotExist()
                        assertTrue(NovaTaskLibrary(space).read().tasks.isEmpty())
                        compose.onNodeWithTag("companion-transferred-apply").assertIsEnabled()
                            .performSemanticsAction(SemanticsActions.OnClick) { action -> assertTrue(action()) }
                    }
                    compose.waitUntil(10_000) {
                        compose.onAllNodesWithTag("companion-reminder-draft").fetchSemanticsNodes().isNotEmpty()
                    }
                    compose.onNodeWithTag("companion-reminder-draft").assertIsDisplayed()
                    compose.onNodeWithText("Save reminder").performScrollTo().assertIsNotEnabled()
                    assertTrue(NovaTaskLibrary(space).read().tasks.isEmpty())
                    // Replace each value atomically; assert the editable value before proceeding.
                    val titleField = compose.onNodeWithText("Title")
                    val expectedTitle = if (quickPhrase || ownerText || transferred) "buy ${capturedItem ?: "bread"}" else "Synthetic reminder test"
                    val dueField = compose.onNodeWithText("Due date (YYYY-MM-DD)")
                    val timeField = compose.onNodeWithText("Reminder time (HH:MM)")
                    if (transferred) {
                        titleField.assertTextContains(expectedTitle, substring = false)
                        compose.onNodeWithTag("companion-transferred-title").assertDoesNotExist()
                        assertTrue(NovaTaskLibrary(space).read().tasks.isEmpty())
                        dueField.performScrollTo().performTextReplacement(date.toString())
                        timeField.performScrollTo().performTextReplacement(time.toString())
                    } else if (ownerText) {
                        compose.waitUntil(10_000) {
                            compose.onAllNodesWithTag("companion-owner-text-open").fetchSemanticsNodes().isNotEmpty()
                        }
                        fun click(tag: String) = compose.onNodeWithTag(tag).performScrollTo().assertIsEnabled()
                            .performSemanticsAction(SemanticsActions.OnClick) { action -> assertTrue(action()) }
                        click("companion-owner-text-open")
                        val input = compose.onNodeWithTag("companion-owner-text-input")
                        input.performScrollTo().performTextReplacement("Can you buy bread?")
                        compose.onNodeWithTag("companion-owner-text-apply").assertDoesNotExist()
                        click("companion-owner-text-review")
                        compose.onNodeWithTag("companion-owner-text-suggestion").performScrollTo()
                            .assertTextContains("Suggested title: buy bread", substring = false)
                        assertTrue(NovaTaskLibrary(space).read().tasks.isEmpty())
                        // Editing the source invalidates the previous review, even before Save.
                        input.performScrollTo().performTextReplacement("Please buy bread.")
                        compose.onNodeWithTag("companion-owner-text-apply").assertDoesNotExist()
                        click("companion-owner-text-review")
                        click("companion-owner-text-apply")
                        compose.onNodeWithTag("companion-owner-text-input").assertDoesNotExist()
                        titleField.assertTextContains(expectedTitle, substring = false)
                        assertTrue(NovaTaskLibrary(space).read().tasks.isEmpty())
                        compose.onNodeWithText("Save reminder").performScrollTo().assertIsNotEnabled()
                        dueField.performScrollTo().performTextReplacement(date.toString())
                        timeField.performScrollTo().performTextReplacement(time.toString())
                    } else if (quickPhrase) {
                        val phrase = "Remind me to buy bread tomorrow at 12:00"
                        titleField.performScrollTo().performTextReplacement(phrase)
                        titleField.assertTextContains(phrase, substring = false)
                        compose.onNodeWithTag("companion-quick-reminder-preview").performScrollTo().assertIsDisplayed()
                        assertTrue(NovaTaskLibrary(space).read().tasks.isEmpty())
                        compose.onNodeWithText("Save reminder").performScrollTo().assertIsNotEnabled()
                        val apply = compose.onNodeWithTag("companion-quick-reminder-apply").performScrollTo().assertIsEnabled()
                        apply.performSemanticsAction(SemanticsActions.OnClick) { click -> assertTrue(click()) }
                        titleField.assertTextContains(expectedTitle, substring = false)
                        assertTrue(NovaTaskLibrary(space).read().tasks.isEmpty())
                    } else {
                        titleField.performScrollTo().performTextReplacement(expectedTitle)
                        titleField.assertTextContains(expectedTitle, substring = false)
                        dueField.performScrollTo().performTextReplacement(date.toString())
                        dueField.assertTextContains(date.toString(), substring = false)
                        timeField.performScrollTo().performTextReplacement(time.toString())
                        timeField.assertTextContains(time.toString(), substring = false)
                    }
                    titleField.assertTextContains(expectedTitle, substring = false)
                    dueField.assertTextContains(date.toString(), substring = false)
                    timeField.assertTextContains(time.toString(), substring = false)
                    // Atomic SetText does not require opening or closing Android's keyboard.
                    // Deliver the explicit owner Save via the real button's semantic action,
                    // rather than relying on touch coordinates inside two nested scrollables.
                    compose.onNodeWithText("Discard unsaved changes?").assertDoesNotExist()
                    assertTrue(space.current())
                    assertTrue(NovaTaskLibrary(space).read().tasks.isEmpty())
                    val save = compose.onNodeWithText("Save reminder").assertIsEnabled()
                    save.performSemanticsAction(SemanticsActions.OnClick) { click ->
                        assertTrue("Enabled Save reminder semantic action must be handled", click())
                    }
                    val failureMessages = listOf(
                        "Tasks changed elsewhere. Return to the list and reload.",
                        "Tasks could not be saved. Encrypted storage may be full or unavailable.",
                        "Choose an unambiguous future reminder time while Nova Space is unlocked.",
                        "Discard unsaved changes?",
                    )
                    fun visibleFailure(): String? = failureMessages.firstOrNull { message ->
                        compose.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty()
                    }
                    try {
                        compose.waitUntil(10_000) {
                            !space.current() || NovaTaskLibrary(space).read().tasks.isNotEmpty() || visibleFailure() != null
                        }
                    } catch (timeout: androidx.compose.ui.test.ComposeTimeoutException) {
                        throw AssertionError(
                            "Save action handled but no durable task or failure; draft still visible=" +
                                compose.onAllNodesWithTag("companion-reminder-draft").fetchSemanticsNodes().isNotEmpty() +
                                "; saved status=" +
                                compose.onAllNodesWithText("Reminder saved", substring = true).fetchSemanticsNodes().isNotEmpty() +
                                "; current authority=" + space.current(), timeout)
                    }
                    assertTrue("Primary fixture authority must remain current after Save", space.current())
                    assertNull("The real task editor rejected Save", visibleFailure())
                    assertEquals(1, NovaTaskLibrary(space).read().tasks.size)
                    val saved = NovaTaskLibrary(space).read().tasks.single()
                    assertEquals(expectedTitle, saved.title)
                    if (ownerText || transferred) assertTrue(saved.description.isBlank())
                    assertEquals(date, saved.due)
                    assertEquals(time, saved.remindAt)
                    assertTrue(saved.persistentReminder)
                    val expected = saved.due?.atTime(time)?.atZone(ZoneId.systemDefault())?.toInstant()
                    compose.waitUntil(10_000) { NovaReminders.nextScheduledAt(isolated, ZoneId.systemDefault()) == expected }
                    assertEquals(expected, NovaReminders.nextScheduledAt(isolated, ZoneId.systemDefault()))
                    val library = NovaTaskLibrary(space)
                    compose.waitUntil(10_000) {
                        compose.onAllNodesWithTag("task-completion", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    val complete = compose.onNodeWithTag("task-completion", useUnmergedTree = true).assertIsEnabled()
                    complete.performSemanticsAction(SemanticsActions.OnClick) { click -> assertTrue(click()) }
                    compose.waitUntil(10_000) {
                        library.read().tasks.singleOrNull()?.completed == true &&
                            NovaReminders.nextScheduledAt(isolated, ZoneId.systemDefault()) == null
                    }
                    assertTrue(library.read().tasks.single().completed)
                    assertEquals(1, library.read().tasks.size)
                    assertNull(NovaReminders.nextScheduledAt(isolated, ZoneId.systemDefault()))
                }
            }
        } finally { fixture.close() }
    }
}
