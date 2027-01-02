package uk.co.traynor.privategallery.core.companion

import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.Process
import android.os.UserManager
import android.provider.Telephony
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.BuildConfig
import uk.co.traynor.privategallery.core.brain.*
import uk.co.traynor.privategallery.core.guardian.*
import uk.co.traynor.privategallery.intelligence.*
import uk.co.traynor.privategallery.launcher.whatsUpConversationEntries

/** Connected/no-egress disposable emulator only. A distinct fixture APK is the
 * actual Android SMS role holder and posts fictional MessagingStyle notifications.
 * Real listener, source enrollment, encrypted archive, explicit history grant and
 * dispatcher create the advisory. Only provider HTTP I/O is replaced.
 * This tests one SMS source, not carrier SMS or four-source device acceptance. */
@RunWith(AndroidJUnit4::class)
class CompanionCapturedConnectedPositive115AndroidTest {
    private val fixturePackage = "uk.co.traynor.nova.fixture.sms"
    private val early = "Please get fruit for our fictional picnic."
    private val latest = "Could you buy the fictional teal apples?"
    private val unrelated = "Unrelated fictional purple notebook."
    private val query = "What did Synthetic Leo ask me to buy on SMS?"
    private val answer = "Synthetic provider answer: teal apples."
    private val followUp = "What did they say earlier?"
    private fun ready() = JSONObject("""{"status":"authenticated","model":"gpt-5-mini",
      "analysis_enabled":true,"assistant_available":true,"assistant_budget_only":true,
      "assistant_context_max_chars":4096,"message_analysis_enabled":true,
      "message_analysis_budget_only":true,"message_analysis_protocol":1,"message_analysis_context_max":3,
      "cloud_teacher":{"manual_only":true,"automatic_uploads":false,"automatic_analysis_enabled":false},
      "budget":{"funded_allowance_micro_usd":99000000,"configured_spending_limit_micro_usd":99000000,
      "configured_ceiling_micro_usd":99000000,"remaining_micro_usd":99000000,"request_reservation_micro_usd":102000,
      "monthly_spending_limit_micro_usd":99000000,"monthly_exposure_micro_usd":0,"monthly_remaining_micro_usd":99000000,
      "usage_reported_cost_micro_usd":0,"approved_requests_remaining":null,"expired":false,"paid_requests_halted":false}}""")
    private fun JSONObject.http() = BrainResponse(200, toString().encodeToByteArray())
    private fun health() = JSONObject().put("status", "ok").put("service", "nova-openai-gateway").http()
    private suspend fun <T : Any> await(check: () -> T?): T = withTimeout(20_000L) {
        var value: T? = null
        while (value == null) {
            value = withContext(Dispatchers.IO) { check() }
            if (value == null) delay(80L)
        }
        checkNotNull(value)
    }

    @Test fun realSmsReviewApprovalExactFollowUpAndRevocationReachOnlyRecordingWire() = runBlocking {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val app = instrument.targetContext.applicationContext
        // Fail before modifying data unless launched in the separate isolated lane.
        assertEquals("1", InstrumentationRegistry.getArguments().getString("novaos115ConnectedDenyEgress"))
        assertTrue(BuildConfig.DEBUG && !BuildConfig.NOVAOS_TEST_EDITION && BuildConfig.NOVAOS_SOURCE_BUILD == 114)
        assertTrue(Build.HARDWARE in setOf("ranchu", "goldfish"))
        val network = checkNotNull(app.getSystemService(ConnectivityManager::class.java))
        assertNotNull("Real connected Android network required", network.activeNetwork)
        assertEquals(fixturePackage, Telephony.Sms.getDefaultSmsPackage(app))
        assertEquals(PackageManager.PERMISSION_DENIED,
            app.packageManager.checkPermission(android.Manifest.permission.INTERNET, fixturePackage))
        val serial = checkNotNull(app.getSystemService(UserManager::class.java))
            .getSerialNumberForUser(Process.myUserHandle())
        assertTrue(serial >= 0)
        await { true.takeIf { GuardianNotificationListener.hasConnectedAccess(app) } }
        assertFalse("Must be a fresh disposable installation", GuardianCapture.isEnabled(app))
        val store = GuardianCaptureStore(app)
        val days = GuardianCapture.retention(app)
        fun clock() = guardianInboxClock(app)
        fun rows() = store.whatsUpRows(days, clock())
        assertTrue(rows().isEmpty())
        assertNull(store.readMessageAnalysisScope())
        val selection = AssistantProviderSelection(app)
        assertTrue(selection.select(AssistantProvider.OPENAI_GATEWAY))
        val config = NovaBrainConfiguration("https://nova-positive-fixture.invalid", "fictional-no-network-token-".repeat(2))
        NovaBrainConnectionStore(app, AssistantProvider.OPENAI_GATEWAY).save(config)
        val choice = selection.choice()
        assertTrue(choice.manualAccess.allowsReview())
        val attached = AtomicBoolean(true)
        fun authority() = attached.get() && companionChatAuthority(app) &&
            GuardianMessageAnalysisScheduler.allowed(app) &&
            GuardianMessageAnalysisScheduler.currentConnection(app) == (config to choice) && network.activeNetwork != null
        fun publish(stage: String) {
            check(stage in setOf("leo", "bob"))
            val command = "am broadcast --user current --include-stopped-packages -n $fixturePackage/.FixturePostReceiver " +
                "-a $fixturePackage.POST --es stage $stage"
            val result = android.os.ParcelFileDescriptor.AutoCloseInputStream(instrument.uiAutomation.executeShellCommand(command))
                .bufferedReader().use { it.readText() }
            assertTrue("Fixture notification command failed", result.contains("Broadcast completed: result=-1"))
        }
        val analysisPosts = CopyOnWriteArrayList<String>()
        val assistantPosts = CopyOnWriteArrayList<Pair<String, String>>()
        val delayed = AtomicBoolean(false)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val returned = CountDownLatch(1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        var controller: CompanionChat? = null
        try {
            GuardianCapture.setEnabled(app, true, includeMain = false)
            await { true.takeIf { GuardianCapture.isEnabled(app) && !GuardianCapture.state.value.busy } }
            GuardianCapture.setServiceCapture(app, GuardianNotificationSource.PHONE_MESSAGES, true) {
                attached.get() && companionChatAuthority(app)
            }
            await { GuardianCapture.messageContextPolicy(app)?.takeIf { it.sources == listOf("DEVICE_MESSAGES") } }
            assertTrue(authority())
            publish("leo")
            val leo = await {
                rows().filter { it.senderName == "Synthetic Leo" }
                    .takeIf { it.size == 2 && it.all { row -> row.assessment != null && row.partialCapture == false } }
                    ?.sortedBy { it.time }
            }
            assertEquals(2, rows().size)
            assertTrue(leo.all { it.captureAccount == "DEVICE_MESSAGES" && it.conversation?.app == fixturePackage &&
                it.conversation?.profile == serial })
            assertEquals(1, leo.map { it.conversation }.distinct().size)
            val receipts = leo.map { it.id }
            for ((row, text) in leo.zip(listOf(early, latest))) {
                assertEquals(text, store.prepareInboxReview(row.id, days, clock())?.second)
                assertTrue(store.reviewInboxMessage(row.id, GuardianInboxAction.READY, days, clock()))
            }
            // Actual owner history scope rather than automatic future dispatch.
            // Every publication predates the grant; Bob arrives only after revoke.
            assertNull(store.readMessageAnalysisScope())
            val thread = whatsUpConversationEntries(rows(), false).single()
            assertEquals(receipts.toSet(), thread.sourceIds)
            val grant = AutomaticMessageAnalysisScope.persistent(UUID.randomUUID().toString(), choice.provider,
                checkNotNull(choice.selectionRevision), checkNotNull(choice.connectionRevision), setOf(thread.stableId))
            delay(20L)
            val grantTime = clock().wall
            assertTrue(leo.all { it.time < grantTime && it.arrivedAt < grantTime })
            assertTrue(store.grantMessageAnalysisScope(grant, grantTime, ::authority))
            val analysisWire = AutomaticMessageAnalysisTransport { endpoint, token, bytes, beforeBody ->
                assertEquals(config.origin, endpoint.scheme + "://" + endpoint.host)
                when (endpoint.path) {
                    "/health" -> { assertNull(token); assertNull(bytes); health() }
                    "/messages/status" -> { assertEquals(config.token, token); assertNull(bytes); ready().http() }
                    "/messages/analyze" -> {
                        assertEquals(config.token, token)
                        beforeBody()
                        val body = JSONObject(checkNotNull(bytes).decodeToString())
                        val text = body.getString("message")
                        assertTrue(text in listOf(early, latest))
                        assertEquals(grant.id, body.getString("scope_id"))
                        assertTrue(body.getBoolean("consent"))
                        analysisPosts += text
                        ready().put("source", "message_prediction").put("scope_id", grant.id)
                            .put("request_id", body.getString("request_id")).put("provider_billing_verified", false)
                            .put("usage_cost_micro_usd", 0)
                            .put("analysis", JSONObject("""{"assessment":"LOW_RISK","patterns":[],"uncertainty":"LOW",
                              "summary":"Ordinary fictional shopping request.","intents":["SHOPPING"]}""")).http()
                    }
                    else -> error("Unexpected analysis route")
                }
            }
            val dispatcher = GuardianMessageAnalysisDispatcher(store, AutomaticMessageAnalysisClient(analysisWire))
            try {
                for (id in receipts) {
                    val candidate = store.messageAnalysisCandidates(grant, choice, setOf(id), days, clock(), ::authority,
                        incomingOnly = false, ownerHistoryProtected = false).single()
                    val result = dispatcher.dispatchDetailed(grant, candidate.conversationId, candidate.captureId, days,
                        ::clock, ::authority, { GuardianMessageAnalysisScheduler.currentConnection(app) },
                        ownerHistoryProtected = false, automaticFutureOnly = false)
                    assertEquals(result.explanation, ScopedMessageDispatchOutcome.SAVED, result.outcome)
                }
            } finally {
                assertTrue(store.revokeMessageAnalysisScope())
            }
            assertNull(store.readMessageAnalysisScope())
            assertEquals(listOf(early, latest), analysisPosts.toList())
            assertEquals(receipts.toSet(), store.messageAnalysisAdvisories(receipts.toSet(), days, clock(), ::authority).keys)
            val ciphertext = File(app.noBackupFilesDir, GuardianCaptureStore.ARCHIVE_NAME).readBytes().decodeToString()
            assertFalse(ciphertext.contains(early) || ciphertext.contains(latest))
            val assistantWire = object : IntelligenceRequestTransport {
                override fun get(configuration: NovaBrainConfiguration): BrainResponse {
                    assertEquals(config, configuration); return ready().http()
                }
                override fun gatewayHealth(origin: String): BrainResponse {
                    assertEquals(config.origin, origin); return health()
                }
                override fun post(configuration: NovaBrainConfiguration, payload: ByteArray, assertMaySend: () -> Unit): BrainResponse {
                    assertEquals(config, configuration)
                    assertMaySend()
                    val body = JSONObject(payload.decodeToString())
                    assertEquals(setOf("message", "request_id", "consent", "protocol_version"), body.keys().asSequence().toSet())
                    assertTrue(body.getBoolean("consent"))
                    val message = body.getString("message")
                    assertTrue(message.indexOf(early) in 0 until message.indexOf(latest))
                    assertFalse(message.contains(unrelated) || message.contains("fixture-person") ||
                        message.contains("fixture-owner") || message.contains("Owner outgoing fictional reply."))
                    receipts.forEach { assertFalse(message.contains(it)) }
                    assistantPosts += body.getString("request_id") to message
                    if (delayed.get()) {
                        entered.countDown()
                        check(release.await(15, TimeUnit.SECONDS))
                    }
                    val response = ready().put("source", "assistant_prediction").put("request_id", body.getString("request_id"))
                        .put("provider_billing_verified", false).put("answer", answer).http()
                    if (delayed.get()) returned.countDown()
                    return response
                }
            }
            val chat = withContext(Dispatchers.Main.immediate) {
                CompanionChat(app, scope, assistantWire) { attached.get() }.also {
                    controller = it
                    it.restoreRemembered()
                }
            }
            withTimeout(15_000L) { chat.current.first { it.memoryReady && !it.memorySaving } }
            suspend fun review(text: String): CompanionChat.Review {
                withContext(Dispatchers.Main.immediate) { chat.send(text) }
                withTimeout(15_000L) { chat.current.first { !it.busy && (it.review != null || it.localResult != null) } }
                return withContext(Dispatchers.Main.immediate) { checkNotNull(chat.visibleReview()) }
            }
            suspend fun approveAndVerify(review: CompanionChat.Review, count: Int) {
                withContext(Dispatchers.Main.immediate) { chat.approve(review) }
                withTimeout(15_000L) { chat.current.first { !it.busy } }
                withContext(Dispatchers.Main.immediate) {
                    val result = checkNotNull(chat.visibleLocalResult())
                    assertTrue(result.cloud)
                    assertEquals(answer, result.answer)
                    assertTrue(chat.current.value.exchanges.isEmpty())
                }
                assertEquals(count, assistantPosts.size)
                assertEquals(review.question.id to review.payload, assistantPosts.last())
            }
            withContext(Dispatchers.Main.immediate) {
                assertTrue(chat.active())
                chat.setLocalAccess(CompanionLocalData.Access.LATEST_MESSAGE, true)
                assertTrue(chat.localAccessEnabled(CompanionLocalData.Access.LATEST_MESSAGE))
                chat.changeCloudConsent(CompanionCloudConsentPolicy.Mode.ASK_EVERY_TIME)
                chat.changeCapturedConsent(CompanionCloudConsentPolicy.Mode.ASK_EVERY_TIME)
            }
            val first = review(query)
            assertEquals(CompanionCloudConsentPolicy.Status.ASK_EVERY_TIME, first.consentStatus)
            assertEquals(CompanionCloudConsentPolicy.Status.ASK_EVERY_TIME, first.capturedConsentStatus)
            assertEquals(receipts.last(), first.messageReceipt)
            assertEquals(receipts, first.contextReceipts)
            assertEquals(thread.stableId, first.conversationId)
            assertEquals(0, assistantPosts.size)
            approveAndVerify(first, 1)
            publish("bob")
            await { rows().singleOrNull { it.senderName == "Synthetic Bob" } }
            withTimeout(15_000L) { chat.current.first { it.localResult == null } }
            withContext(Dispatchers.Main.immediate) { assertNull(chat.visibleLocalResult()) }
            val second = review(followUp)
            assertEquals(first.messageReceipt, second.messageReceipt)
            assertEquals(first.contextReceipts, second.contextReceipts)
            assertEquals(first.conversationId, second.conversationId)
            assertEquals(first.messageReviewDeadline, second.messageReviewDeadline)
            assertNull(second.previousQuestion)
            assertNull(second.previousAnswer)
            assertFalse(second.payload.contains(answer) || second.payload.contains(unrelated))
            assertEquals(1, assistantPosts.size)
            approveAndVerify(second, 2)
            // Recorded response waits during actual captured-consent revoke.
            val third = review(query)
            delayed.set(true)
            withContext(Dispatchers.Main.immediate) { chat.approve(third) }
            assertTrue(withContext(Dispatchers.IO) { entered.await(15, TimeUnit.SECONDS) })
            assertEquals(3, assistantPosts.size)
            withContext(Dispatchers.Main.immediate) {
                chat.changeCapturedConsent(CompanionCloudConsentPolicy.Mode.REVOKED)
                assertNull(chat.visibleLocalResult())
                assertNull(chat.visibleReview())
            }
            release.countDown()
            assertTrue(withContext(Dispatchers.IO) { returned.await(15, TimeUnit.SECONDS) })
            withTimeout(15_000L) { chat.current.first { !it.busy } }
            delay(300L) // Let the cancelled IO return reach the Main dispatcher.
            withContext(Dispatchers.Main.immediate) {
                assertNull(chat.visibleLocalResult())
                chat.send(followUp)
            }
            withTimeout(15_000L) { chat.current.first { !it.busy && !it.memorySaving && it.localResult != null } }
            withContext(Dispatchers.Main.immediate) {
                val denied = checkNotNull(chat.visibleLocalResult())
                assertFalse(denied.cloud)
                assertTrue(denied.answer.contains("No message context was sent."))
                assertNull(chat.visibleReview())
                assertTrue(chat.current.value.exchanges.isEmpty())
                chat.setLocalAccess(CompanionLocalData.Access.LATEST_MESSAGE, false)
                assertNull(chat.visibleLocalResult())
            }
            assertEquals(3, assistantPosts.size)
            assertEquals(2, analysisPosts.size)
        } finally {
            release.countDown()
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                controller?.retire()
                attached.set(false)
                scope.cancel()
            }
            store.revokeMessageAnalysisScope()
            GuardianCapture.setEnabled(app, false)
            // Host runner removes role and listener grant, destroys disposable emulator.
        }
    }
}
