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
}
