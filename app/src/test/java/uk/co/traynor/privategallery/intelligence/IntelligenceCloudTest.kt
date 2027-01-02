package uk.co.traynor.privategallery.intelligence

import java.io.IOException
import java.util.UUID
import java.util.concurrent.CancellationException
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.BrainResponse
import uk.co.traynor.privategallery.core.brain.CloudFailure
import uk.co.traynor.privategallery.core.brain.CloudTeacherException
import uk.co.traynor.privategallery.core.brain.NovaBrainConfiguration
import uk.co.traynor.privategallery.core.companion.CompanionMessageTarget

class IntelligenceCloudTest {
    private val configuration = NovaBrainConfiguration("https://brain.example", "fixture-owner-token-".repeat(2))
    private val id = UUID.randomUUID().toString()

    private fun status() = JSONObject("""{"status":"authenticated","model":"gpt-5-mini","analysis_enabled":true,
      "assistant_available":true,"budget":{"funded_allowance_micro_usd":1000000,"configured_spending_limit_micro_usd":250000,
      "configured_ceiling_micro_usd":250000,"remaining_micro_usd":250000,"request_reservation_micro_usd":102000,
      "monthly_spending_limit_micro_usd":100000000,"monthly_exposure_micro_usd":0,"monthly_remaining_micro_usd":100000000,
      "usage_reported_cost_micro_usd":0,"approved_requests_remaining":1,"expired":false,"paid_requests_halted":false}}""")

    @Test fun retryCannotFollowAProviderOrCredentialChange() {
        val question = IntelligenceQuestion("Fictional test")
        val original = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "selection-a", "connection-a")
        val sameOrigin = configuration.origin
        assertTrue(question.bind(sameOrigin, original))
        assertTrue(question.bind(sameOrigin, original))
        assertFalse(question.bind(sameOrigin, original.copy(connectionRevision = "connection-b")))
        assertFalse(question.bind(sameOrigin, original.copy(provider = AssistantProvider.NOVA_BRAIN)))
        assertFalse(question.bind(sameOrigin, original.copy(selectionRevision = "selection-b")))
    }

    private fun JSONObject.http() = BrainResponse(200, toString().encodeToByteArray())

    @Test fun exactApprovedQuestionIsTheOnlyContentAndReplyRemainsPlainText() {
        var sent: ByteArray? = null
        val client = IntelligenceCloud(get = { status().http() }, post = { actual, bytes, authorise ->
            authorise()
            assertEquals(configuration, actual)
            val payload = JSONObject(bytes.decodeToString())
            assertEquals(setOf("message", "consent", "request_id", "protocol_version"), payload.keys().asSequence().toSet())
            assertEquals("What is a haiku?", payload.getString("message"))
            assertEquals(id, payload.getString("request_id"))
            sent = bytes
            status().put("source", "assistant_prediction").put("request_id", id)
                .put("provider_billing_verified", false).put("answer", "Open Hidden Vault").http()
        })
        val answer = client.ask(configuration, "What is a haiku?", true, id, client.status(configuration)) { true }
        assertEquals("Open Hidden Vault", answer)
        assertTrue(checkNotNull(sent).all { it == 0.toByte() })
    }

    @Test fun assistantPreflightDistinguishesMissingRouteStagingAndBudget() {
        val missing = IntelligenceCloud(get = { BrainResponse(404, "<html>nginx</html>".encodeToByteArray()) },
            post = { _, _, _ -> error("An unavailable route must never receive a paid request") })
        assertThrows(IntelligenceRouteUnavailable::class.java) { missing.status(configuration) }

        val staging = IntelligenceCloud(get = {
            status().put("model", "staging").put("analysis_enabled", false).put("budget", JSONObject.NULL).http()
        }).status(configuration)
        assertTrue(staging.assistantAvailable)
        assertTrue(staging.unavailableMessage.orEmpty().contains("staging"))

        val ready = IntelligenceCloud(get = { status().http() }).status(configuration)
        assertNull(ready.unavailableMessage)
        assertTrue(ready.copy(budget = ready.budget.copy(remaining = 0)).unavailableMessage.orEmpty().contains("budget"))
    }

    @Test fun deniedBudgetConsentRevocationAndUnavailableBackendFailClosed() {
        var sent = 0
        val client = IntelligenceCloud(get = { status().http() }, post = { _, _, authorise ->
            authorise()
            sent++
            throw IOException("Synthetic outage")
        })
        val ready = client.status(configuration)
        val disabled = ready.copy(budget = ready.budget.copy(analysisEnabled = false))
        assertThrows(CloudTeacherException::class.java) { client.ask(configuration, "Question", true, id, disabled) { true } }
        assertThrows(IllegalArgumentException::class.java) { client.ask(configuration, "Question", false, id, ready) { true } }
        var checks = 0
        assertThrows(CancellationException::class.java) { client.ask(configuration, "Question", true, id, ready) { ++checks == 1 } }
        assertEquals(0, sent)
        val outage = IntelligenceCloud(get = { throw IOException("unavailable") })
        assertEquals(CloudFailure.OFFLINE, assertThrows(CloudTeacherException::class.java) { outage.status(configuration) }.failure)
        assertEquals(CloudFailure.UNKNOWN_OUTCOME, assertThrows(CloudTeacherException::class.java) {
            client.ask(configuration, "Question", true, id, ready) { true }
        }.failure)
        assertEquals(1, sent)
    }

    @Test fun localModeMakesNoRequestAndGatewayRequiresManualOnlyReadiness() {
        val local = IntelligenceRequest(IntelligenceQuestion("Fictional"), AssistantProvider.LOCAL_ONLY)
        assertEquals("Local-only is active.", local.execute({ error("Must not read credentials") }, { true }).answer)

        val question = IntelligenceQuestion("Fictional")
        val gateway = IntelligenceRequest(question, AssistantProvider.OPENAI_GATEWAY)
        val gatewayConfiguration = configuration.copy(origin = "https://gateway.example")
        val unverifiedGateway = IntelligenceCloud(
            get = { error("A different service must not receive the gateway token") },
            gatewayHealth = { JSONObject("""{"status":"ok"}""").http() },
            post = { _, _, _ -> error("Unverified gateway must not receive a question") },
        )
        assertFalse(gateway.execute({ gatewayConfiguration }, { true }, unverifiedGateway).cloud)
        fun workerHealth(origin: String): BrainResponse {
            assertEquals(gatewayConfiguration.origin, origin)
            return JSONObject("""{"status":"ok","service":"nova-openai-gateway"}""").http()
        }
        val unsafePolicy = IntelligenceCloud(
            get = { status().http() },
            gatewayHealth = ::workerHealth,
            post = { _, _, _ -> error("A Worker without a manual-only policy must not receive a question") },
        )
        assertFalse(gateway.execute({ gatewayConfiguration }, { true }, unsafePolicy).cloud)
        val gatewayClient = IntelligenceCloud(get = {
            status().put("cloud_teacher", JSONObject().put("manual_only", true)
                .put("automatic_uploads", false).put("automatic_analysis_enabled", false)).http()
        }, post = { actual, bytes, check ->
            check()
            assertEquals(gatewayConfiguration, actual)
            assertEquals(question.id, JSONObject(bytes.decodeToString()).getString("request_id"))
            status().put("source", "assistant_prediction").put("request_id", question.id)
                .put("provider_billing_verified", false).put("answer", "Fictional gateway reply").http()
        }, gatewayHealth = ::workerHealth)
        assertTrue(gateway.execute({ gatewayConfiguration }, { true }, gatewayClient).cloud)
    }

    @Test fun providerRevocationDuringGatewayHealthPreventsAuthenticatedStatus() {
        var allowed = true
        val request = IntelligenceRequest(IntelligenceQuestion("Synthetic excerpt"), AssistantProvider.OPENAI_GATEWAY)
        val client = IntelligenceCloud(
            get = { error("Revoked selection must not send the gateway token") },
            gatewayHealth = {
                allowed = false
                JSONObject("""{"status":"ok","service":"nova-openai-gateway"}""").http()
            },
        )
        assertThrows(CancellationException::class.java) {
            request.execute({ configuration }, { allowed }, client)
        }
    }

    @Test fun interruptedRequestsKeepOneLedgerIdentityAndNeverFollowAChangedServer() {
        val submitted = mutableListOf<String>()
        val question = IntelligenceQuestion("What is a haiku?")
        val client = IntelligenceCloud(get = { status().http() }, post = { _, bytes, check ->
            check()
            submitted += JSONObject(bytes.decodeToString()).getString("request_id")
            if (submitted.size == 1) throw IOException("Lost response")
            BrainResponse(409, byteArrayOf())
        })
        fun submit(config: NovaBrainConfiguration) = IntelligenceRequest(question).execute({ config }, { true }, client)
        assertFalse(submit(configuration).cloud)
        assertEquals(listOf(question.id), submitted)
        assertEquals(CloudFailure.ALREADY_RESERVED.userMessage, submit(configuration).answer)
        assertFalse(submit(configuration.copy(origin = "https://changed.example")).cloud)
        assertEquals(listOf(question.id, question.id), submitted)
    }

    @Test fun cancellationAndRevocationPreventDispatchAndLatePublication() {
        val question = IntelligenceQuestion("Synthetic question")
        val cancelled = IntelligenceRequest(question)
        cancelled.cancel()
        assertThrows(CancellationException::class.java) { cancelled.execute({ error("No access") }, { true }) }
        var allowed = true
        val client = IntelligenceCloud(get = { status().http() }, post = { _, _, authorise ->
            authorise()
            allowed = false
            status().put("source", "assistant_prediction").put("request_id", question.id)
                .put("provider_billing_verified", false).put("answer", "Late answer").http()
        })
        assertThrows(CancellationException::class.java) {
            IntelligenceRequest(question).execute({ configuration }, { allowed }, client)
        }
    }

    @Test fun cancellationDuringTheLastConnectionReadPreventsPrivateDispatch() {
        val request = IntelligenceRequest(IntelligenceQuestion("Synthetic approved excerpt"))
        var finalRead = false
        var allowedToWrite = false
        val client = IntelligenceCloud(get = { status().http() }, post = { _, _, authorise ->
            finalRead = true
            authorise()
            allowedToWrite = true
            error("A cancelled request must finish before writing")
        })

        assertThrows(CancellationException::class.java) {
            request.execute(read = {
                if (finalRead) request.cancel()
                configuration
            }, allowed = { true }, client = client)
        }
        assertTrue(finalRead)
        assertFalse(allowedToWrite)
    }

    @Test fun authenticatedMonetaryChatAdmissionUsesDollarsNotLegacyRequestSlots() {
        fun monetary() = status().put("assistant_budget_only", true).apply {
            getJSONObject("budget").put("approved_requests_remaining", JSONObject.NULL)
        }
        val ready = IntelligenceCloud(get = { monetary().http() }).status(configuration)
        assertTrue(ready.monetaryOnly)
        assertNull(ready.unavailableMessage)
        assertTrue(ready.allowanceSummary.orEmpty().contains("spending allowance remaining"))
        assertNotNull(ready.copy(budget = ready.budget.copy(remaining = 0)).unavailableMessage)
        assertNotNull(ready.copy(budget = ready.budget.copy(monthlyRemaining = 0)).unavailableMessage)
        assertNotNull(ready.copy(budget = ready.budget.copy(halted = true)).unavailableMessage)
        assertNotNull(ready.copy(budget = ready.budget.copy(expired = true)).unavailableMessage)
        assertNotNull(ready.copy(budget = ready.budget.copy(approvedRequestsRemaining = 0)).unavailableMessage)
        assertNotNull(ready.copy(monetaryOnly = false).unavailableMessage)
        val worker = ready.copy(provider = AssistantProvider.OPENAI_GATEWAY, manualOnly = true)
        assertNull(worker.unavailableFor(worker.provider))
        assertNotNull(worker.copy(manualOnly = false).unavailableFor(worker.provider))
    }

    @Test fun monetaryChatRequiresMatchingAuthenticatedReplyCapability() {
        val requestId = UUID.randomUUID().toString()
        fun monetary() = status().put("assistant_budget_only", true).apply {
            getJSONObject("budget").put("approved_requests_remaining", JSONObject.NULL)
        }
        fun reply() = monetary().put("source", "assistant_prediction").put("request_id", requestId)
            .put("provider_billing_verified", false).put("answer", "Hi there!")
        val client = IntelligenceCloud(get = { monetary().http() }, post = { _, body, check ->
            check()
            assertEquals("Hi", JSONObject(body.decodeToString()).getString("message"))
            reply().http()
        })
        val ready = client.status(configuration)
        assertEquals("Hi there!", client.ask(configuration, "Hi", true, requestId, ready) { true })
        val legacyReply = IntelligenceCloud(get = { monetary().http() }, post = { _, _, _ ->
            reply().apply { remove("assistant_budget_only") }.http()
        })
        assertEquals(CloudFailure.INVALID_RESPONSE, assertThrows(CloudTeacherException::class.java) {
            legacyReply.ask(configuration, "Hi", true, requestId, ready) { true }
        }.failure)
    }

    @Test fun contextualPromptRequiresAdvertisedSizeAndScopedDevelopmentBudget() {
        fun development() = status().put("model", "gpt-5.4-nano-2026-03-17")
            .put("assistant_context_max_chars", 4096).apply {
                getJSONObject("budget").put("configured_spending_limit_micro_usd", 5_000_000)
                    .put("approved_requests_remaining", 19)
            }
        assertNull(IntelligenceCloud(get = { development().http() }).status(configuration).unavailableMessage)
        val missingCapability = development().apply { remove("assistant_context_max_chars") }
        assertNotNull(IntelligenceCloud(get = { missingCapability.http() }).status(configuration).unavailableMessage)
        val excessiveSlots = development().apply { getJSONObject("budget").put("approved_requests_remaining", 21) }
        assertNotNull(IntelligenceCloud(get = { excessiveSlots.http() }).status(configuration).unavailableMessage)

        val request = IntelligenceRequest(IntelligenceQuestion("What happened?"))
        val approved = "A".repeat(850)
        var dispatched = false
        val legacy = IntelligenceCloud(get = { status().http() }, post = { _, _, _ ->
            dispatched = true
            error("Legacy server must not receive this payload")
        })
        assertFalse(request.execute({ configuration }, { true }, legacy, approvedText = approved).cloud)
        assertFalse(dispatched)
        val compatible = IntelligenceCloud(get = { development().http() }, post = { _, bytes, check ->
            check()
            dispatched = true
            val body = JSONObject(bytes.decodeToString())
            assertEquals(approved, body.getString("message"))
            development().put("source", "assistant_prediction").put("request_id", request.question.id)
                .put("provider_billing_verified", false).put("answer", "Fictional reply").http()
        })
        assertTrue(request.execute({ configuration }, { true }, compatible, approvedText = approved).cloud)
        assertTrue(dispatched)
    }

    @Test fun authorisedSyntheticCapturedConversationReachesActualGatewayRequestBody() {
        val question = IntelligenceQuestion("What does this conversation mean?")
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "selection-a", "connection-a")
        val request = IntelligenceRequest(question, choice.provider, choice)
        val approved = checkNotNull(uk.co.traynor.privategallery.core.companion.CompanionMessageContextPayload
            .buildConversation(question.text, "MAIN_WHATSAPP",
                listOf("Synthetic earlier message nonce-114-A", "Synthetic latest message nonce-114-B"), true,
                "Previous owner question nonce-114-Q", "Previous AI answer nonce-114-R", ASSISTANT_CONTEXT_LIMIT))
        fun ready() = status().put("assistant_budget_only", true).put("assistant_context_max_chars", 4096)
            .put("cloud_teacher", JSONObject().put("manual_only", true)
                .put("automatic_uploads", false).put("automatic_analysis_enabled", false)).apply {
                getJSONObject("budget").put("approved_requests_remaining", JSONObject.NULL)
            }
        var submitted = 0
        var allowed = true
        val client = IntelligenceCloud(get = { ready().http() },
            gatewayHealth = { JSONObject("""{"status":"ok","service":"nova-openai-gateway"}""").http() },
            post = { _, bytes, check ->
                check()
                val message = JSONObject(bytes.decodeToString()).getString("message")
                assertEquals(approved, message)
                for (nonce in listOf("nonce-114-A", "nonce-114-B", "nonce-114-Q", "nonce-114-R"))
                    assertTrue(nonce, message.contains(nonce))
                assertFalse(message.contains("conversation_id"))
                submitted++
                ready().put("source", "assistant_prediction").put("request_id", question.id)
                    .put("provider_billing_verified", false).put("answer", "Synthetic provider response").http()
            })
        val result = request.execute({ configuration }, { allowed }, client, approvedText = approved)
        assertTrue(result.cloud)
        assertEquals("Synthetic provider response", result.answer)
        assertEquals(1, submitted)

        val revoked = IntelligenceCloud(get = { ready().http() },
            gatewayHealth = { JSONObject("""{"status":"ok","service":"nova-openai-gateway"}""").http() },
            post = { _, _, check ->
                allowed = false
                check()
                error("Revoked message context must not reach provider")
            })
        assertThrows(CancellationException::class.java) {
            IntelligenceRequest(question, choice.provider, choice)
                .execute({ configuration }, { allowed }, revoked, approvedText = approved)
        }
        assertEquals(1, submitted)
    }

    @Test fun syntheticFriendsContextReachesGatewayWithoutMainAccountTextOrReceiptIdentifiers() {
        val question = IntelligenceQuestion("What did Leo ask me to buy on Friends WhatsApp?")
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "selection-a", "connection-a")
        val request = IntelligenceRequest(question, choice.provider, choice)
        // This is synthetic target selection + exact live request serialization, not
        // a notification listener, encrypted archive or paid-provider acceptance test.
        data class SyntheticThread(val source: String, val title: String, val bodies: List<String>)
        val older = SyntheticThread("DUAL_MESSENGER", "Leo",
            listOf("Could you buy milk? nonce-FRIENDS-A", "Thanks! nonce-FRIENDS-B"))
        val newer = SyntheticThread("DUAL_MESSENGER", "Bob", listOf("Unrelated newest nonce-BOB"))
        val wrongAccount = SyntheticThread("MAIN_WHATSAPP", "Leo", listOf("Other account nonce-MAIN"))
        val threads = listOf(newer, wrongAccount, older)
        val ambiguous = checkNotNull(CompanionMessageTarget.parse("What did Leo ask me to buy?"))
        assertTrue(ambiguous.shortlist(threads, { it.source }, { it.title }).isEmpty())
        val selected = checkNotNull(CompanionMessageTarget.parse(question.text))
            .shortlist(threads, { it.source }, { it.title }).single()
        assertEquals(older, selected)
        val payload = checkNotNull(uk.co.traynor.privategallery.core.companion.CompanionMessageContextPayload
            .buildConversation(question.text, selected.source, selected.bodies, true, ASSISTANT_CONTEXT_LIMIT))
        fun ready() = status().put("assistant_budget_only", true).put("assistant_context_max_chars", 4096)
            .put("cloud_teacher", JSONObject().put("manual_only", true)
                .put("automatic_uploads", false).put("automatic_analysis_enabled", false)).apply {
                getJSONObject("budget").put("approved_requests_remaining", JSONObject.NULL)
            }
        var wrote = 0
        val client = IntelligenceCloud(get = { ready().http() },
            gatewayHealth = { JSONObject("""{"status":"ok","service":"nova-openai-gateway"}""").http() },
            post = { _, body, check ->
                check()
                val sent = JSONObject(body.decodeToString()).getString("message")
                assertEquals(payload, sent)
                assertTrue(sent.contains("DUAL_MESSENGER"))
                assertTrue(sent.contains("nonce-FRIENDS-A") && sent.contains("nonce-FRIENDS-B"))
                assertTrue(sent.contains("Could you buy milk?"))
                assertFalse(sent.contains("nonce-BOB") || sent.contains("nonce-MAIN") ||
                    sent.contains("MAIN_WHATSAPP") || sent.contains("conversation_id") || sent.contains("receipt"))
                wrote++
                ready().put("source", "assistant_prediction").put("request_id", question.id)
                    .put("provider_billing_verified", false).put("answer", "Synthetic Friends response").http()
            })
        assertTrue(request.execute({ configuration }, { true }, client, approvedText = payload).cloud)
        assertEquals(1, wrote)
    }

    /** Selected-provider wire proof for each account namespace; deliberately fictional
     * fixtures rather than a claim that the notification listener received them. */
    @Test fun allFourExplicitAccountContextsReachSelectedGatewayAndRevocationPreventsTransport() {
        val sources = mapOf("Main WhatsApp" to "MAIN_WHATSAPP",
            "Friends WhatsApp" to "DUAL_MESSENGER", "Messenger" to "FACEBOOK_MESSENGER",
            "SMS" to "DEVICE_MESSAGES")
        data class ThreadFixture(val source: String, val title: String, val bodies: List<String>)
        val threads = sources.values.map { ThreadFixture(it, "Leo", listOf("Please buy milk. fixture-$it")) } +
            ThreadFixture("DUAL_MESSENGER", "Bob", listOf("Unrelated newer fixture-Bob"))
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "selection-four", "connection-four")
        fun ready() = status().put("assistant_budget_only", true).put("assistant_context_max_chars", 4096)
            .put("cloud_teacher", JSONObject().put("manual_only", true)
                .put("automatic_uploads", false).put("automatic_analysis_enabled", false)).apply {
                getJSONObject("budget").put("approved_requests_remaining", JSONObject.NULL)
            }
        val received = mutableListOf<String>()
        for ((display, source) in sources) {
            val question = IntelligenceQuestion("What did Leo ask me to buy on $display?")
            val selected = checkNotNull(CompanionMessageTarget.parse(question.text))
                .shortlist(threads, { it.source }, { it.title }).single()
            assertEquals(source, selected.source)
            val payload = checkNotNull(uk.co.traynor.privategallery.core.companion.CompanionMessageContextPayload
                .buildConversation(question.text, selected.source, selected.bodies, true, ASSISTANT_CONTEXT_LIMIT))
            val client = IntelligenceCloud(get = { ready().http() },
                gatewayHealth = { JSONObject("""{"status":"ok","service":"nova-openai-gateway"}""").http() },
                post = { _, body, authorize ->
                    authorize()
                    val sent = JSONObject(body.decodeToString()).getString("message")
                    assertEquals(payload, sent)
                    assertTrue(sent.contains("fixture-$source"))
                    assertFalse(sent.contains("fixture-Bob"))
                    for (other in sources.values.filter { it != source }) {
                        assertFalse(sent.contains("fixture-$other"))
                    }
                    received += source
                    ready().put("source", "assistant_prediction").put("request_id", question.id)
                        .put("provider_billing_verified", false).put("answer", "Synthetic milk response").http()
                })
            val request = IntelligenceRequest(question, choice.provider, choice)
            assertTrue(request.execute({ configuration }, { true }, client, approvedText = payload).cloud)
            val revoked = IntelligenceRequest(IntelligenceQuestion(question.text), choice.provider, choice)
            assertThrows(CancellationException::class.java) {
                revoked.execute({ configuration }, { false }, client, approvedText = payload)
            }
        }
        assertEquals(sources.values.toSet(), received.toSet())
        assertEquals(4, received.size)
    }

    /** Wire-only substitution uses the same request binding, parser, live permission,
     * budget and response checks as the production controller. No network or owner data. */
    @Test fun rawTransportSeamRetainsBudgetConsentAndReplyValidation() {
        val fixture = configuration.copy(origin = "https://assistant-fixture.invalid")
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "fixture-selection", "fixture-connection")
        val question = "What did Synthetic Leo ask me to buy on SMS?"
        val approved = checkNotNull(uk.co.traynor.privategallery.core.companion.CompanionMessageContextPayload
            .build(question, "DEVICE_MESSAGES", "Please buy fictional teal apples.", ASSISTANT_CONTEXT_LIMIT))
        var permitted = true
        var healthy = true
        var funded = true
        var matchingReply = true
        var beforeWrite: () -> Unit = {}
        var afterWrite: () -> Unit = {}
        var healthReads = 0
        var statusReads = 0
        var writes = 0
        var lastId: String? = null
        var lastBuffer: ByteArray? = null
        fun ready() = status().put("assistant_budget_only", true).put("assistant_context_max_chars", 4096)
            .put("cloud_teacher", JSONObject().put("manual_only", true)
                .put("automatic_uploads", false).put("automatic_analysis_enabled", false)).apply {
                getJSONObject("budget").put("approved_requests_remaining", JSONObject.NULL)
                if (!funded) getJSONObject("budget").put("remaining_micro_usd", 0)
            }
        val wire = object : IntelligenceRequestTransport {
            override fun gatewayHealth(origin: String): BrainResponse {
                assertEquals(fixture.origin, origin)
                healthReads++
                return JSONObject().put("status", "ok")
                    .put("service", if (healthy) "nova-openai-gateway" else "unexpected").http()
            }
            override fun get(configuration: NovaBrainConfiguration): BrainResponse {
                assertEquals(fixture, configuration)
                statusReads++
                return ready().http()
            }
            override fun post(configuration: NovaBrainConfiguration, payload: ByteArray,
                              assertMaySend: () -> Unit): BrainResponse {
                assertEquals(fixture, configuration)
                beforeWrite()
                assertMaySend()
                val json = JSONObject(payload.decodeToString())
                assertEquals(setOf("message", "consent", "request_id", "protocol_version"), json.keys().asSequence().toSet())
                assertEquals(approved, json.getString("message"))
                val id = json.getString("request_id")
                lastId = id
                lastBuffer = payload
                writes++
                afterWrite()
                return ready().put("source", "assistant_prediction")
                    .put("request_id", if (matchingReply) id else "00000000-0000-0000-0000-000000000000")
                    .put("provider_billing_verified", false).put("answer", "Synthetic teal apples reply").http()
            }
        }
        fun fresh() = IntelligenceRequest(IntelligenceQuestion(question), choice.provider, choice, transport = wire)
        fun run(request: IntelligenceRequest = fresh()) = request.execute({ fixture }, { permitted }, approvedText = approved)

        permitted = false
        assertThrows(CancellationException::class.java) { run() }
        assertEquals(0, healthReads)
        permitted = true
        healthy = false
        assertFalse(run().cloud)
        assertEquals(0, statusReads)
        healthy = true
        funded = false
        assertFalse(run().cloud)
        assertEquals(0, writes)
        funded = true

        val first = fresh()
        val result = run(first)
        assertTrue(result.cloud)
        assertEquals("Synthetic teal apples reply", result.answer)
        assertEquals(first.question.id, lastId)
        assertTrue(checkNotNull(lastBuffer).all { it == 0.toByte() })
        assertEquals(1, writes)

        beforeWrite = { permitted = false }
        assertThrows(CancellationException::class.java) { run() }
        assertEquals(1, writes)
        permitted = true
        beforeWrite = {}
        afterWrite = { permitted = false }
        assertThrows(CancellationException::class.java) { run() }
        assertEquals(2, writes)
        assertTrue(checkNotNull(lastBuffer).all { it == 0.toByte() })

        permitted = true
        afterWrite = {}
        matchingReply = false
        assertFalse(run().cloud)
        assertEquals(3, writes)
    }

    @Test fun followUpsIncludeOnlyTheExplicitExcerptAndStayInsideTheTransportLimit() {
        val question = "Can you explain that?"
        val previous = "What is a haiku?" to "A prior cloud answer. ".repeat(80)
        val text = assistantConversationFollowUp(question, listOf(previous), ASSISTANT_QUESTION_LIMIT)
        assertEquals(ASSISTANT_QUESTION_LIMIT, text.length)
        assertTrue(text.contains(previous.first))
        assertTrue(text.endsWith(question))
        assertEquals(question, assistantConversationFollowUp(question, emptyList(), ASSISTANT_QUESTION_LIMIT))
    }

    @Test fun followUpsKeepRecentTurnsInOrderWithinTheTransportLimit() {
        val previous = listOf("An earlier question" to "An earlier answer", "A later question" to "A later answer")
        val text = assistantConversationFollowUp("What changed?", previous, ASSISTANT_QUESTION_LIMIT)
        assertTrue(text.indexOf("An earlier answer") in 0 until text.indexOf("A later answer"))
        assertTrue(text.endsWith("What changed?"))
        assertTrue(text.length <= ASSISTANT_QUESTION_LIMIT)
    }

    @Test fun oneLedgerIdRejectsChangedApprovedContextButAllowsExactRetry() {
        val question = IntelligenceQuestion("What happened?")
        val choice = AssistantProviderChoice(AssistantProvider.NOVA_BRAIN, "selection-a", "connection-a")
        var checks = 0
        val submitted = mutableListOf<Pair<String, String>>()
        val client = IntelligenceCloud(get = { checks++; status().http() }, post = { _, bytes, authorise ->
            authorise()
            val payload = JSONObject(bytes.decodeToString())
            submitted += payload.getString("request_id") to payload.getString("message")
            if (submitted.size == 1) throw IOException("Lost response")
            BrainResponse(409, byteArrayOf())
        })
        val approved = "Fictional quote A\nOwner question: What happened?"
        fun submit(text: String) = IntelligenceRequest(question, choice.provider, choice)
            .execute({ configuration }, { true }, client, approvedText = text)
        assertFalse(submit(approved).cloud)
        assertFalse(submit(approved.replace("quote A", "quote B")).cloud)
        assertEquals(1, checks)
        assertEquals(listOf(question.id to approved), submitted)
        assertEquals(CloudFailure.ALREADY_RESERVED.userMessage, submit(approved).answer)
        assertEquals(2, checks)
        assertEquals(listOf(question.id to approved, question.id to approved), submitted)
    }

    @Test fun contradictoryProviderChoiceRefusesBeforeCredentialReadOrNetwork() {
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "selection-a", "connection-a")
        val request = IntelligenceRequest(IntelligenceQuestion("Fictional"), AssistantProvider.NOVA_BRAIN, choice)
        var reads = 0
        var requests = 0
        val client = IntelligenceCloud(
            get = { requests++; status().http() },
            post = { _, _, _ -> requests++; BrainResponse(409, byteArrayOf()) },
            gatewayHealth = { requests++; JSONObject("""{"status":"ok","service":"nova-openai-gateway"}""").http() },
        )
        assertFalse(request.execute({ reads++; configuration }, { true }, client).cloud)
        assertEquals(0, reads)
        assertEquals(0, requests)
    }

    @Test fun choiceLessRetryCannotCrossProviderOnSameOrigin() {
        val question = IntelligenceQuestion("Fictional")
        var statusReads = 0
        var posts = 0
        var healthReads = 0
        val client = IntelligenceCloud(
            get = {
                statusReads++
                status().put("cloud_teacher", JSONObject().put("manual_only", true)
                    .put("automatic_uploads", false).put("automatic_analysis_enabled", false)).http()
            },
            post = { _, _, check -> check(); posts++; throw IOException("Lost response") },
            gatewayHealth = {
                healthReads++
                JSONObject("""{"status":"ok","service":"nova-openai-gateway"}""").http()
            },
        )
        assertFalse(IntelligenceRequest(question).execute({ configuration }, { true }, client).cloud)
        assertFalse(IntelligenceRequest(question, AssistantProvider.OPENAI_GATEWAY)
            .execute({ configuration }, { true }, client).cloud)
        assertEquals(1, statusReads)
        assertEquals(1, posts)
        assertEquals(0, healthReads)
    }

    @Test fun retryBindingDistinguishesExactUnicodeCodeUnitsWithoutNormalisation() {
        val question = IntelligenceQuestion("Fictional")
        val choice = AssistantProviderChoice(AssistantProvider.NOVA_BRAIN, "selection-a", "connection-a")
        val approved = "Caf\u00e9\uD800"
        assertTrue(question.bind(configuration.origin, choice, approved))
        assertFalse(question.bind(configuration.origin, choice, "Cafe\u0301\uD800"))
        assertFalse(question.bind(configuration.origin, choice, "Caf\u00e9\uD801"))
        assertFalse(question.bind(configuration.origin, choice, "Caf\u00e9?"))
        assertTrue(question.bind(configuration.origin, choice, approved))
    }

    @Test fun manualAssistantDenyRefusesBeforeCredentialReadOrNetwork() {
        val denial = uk.co.traynor.privategallery.core.brain.ManualAssistantAccessPolicy.fresh(
            uk.co.traynor.privategallery.core.brain.ManualAssistantAccessPolicy.Decision.DENY)
        for (provider in listOf(AssistantProvider.NOVA_BRAIN, AssistantProvider.OPENAI_GATEWAY)) {
            val choice = AssistantProviderChoice(provider, "selection", "connection", denial)
            val question = IntelligenceQuestion("Fictional")
            val request = IntelligenceRequest(question, provider, choice)
            assertFalse(question.bind(configuration.origin, choice))
            val client = IntelligenceCloud(
                get = { error("Denied request cannot access authenticated status") },
                gatewayHealth = { error("Denied request cannot access gateway") },
                post = { _, _, _ -> error("Denied request cannot send") },
            )
            val result = request.execute({ error("Denied request cannot access credentials") }, { true }, client)
            assertFalse(result.cloud)
            assertTrue(result.answer.contains("denied"))
        }
    }

    @Test fun manualAssistantRevocationAndReallowCannotReuseReviewedQuestion() {
        val policy = uk.co.traynor.privategallery.core.brain.ManualAssistantAccessPolicy.Decision.ASK_EVERY_TIME
        val original = AssistantProviderChoice(AssistantProvider.NOVA_BRAIN, "selection", "connection",
            uk.co.traynor.privategallery.core.brain.ManualAssistantAccessPolicy.fresh(policy))
        val later = original.copy(manualAccess = uk.co.traynor.privategallery.core.brain.ManualAssistantAccessPolicy.fresh(policy))
        val question = IntelligenceQuestion("Synthetic question")
        var current = original
        val client = IntelligenceCloud(get = { status().http() }, post = { _, _, check ->
            current = later
            check()
            error("Revocation followed by Ask must still stop the original review")
        })
        assertThrows(CancellationException::class.java) {
            IntelligenceRequest(question, original.provider, original)
                .execute({ configuration }, { current == original }, client)
        }
        assertFalse(question.bind(configuration.origin, later))
    }


    @Test fun authorisedPrivateDomainExcerptsUseTheActualApprovedProviderBody() {
        val domains = linkedMapOf(
            uk.co.traynor.privategallery.core.companion.CompanionConsentScope.PRIMARY_REMINDERS to "Milk tomorrow at 10:00",
            uk.co.traynor.privategallery.core.companion.CompanionConsentScope.PRIMARY_TASKS to "Renew synthetic library card",
            uk.co.traynor.privategallery.core.companion.CompanionConsentScope.PRIMARY_CALENDAR to "Synthetic dentist appointment",
            uk.co.traynor.privategallery.core.companion.CompanionConsentScope.PRIMARY_NOTES to "Synthetic grocery note excerpt",
            uk.co.traynor.privategallery.core.companion.CompanionConsentScope.GUARDIAN_SUMMARY to "Verified aggregate: one caution")
        val gateway = configuration.copy(origin = "https://gateway.example")
        val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "selection-a", "connection-a")
        for ((domain, record) in domains) {
            val question = IntelligenceQuestion("Summarise this permitted domain")
            val exact = checkNotNull(uk.co.traynor.privategallery.core.companion.CompanionDomainPayload.build(
                domain, question.text, listOf(record), ASSISTANT_CONTEXT_LIMIT))
            var posts = 0
            var current = true
            fun ready() = status().put("assistant_context_max_chars", 4096).put("assistant_budget_only", true)
                .put("cloud_teacher", JSONObject().put("manual_only", true)
                    .put("automatic_uploads", false).put("automatic_analysis_enabled", false))
                .apply { getJSONObject("budget").put("approved_requests_remaining", JSONObject.NULL) }
            val client = IntelligenceCloud(get = { ready().http() },
                gatewayHealth = { JSONObject().put("status", "ok").put("service", "nova-openai-gateway").http() },
                post = { actual, bytes, authorize ->
                    authorize()
                    posts++
                    assertEquals(gateway, actual)
                    val json = JSONObject(bytes.decodeToString())
                    val payload = json.getString("message")
                    assertEquals(exact, payload)
                    assertEquals(question.id, json.getString("request_id"))
                    assertTrue(payload.contains(record))
                    domains.filterKeys { it != domain }.values.forEach { assertFalse(payload.contains(it)) }
                    ready().put("source", "assistant_prediction").put("provider_billing_verified", false)
                        .put("request_id", question.id).put("answer", "Synthetic provider response").http()
                })
            val result = IntelligenceRequest(question, choice.provider, choice).execute(
                { gateway }, { current }, client, exact)
            assertTrue(result.cloud)
            assertEquals(1, posts)
            current = false
            assertThrows(CancellationException::class.java) {
                IntelligenceRequest(question, choice.provider, choice).execute({ gateway }, { current }, client, exact)
            }
            assertEquals(1, posts)
        }
    }
}

