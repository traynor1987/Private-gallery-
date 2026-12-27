package uk.co.traynor.privategallery.core.guardian

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisLedger
import uk.co.traynor.privategallery.core.brain.AutomaticMessageAnalysisScope
import uk.co.traynor.privategallery.core.brain.AutomaticMessageReceipt

/** Exercise the encrypted store in a disposable directory. Never configure a provider or dispatch.
 * Private codec access stays in instrumentation so the app has no import/consent override. */
@RunWith(AndroidJUnit4::class)
class GuardianContextConsent110Test {
    private fun GuardianCaptureStore.callStore(name: String, vararg args: Any): Any? {
        val method = GuardianCaptureStore::class.java.declaredMethods.single {
            it.name == name && it.parameterCount == args.size
        }
        method.isAccessible = true
        return method.invoke(this, *args)
    }

    @Test fun legacyGrantsCannotSendContextAndEncryptedReceiptsSurviveReconsent() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "synthetic-consent-" + UUID.randomUUID())
        check(root.mkdir())
        val isolated = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
        }
        fun archive() = GuardianCaptureStore(isolated).callStore("messageAnalysisArchive") as GuardianCaptureStore
        fun reopen() = archive().callStore("decodeAnalysisLedger") as AutomaticMessageAnalysisLedger
        val granted = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(),
            AssistantProvider.OPENAI_GATEWAY, "synthetic-selection", "synthetic-connection", setOf("thread"))
        val receipts = listOf(false, true).mapIndexed { index, completed ->
            AutomaticMessageReceipt(granted.id, setOf((index + 1).toString().repeat(64)),
                UUID.randomUUID().toString(), 100L, completed)
        }
        @Suppress("UNCHECKED_CAST")
        fun rows(ledger: AutomaticMessageAnalysisLedger) = archive().callStore(
            "encodeAnalysisLedger", ledger, 1000L, "synthetic", emptyList<Any>()) as List<JSONObject>
        val permit: () -> Boolean = { true }
        fun save(values: List<JSONObject>) {
            assertEquals(true, archive().callStore("writeAnalysisLedgerGuarded", values, permit))
        }
        try {
            val previous = AutomaticMessageAnalysisLedger(granted, receipts)
            val legacy = rows(previous)
            legacy.first().getJSONObject("scope").remove("contextConsentScopeV1")
            archive().callStore("write", legacy)
            assertTrue(File(root, "nova-message-analysis-ledger-v1.enc").isFile)
            val inactive = AutomaticMessageAnalysisLedger(receipts = receipts)
            assertEquals(inactive, reopen())
            // The same old grant in a paged v2 archive must remain inactive, including on rewrites.
            save(legacy)
            assertEquals(inactive, reopen())
            save(rows(reopen()))
            assertEquals(inactive, reopen())
            for (marker in listOf<Any>(JSONObject.NULL, true, 1, "", UUID.randomUUID().toString())) {
                val invalid = rows(previous)
                invalid.first().getJSONObject("scope").put("contextConsentScopeV1", marker)
                save(invalid)
                assertEquals(inactive, reopen())
            }
            assertNull(reopen().grant(granted, 2000L))
            val fresh = granted.copy(id = UUID.randomUUID().toString(), allConversations = true)
            val renewed = checkNotNull(reopen().grant(fresh, 2000L))
            save(rows(renewed))
            assertEquals(fresh, reopen().scope)
            assertEquals(receipts, reopen().receipts)
            assertTrue(GuardianCaptureStore(isolated).revokeMessageAnalysisScope())
            assertEquals(inactive, reopen())
        } finally {
            check(root.deleteRecursively())
        }
    }
}
