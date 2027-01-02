package uk.co.traynor.privategallery.core.guardian

import android.app.Notification
import android.app.Person
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.concurrent.CancellationException
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.BrainResponse
import uk.co.traynor.privategallery.core.brain.NovaBrainConfiguration
import uk.co.traynor.privategallery.core.companion.CompanionMessageContextPayload
import uk.co.traynor.privategallery.core.companion.CompanionMessageTarget
import uk.co.traynor.privategallery.intelligence.ASSISTANT_CONTEXT_LIMIT
import uk.co.traynor.privategallery.intelligence.IntelligenceCloud
import uk.co.traynor.privategallery.intelligence.IntelligenceQuestion
import uk.co.traynor.privategallery.intelligence.IntelligenceRequest
import uk.co.traynor.privategallery.launcher.whatsUpConversationEntries
import uk.co.traynor.privategallery.launcher.isConcealed

/**
 * Real notification parser, encrypted archive, owner-reviewed local body reader,
 * exact target selector, approved context formatter and request wire serializer.
 * Every body is fictional. No device source enrolment, provider settings, real
 * credentials, network transport, or calling CompanionChat with fake authority.
 *
 * This fills the archive-to-wire composition test gap; it does not qualify the
 * live CompanionChat controller's capture/consent/verified-advisory admission.
 */
@RunWith(AndroidJUnit4::class)
class CompanionCapturedWire115AndroidTest {
    @Test fun exactCapturedFourAccountContextsReachRecordingTransportWithoutHeldOrCrossSourceText() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "synthetic-capture-wire-115-" + UUID.randomUUID())
        check(root.mkdir())
        // Isolate both encrypted app data and settings. Do not read the owner's
        // provider grants, credentials or existing capture archive.
        val prefNames = linkedSetOf<String>()
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = root
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val isolatedName = "${root.name}-$name"
                prefNames += isolatedName
                return base.getSharedPreferences(isolatedName, mode)
            }
        }
        try {
            val now = guardianInboxClock(context)
            val days = GuardianCapture.retention(context)
            val archive = GuardianCaptureStore(context)
            val owner = Person.Builder().setName("Fixture owner").setKey("synthetic-owner-private-id").build()
            val sender = Person.Builder().setName("Synthetic Leo").setKey("synthetic-sender-private-id").build()
            val sources = linkedMapOf(
                "Main WhatsApp" to "MAIN_WHATSAPP",
                "Friends WhatsApp" to "DUAL_MESSENGER",
                "Messenger" to GUARDIAN_MESSENGER_ACCOUNT,
                "SMS" to GUARDIAN_PHONE_MESSAGES_ACCOUNT,
            )
            val goods = sources.values.zip(listOf("bread", "milk", "apples", "rice")).toMap()
            val fixtureTexts = sources.values.associateWith { source -> listOf(
                "Shopping list fixture earlier $source.",
                "Held fictional detail $source.",
                "Can you buy ${goods.getValue(source)}? Fixture latest $source."
            ) }
            val smsPackage = "example.approved.sms"
            fun parsed(source: String, notification: Notification): GuardianCaptureEvent = checkNotNull(
                when (source) {
                    "MAIN_WHATSAPP" -> guardianMainNotificationEvent(notification, ProbeAccount.MAIN, GUARDIAN_WHATSAPP,
                        true, 10L, "main-fixture-key", now.wall)
                    "DUAL_MESSENGER" -> guardianFriendsNotificationEvent(notification, 11L, now.wall, null, "friends-fixture-key")
                    GUARDIAN_MESSENGER_ACCOUNT -> guardianMessengerNotificationEvent(notification, 10L, now.wall, null)
                    GUARDIAN_PHONE_MESSAGES_ACCOUNT -> guardianPhoneMessageNotificationEvent(notification, 10L, now.wall,
                        smsPackage, smsPackage, null, "sms-fixture-key")
                    else -> error("Unexpected fictional source")
                }
            )
            fun payload(style: Notification.MessagingStyle, shortcut: String) =
                Notification.Builder(context, "fixture").setSmallIcon(android.R.drawable.ic_dialog_email)
                    .setCategory(Notification.CATEGORY_MESSAGE).setShortcutId(shortcut).setStyle(style).build()

            val allIds = linkedSetOf<String>()
            val readyIds = linkedMapOf<String, List<String>>()
            val heldIds = linkedMapOf<String, String>()
            for ((index, source) in sources.values.withIndex()) {
                val text = fixtureTexts.getValue(source)
                val style = Notification.MessagingStyle(owner).setGroupConversation(false)
                text.forEachIndexed { i, message -> style.addMessage(message, now.wall - 1000L + 100L * index + i, sender) }
                style.addMessage("Do not capture outgoing owner reply.", now.wall - 1L, owner)
                val event = parsed(source, payload(style, "same-source-shortcut"))
                assertEquals(source, event.captureAccount)
                assertEquals(text, event.entries.map { it.text })
                val added = archive.append(event, days, now.wall, assess = false, clock = now)
                assertTrue(added.allDurable)
                assertEquals(3, added.addedIds.size)
                assertTrue(allIds.intersect(added.addedIds).isEmpty())
                allIds += added.addedIds
                val chronological = archive.whatsUpRows(days, now).filter { it.id in added.addedIds }.sortedBy { it.time }
                assertEquals(3, chronological.size)
                readyIds[source] = listOf(chronological[0].id, chronological[2].id)
                heldIds[source] = chronological[1].id
                // Manual owner review is a distinct local path, not fabricated AI
                // assessment or transport consent. The held row is never revealed.
                for ((row, expected) in listOf(chronological[0] to text[0], chronological[2] to text[2])) {
                    assertEquals(expected, archive.prepareInboxReview(row.id, days, now)?.second)
                    assertTrue(archive.reviewInboxMessage(row.id, GuardianInboxAction.READY, days, now))
                }
                assertTrue(archive.reviewInboxMessage(chronological[1].id, GuardianInboxAction.HOLD, days, now))
            }
            val unrelated = Person.Builder().setName("Synthetic Bob").setKey("other-private-id").build()
            val latestUnrelated = Notification.MessagingStyle(owner).setGroupConversation(false)
                .addMessage("Unrelated newest fictional detail.", now.wall, unrelated)
            val unrelatedCapture = archive.append(parsed("DUAL_MESSENGER", payload(latestUnrelated, "other-shortcut")),
                days, now.wall, assess = false, clock = now)
            assertTrue(unrelatedCapture.allDurable)
            assertTrue(unrelatedCapture.addedIds.intersect(allIds).isEmpty())

            // A new store instance must fetch real persisted body material, not
            // the earlier synthetic text map. Nothing can be read from another
            // account, a different conversation, an outgoing or held body.
            val reopened = GuardianCaptureStore(context)
            fun projection() = whatsUpConversationEntries(reopened.whatsUpRows(days, now), false)
            val ambiguous = checkNotNull(CompanionMessageTarget.parse("What did Synthetic Leo ask me to buy?"))
            assertTrue(companionContextTargetThreads(projection(), ambiguous).isEmpty())

            val configuration = NovaBrainConfiguration("https://fixture.invalid", "not-a-real-token-fixture-".repeat(2))
            val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY, "synthetic-selection", "synthetic-connection")
            fun ready() = JSONObject("""{"status":"authenticated","model":"gpt-5-mini",
              "analysis_enabled":true,"assistant_available":true,"assistant_budget_only":true,
              "assistant_context_max_chars":4096,
              "cloud_teacher":{"manual_only":true,"automatic_uploads":false,"automatic_analysis_enabled":false},
              "budget":{"funded_allowance_micro_usd":99000000,"configured_spending_limit_micro_usd":99000000,
              "configured_ceiling_micro_usd":99000000,"remaining_micro_usd":99000000,"request_reservation_micro_usd":102000,
              "monthly_spending_limit_micro_usd":99000000,"monthly_exposure_micro_usd":0,"monthly_remaining_micro_usd":99000000,
              "usage_reported_cost_micro_usd":0,"approved_requests_remaining":null,"expired":false,"paid_requests_halted":false}}""")
            fun JSONObject.http() = BrainResponse(200, toString().encodeToByteArray())
            val sentSources = mutableListOf<String>()
            for ((display, source) in sources) {
                val query = "What did Synthetic Leo ask me to buy on $display?"
                val target = checkNotNull(CompanionMessageTarget.parse(query))
                val selected = companionContextTargetThreads(projection(), target).single()
                assertEquals(source, selected.captureAccount)
                assertEquals((readyIds.getValue(source) + heldIds.getValue(source)).toSet(), selected.sourceIds)
                val orderedIds = selected.messages.sortedBy { it.time }.map { it.id }
                var stillOwnerReviewed = true
                fun currentBodies(): List<String>? {
                    if (!stillOwnerReviewed) return null
                    val current = companionContextTargetThreads(projection(), target).singleOrNull() ?: return null
                    if (current.stableId != selected.stableId || current.sourceIds != selected.sourceIds ||
                        current.isConcealed(reopened.whatsUpConcealedConversations())) return null
                    val permitted = reopened.whatsUpThreadBodies(current.sourceIds, days, now,
                        readyIds.getValue(source).toSet(), allowed = { stillOwnerReviewed })
                    assertNull(permitted[heldIds.getValue(source)])
                    if (permitted.keys != readyIds.getValue(source).toSet()) return null
                    return orderedIds.mapNotNull { permitted[it] }
                }
                val bodies = checkNotNull(currentBodies())
                val expected = fixtureTexts.getValue(source)
                assertEquals(listOf(expected[0], expected[2]), bodies)
                assertNull(reopened.companionLatestConversationContext(days, now, { false }, target, true))

                // Use the same formatter as CompanionChat, and bind the exact approved
                // text to the actual IntelligenceRequest serialization.
                val question = IntelligenceQuestion(query)
                fun formatted(body: List<String>) = CompanionMessageContextPayload.buildConversation(
                    query, source, body, false, ASSISTANT_CONTEXT_LIMIT)
                val approved = checkNotNull(formatted(bodies))
                fun allowed() = currentBodies()?.let(::formatted) == approved
                val client = IntelligenceCloud(
                    get = { ready().http() },
                    gatewayHealth = { JSONObject("""{"status":"ok","service":"nova-openai-gateway"}""").http() },
                    post = { actual, bytes, authorize ->
                        authorize()
                        assertEquals(configuration, actual)
                        val json = JSONObject(bytes.decodeToString())
                        val sent = json.getString("message")
                        assertEquals(approved, sent)
                        assertEquals(question.id, json.getString("request_id"))
                        assertEquals(setOf("message", "consent", "request_id", "protocol_version"), json.keys().asSequence().toSet())
                        assertTrue(json.getBoolean("consent"))
                        assertTrue(sent.indexOf(expected[0]) in 0 until sent.indexOf(expected[2]))
                        assertFalse(sent.contains(expected[1]))
                        assertFalse(sent.contains("Unrelated newest") || sent.contains("outgoing owner reply"))
                        for (other in sources.values.filter { it != source }) {
                            fixtureTexts.getValue(other).forEach { assertFalse(sent.contains(it)) }
                        }
                        for (receipt in allIds + unrelatedCapture.addedIds) assertFalse(sent.contains(receipt))
                        assertFalse(sent.contains("private-id") || sent.contains("conversation_id"))
                        sentSources += source
                        ready().put("source", "assistant_prediction").put("request_id", question.id)
                            .put("provider_billing_verified", false).put("answer", "Synthetic response: buy ${goods.getValue(source)}.").http()
                    })
                val reply = IntelligenceRequest(question, choice.provider, choice)
                    .execute({ configuration }, ::allowed, client, approvedText = approved)
                assertTrue(reply.cloud)
                assertEquals("Synthetic response: buy ${goods.getValue(source)}.", reply.answer)
                val beforeRevocation = sentSources.size
                val revokeDuringPreflight = IntelligenceCloud(
                    get = { error("Revoked fixture must not access authenticated status") },
                    gatewayHealth = {
                        stillOwnerReviewed = false
                        JSONObject("""{"status":"ok","service":"nova-openai-gateway"}""").http()
                    },
                    post = { _, _, _ -> error("Revoked private fixture must not be sent") })
                assertThrows(CancellationException::class.java) {
                    IntelligenceRequest(IntelligenceQuestion(query), choice.provider, choice)
                        .execute({ configuration }, ::allowed, revokeDuringPreflight, approvedText = approved)
                }
                assertEquals(beforeRevocation, sentSources.size)
            }
            assertEquals(sources.values.toList(), sentSources)
            val cipher = File(root, GuardianCaptureStore.ARCHIVE_NAME).readBytes().decodeToString()
            assertFalse(fixtureTexts.values.flatten().any { it in cipher })
        } finally {
            prefNames.forEach { base.deleteSharedPreferences(it) }
            check(root.deleteRecursively())
        }
    }
}
