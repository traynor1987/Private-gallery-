package uk.co.traynor.privategallery.core.guardian

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.core.brain.*
import uk.co.traynor.privategallery.core.companion.CompanionIncomingAnalysis
import uk.co.traynor.privategallery.core.companion.CompanionWarningReviewPolicy
import uk.co.traynor.privategallery.core.sanctuary.*
import uk.co.traynor.privategallery.launcher.ConversationEvidenceKind
import uk.co.traynor.privategallery.launcher.concern

/** Synthetic encrypted archive and ledger; no configured provider, account or real requests.
 * The private codec is accessed only by instrumentation (no runtime bypass or plaintext fixture).
 */
@RunWith(AndroidJUnit4::class)
class GuardianDurableAnalysis111Test {
    private fun GuardianCaptureStore.callStore(name: String, vararg args: Any): Any? {
        val method = GuardianCaptureStore::class.java.declaredMethods.single {
            it.name == name && it.parameterCount == args.size
        }
        method.isAccessible = true
        return method.invoke(this, *args)
    }

    private fun withIsolatedArchive(block: (Context, File) -> Unit) {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "synthetic-build111-" + UUID.randomUUID())
        check(root.mkdir())
        val isolated = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
        }
        try { block(isolated, root) }
        finally { check(root.deleteRecursively()) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun encode(archive: GuardianCaptureStore, ledger: AutomaticMessageAnalysisLedger, now: Long) =
        archive.callStore("encodeAnalysisLedger", ledger, now, "synthetic-manual", emptyList<Any>()) as List<JSONObject>

    private fun ledgerStore(context: Context) =
        GuardianCaptureStore(context).callStore("messageAnalysisArchive") as GuardianCaptureStore
    private fun readLedger(context: Context) =
        ledgerStore(context).callStore("decodeAnalysisLedger") as AutomaticMessageAnalysisLedger
    private fun writeLedger(context: Context, rows: List<JSONObject>) {
        val allowed: () -> Boolean = { true }
        assertEquals(true, ledgerStore(context).callStore("writeAnalysisLedgerGuarded", rows, allowed))
    }

    @Test fun oldConsentDoesNotExpandAndExplicitNewScopePreservesEveryEncryptedReceipt() =
        withIsolatedArchive { ctx, _ ->
            val scope = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(),
                AssistantProvider.OPENAI_GATEWAY, "selected", "connected", setOf("ordinary-conversation"))
            val spent = AutomaticMessageReceipt(scope.id, setOf("a".repeat(64)), UUID.randomUUID().toString(), 333L)
            val previous = AutomaticMessageAnalysisLedger(scope, listOf(spent))
            val old = encode(ledgerStore(ctx), previous, 1000L)
            assertFalse(old.first().getJSONObject("scope").has("unflaggedLowContextConsentScopeV1"))
            writeLedger(ctx, old)
            assertEquals(previous, readLedger(ctx))
            assertFalse(readLedger(ctx).scope!!.includeUnflaggedLowContext)
            // Only an exact fresh grant UUID expands the source scope; malformed/old markers do not.
            for (marker in listOf<Any>(true, "different", JSONObject.NULL, UUID.randomUUID().toString())) {
                val invalid = encode(ledgerStore(ctx), previous, 1000L)
                invalid.first().getJSONObject("scope").put("unflaggedLowContextConsentScopeV1", marker)
                writeLedger(ctx, invalid)
                assertEquals(previous, readLedger(ctx))
            }
            val fresh = scope.copy(id = UUID.randomUUID().toString(), includeUnflaggedLowContext = true)
            val expanded = checkNotNull(readLedger(ctx).grant(fresh, 2000L))
            writeLedger(ctx, encode(ledgerStore(ctx), expanded, 2000L))
            assertEquals(fresh, readLedger(ctx).scope)
            assertEquals(listOf(spent), readLedger(ctx).receipts)
            assertNull(readLedger(ctx).claim(fresh, AssistantProviderChoice(fresh.provider, "selected", "connected"),
                "ordinary-conversation", spent.sourceKeys, UUID.randomUUID().toString(), 333, 2001L))
            assertTrue(GuardianCaptureStore(ctx).revokeMessageAnalysisScope())
            assertEquals(AutomaticMessageAnalysisLedger(receipts = listOf(spent)), readLedger(ctx))
        }

    @Test fun exactDurableAdvisoryCanFinalizeInterruptedReceiptAfterReopenWithoutSendingAgain() =
        withIsolatedArchive { ctx, root ->
            val now = guardianInboxClock(ctx)
            val store = GuardianCaptureStore(ctx)
            val days = GuardianCapture.retention(ctx)
            val captured = store.append(GuardianCaptureEvent(0L, "shortcut:synthetic-untrusted",
                now.wall, listOf(GuardianCaptureEntry(now.wall, "untrusted", "Could you buy bread tomorrow?")),
                captureAccount = "MAIN_WHATSAPP"), days, now.wall, assess = false, clock = now)
            assertTrue(captured.allDurable)
            val row = store.whatsUpRows(days, now).single()
            val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "selected", "connected")
            val scope = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(),
                choice.provider, "selected", "connected", setOf("ordinary-conversation"), includeUnflaggedLowContext = true)
            val keys = setOf(row.id) + listOfNotNull(row.whatsUpRepost)
            val requestId = UUID.randomUUID().toString()
            val receipt = AutomaticMessageReceipt(scope.id, keys, requestId, 350L)
            val unknown = AutomaticMessageReceipt(scope.id, setOf("b".repeat(64)), UUID.randomUUID().toString(), 700L)
            val initial = AutomaticMessageAnalysisLedger(scope, listOf(receipt, unknown))
            writeLedger(ctx, encode(ledgerStore(ctx), initial, now.wall))
            // Same verified protocol reply parser used by the production client. No transport.
            val response = JSONObject("""{"status":"authenticated","model":"gpt-5-mini","analysis_enabled":true,
              "message_analysis_enabled":true,"message_analysis_protocol":1,"source":"message_prediction",
              "provider_billing_verified":false,"usage_cost_micro_usd":0,
              "budget":{"funded_allowance_micro_usd":99000000,"configured_spending_limit_micro_usd":99000000,
              "configured_ceiling_micro_usd":99000000,"remaining_micro_usd":98999650,"request_reservation_micro_usd":350,
              "monthly_spending_limit_micro_usd":99000000,"monthly_exposure_micro_usd":350,
              "monthly_remaining_micro_usd":98999650,"usage_reported_cost_micro_usd":0,
              "approved_requests_remaining":null,"expired":false,"paid_requests_halted":false},
              "analysis":{"assessment":"LOW_RISK","patterns":[],"uncertainty":"LOW","summary":"Ordinary shopping request.","intents":["SHOPPING","REMINDER"]}}""")
                .put("scope_id", scope.id).put("request_id", requestId)
            val reply = AutomaticMessageAnalysisPolicy.response(response, scope, requestId)

            @Suppress("UNCHECKED_CAST")
            val stored = store.callStore("read") as List<JSONObject>
            stored.single().put("messageAnalysisV1", JSONObject().put("scopeId", scope.id).put("requestId", requestId)
                .put("provider", choice.provider.name).put("selectionRevision", choice.selectionRevision)
                .put("connectionRevision", choice.connectionRevision).put("at", now.wall)
                .put("ownerHistoryProtected", false).put("lesson", reply.lesson.json())
                .put("intents", JSONArray(reply.intents.sorted())))
            val allowed: () -> Boolean = { true }
            val denied: () -> Boolean = { false }
            // Simulate power/process loss after genuine encrypted result storage but before
            // the separate claim ledger header is finalized.
            assertEquals(true, store.callStore("writeAdaptiveGuarded", stored, allowed))
            assertTrue(root.listFiles().orEmpty().any { it.isFile && it.extension == "enc" })
            val raw = root.walkTopDown().filter { it.isFile && it.extension == "enc" }.toList()
            assertTrue(raw.none { it.readBytes().decodeToString().contains("Ordinary shopping request.") })
            val reopened = GuardianCaptureStore(ctx)
            val claim = readLedger(ctx).receipts.first()
            assertFalse(claim.completed)
            @Suppress("UNCHECKED_CAST")
            val record = (reopened.callStore("read") as List<JSONObject>).single()
            val verified = reopened.callStore("verifiedUnsettledMessageAdvisory", row, record, claim, choice)
                as ScopedMessageAdvisory
            assertEquals(reply.intents, verified.intents)
            assertNull(reopened.callStore("verifiedUnsettledMessageAdvisory", row, record,
                claim.copy(requestId = UUID.randomUUID().toString()), choice))
            assertNull(reopened.callStore("verifiedUnsettledMessageAdvisory", row, record, unknown, choice))
            assertNull(reopened.callStore("verifiedUnsettledMessageAdvisory", row, record, claim,
                choice.copy(connectionRevision = "different")))
            val archive = ledgerStore(ctx)
            assertEquals(false, reopened.callStore("finalizeDurableMessageResults", archive, initial, setOf(requestId), denied))
            assertEquals(initial, readLedger(ctx))
            assertEquals(true, reopened.callStore("finalizeDurableMessageResults", archive, initial, setOf(requestId), allowed))
            val settled = readLedger(ctx)
            assertEquals(receipt.copy(completed = true), settled.receipts.first())
            assertEquals(unknown, settled.receipts.last()) // never clear unknown reservations
            assertEquals(scope, settled.scope)
            assertNull(settled.claim(scope, choice, "ordinary-conversation", keys, UUID.randomUUID().toString(), 350, now.wall))
            val persisted = GuardianCaptureStore(ctx).callStore("verifiedMessageAdvisory", row, record,
                settled.receipts.first(), choice) as ScopedMessageAdvisory
            assertEquals(reply.intents, persisted.intents)
            assertEquals(reply.lesson, persisted.lesson)
        }

    /** File-backed Android controller acceptance, not a claim of live Primary authentication.
     * The disposable archive uses the real encrypted capture/result/receipt codecs. The
     * isolated SanctuaryStore makes no global DND, listener, credential or provider changes.
     * The production handoff is explicitly tested to fail closed without its owner grant. */
    @Test fun verifiedWarningSupportsOnlyReviewedShortCooldownAndFailsClosedOnRevocation() =
        withIsolatedArchive { ctx, root ->
            val now = guardianInboxClock(ctx)
            val archive = GuardianCaptureStore(ctx)
            val days = GuardianCapture.retention(ctx)
            assertTrue(archive.append(GuardianCaptureEvent(0L, "shortcut:synthetic-warning",
                now.wall, listOf(GuardianCaptureEntry(now.wall, "synthetic-untrusted", "Synthetic review case")),
                captureAccount = "MAIN_WHATSAPP"), days, now.wall, assess = false, clock = now).allDurable)
            val row = archive.whatsUpRows(days, now).single()
            val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "selected", "connected")
            val scope = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(),
                choice.provider, "selected", "connected", setOf("ordinary-conversation"), includeUnflaggedLowContext = true)
            val receipt = AutomaticMessageReceipt(scope.id, setOf(row.id) + listOfNotNull(row.whatsUpRepost),
                UUID.randomUUID().toString(), 350L).copy(completed = true)
            val ledger = AutomaticMessageAnalysisLedger(scope, listOf(receipt))
            writeLedger(ctx, encode(ledgerStore(ctx), ledger, now.wall))
            val lesson = CloudLesson("UPSETTING", listOf("INSULT"), "LOW", "Synthetic warning assessment", 0L)
            @Suppress("UNCHECKED_CAST")
            val stored = archive.callStore("read") as List<JSONObject>
            stored.single().put("messageAnalysisV1", JSONObject().put("scopeId", scope.id)
                .put("requestId", receipt.requestId).put("provider", choice.provider.name)
                .put("selectionRevision", choice.selectionRevision).put("connectionRevision", choice.connectionRevision)
                .put("at", now.wall).put("ownerHistoryProtected", false).put("lesson", lesson.json())
                .put("intents", JSONArray()))
            val allowed: () -> Boolean = { true }
            assertEquals(true, archive.callStore("writeAdaptiveGuarded", stored, allowed))
            val reopened = GuardianCaptureStore(ctx)
            @Suppress("UNCHECKED_CAST")
            val persisted = (reopened.callStore("read") as List<JSONObject>).single()
            val verified = reopened.callStore("verifiedMessageAdvisory", row, persisted, readLedger(ctx).receipts.single(), choice)
                as ScopedMessageAdvisory
            assertEquals(lesson, verified.lesson)
            assertEquals(ConversationEvidenceKind.HARMFUL, verified.concern())
            assertEquals(emptySet<String>(), verified.intents)
            assertNull(reopened.callStore("verifiedMessageAdvisory", row, persisted,
                receipt.copy(requestId = UUID.randomUUID().toString()), choice))
            assertNull(reopened.callStore("verifiedMessageAdvisory", row, persisted,
                receipt.copy(completed = false), choice))
            assertFalse(root.walkTopDown().filter { it.isFile && it.extension == "enc" }.any {
                it.readBytes().decodeToString().contains("Synthetic warning assessment")
            })

            val file = File(root, "synthetic-cooldown.json")
            var time = SanctuaryTime(now.wall, 60_000L, 1)
            // The production file persistence is private; instrument its real constructor
            // without widening runtime API or binding a synthetic context to the singleton.
            fun openCooldown(): SanctuaryStore {
                val ctor = Class.forName("uk.co.traynor.privategallery.core.sanctuary.FileSanctuaryPersistence")
                    .getDeclaredConstructor(File::class.java).apply { isAccessible = true }
                return SanctuaryStore(ctor.newInstance(file) as SanctuaryPersistence) { time }
            }
            val cooldown = openCooldown()
            val preset = cooldown.preset(SanctuaryMode.SELF_CARE).copy(
                enableDnd = true, enableGuardian = true, offerPinning = true)
            assertTrue(cooldown.savePreset(SanctuaryMode.SELF_CARE, preset))
            val shown = cooldown.guardianSanctuaryReview()
            // The actual entry point must reject revoked authentication without mutating
            // the global store, even when an exact encrypted assessment exists.
            assertFalse(reopened.startCompanionReviewedCooldown(row.id, days, shown, 5) { false })
            assertFalse(reopened.startCompanionReviewedCooldown(row.id, days, shown, 15) { false })
            var ownerConfirmed = false
            var feedback: NovaInsightFeedback? = null
            fun warningStillApproved() = ownerConfirmed && CompanionWarningReviewPolicy.attention(
                CompanionIncomingAnalysis.HARMFUL, feedback).warning
            assertFalse(cooldown.startCompanionCooldownReviewed(shown, 5, ::warningStillApproved))
            ownerConfirmed = true
            assertFalse(cooldown.startCompanionCooldownReviewed(shown, 60, ::warningStillApproved))
            feedback = NovaInsightFeedback.FRIENDLY_BANTER
            assertFalse(cooldown.startCompanionCooldownReviewed(shown, 5, ::warningStillApproved))
            feedback = NovaInsightFeedback.INCORRECT
            assertFalse(cooldown.startCompanionCooldownReviewed(shown, 15, ::warningStillApproved))
            feedback = null
            assertTrue(cooldown.savePreset(SanctuaryMode.SELF_CARE, preset.copy(minutes = preset.minutes + 1)))
            assertFalse(cooldown.startCompanionCooldownReviewed(shown, 5, ::warningStillApproved))
            val updated = cooldown.guardianSanctuaryReview()
            assertTrue(cooldown.startCompanionCooldownReviewed(updated, 5, ::warningStillApproved))
            val active = checkNotNull(cooldown.current.value)
            assertEquals(5 * 60_000L, active.expiresAt - active.startedAt)
            assertEquals(updated.preset.androidApps, active.androidApps)
            assertEquals(updated.preset.novaApps, active.novaApps)
            assertFalse(active.enableDnd)
            assertFalse(active.enableGuardian)
            assertFalse(active.offerPinning)
            assertNull(active.adaptiveReason)
            assertEquals(active, openCooldown().refresh())
            assertFalse(cooldown.startCompanionCooldownReviewed(updated, 15, ::warningStillApproved))
            time = time.copy(wall = time.wall + 5 * 60_000L, elapsed = time.elapsed + 5 * 60_000L)
            assertNull(cooldown.refresh())
            assertEquals(SanctuaryOutcome.EXPIRED, cooldown.history().last().outcome)
            ownerConfirmed = false
            assertFalse(cooldown.startCompanionCooldownReviewed(updated, 15, ::warningStillApproved))
            ownerConfirmed = true
            assertTrue(cooldown.startCompanionCooldownReviewed(updated, 15, ::warningStillApproved))
            val longer = checkNotNull(cooldown.refresh())
            assertEquals(15 * 60_000L, longer.expiresAt - longer.startedAt)
            assertFalse(longer.enableDnd)
            assertFalse(cooldown.end("wrong", longer.id))
            assertTrue(cooldown.end(SanctuaryStore.END_PHRASE, longer.id))
            assertNull(openCooldown().refresh())
            assertEquals(ledger, readLedger(ctx))
            assertEquals(lesson, verified.lesson)
        }

    /** Real encrypted queue/receipt codec across new store instances; no account, provider or network.
     * A denied commit leaves pending opportunities and retained receipts intact. Revocation clears
     * opportunities but never erases a settled/uncertain charge reservation. */
    @Test fun deferredIncomingQueueReopensWithoutDroppingWorkOrRepeatingReservedSources() =
        withIsolatedArchive { ctx, root ->
            val grant = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(),
                AssistantProvider.OPENAI_GATEWAY, "selected", "connected",
                setOf("main-fictional", "friends-fictional", "sms-fictional", "messenger-fictional"),
                includeUnflaggedLowContext = true)
            val choice = AssistantProviderChoice(grant.provider, "selected", "connected")
            val main = DeferredIncomingMessage("main-fictional", "a".repeat(64), 7)
            val friends = DeferredIncomingMessage("friends-fictional", "b".repeat(64), 7)
            val sms = DeferredIncomingMessage("sms-fictional", "c".repeat(64), 7)
            val messenger = DeferredIncomingMessage("messenger-fictional", "d".repeat(64), 7)
            val pending = listOf(main, friends, sms, messenger)
            val requestId = UUID.randomUUID().toString()
            val reserved = AutomaticMessageReceipt(grant.id, setOf(main.captureId), requestId, 350L)
            val initial = AutomaticMessageAnalysisLedger(grant, listOf(reserved))
            @Suppress("UNCHECKED_CAST")
            fun encoded(ledger: AutomaticMessageAnalysisLedger, work: List<DeferredIncomingMessage>) =
                ledgerStore(ctx).callStore("encodeAnalysisLedger", ledger, 1000L, "synthetic-manual", work) as List<JSONObject>
            @Suppress("UNCHECKED_CAST")
            fun reopenedPending() = ledgerStore(ctx).callStore("deferredIncomingMessages") as List<DeferredIncomingMessage>

            writeLedger(ctx, encoded(initial, pending))
            assertEquals(initial, readLedger(ctx))
            assertEquals(pending, reopenedPending())
            val encrypted = root.walkTopDown().filter { it.isFile && it.extension == "enc" }.toList()
            assertTrue(encrypted.isNotEmpty())
            assertTrue(encrypted.none { f -> pending.any { f.readBytes().decodeToString().contains(it.conversationId) } })
            assertEquals(pending, extendDeferredIncomingMessages(reopenedPending(), listOf(friends, sms), Int.MAX_VALUE))
            assertNull(readLedger(ctx).claim(grant, choice, main.conversationId, setOf(main.captureId),
                UUID.randomUUID().toString(), 350L, 2000L))
            val denied: () -> Boolean = { false }
            assertEquals(false, ledgerStore(ctx).callStore("writeAnalysisLedgerGuarded",
                encoded(initial, pending.drop(1)), denied))
            assertEquals(pending, reopenedPending())
            assertEquals(initial, readLedger(ctx))
            // A fresh exact scope is required for a previously revoked grant; prior charges survive.
            assertTrue(GuardianCaptureStore(ctx).revokeMessageAnalysisScope())
            assertEquals(emptyList<DeferredIncomingMessage>(), reopenedPending())
            assertEquals(AutomaticMessageAnalysisLedger(receipts = listOf(reserved)), readLedger(ctx))
        }
}
