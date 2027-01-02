package uk.co.traynor.privategallery.intelligence

import java.util.UUID
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection
import kotlin.concurrent.thread
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.BrainResponse
import uk.co.traynor.privategallery.core.brain.CloudTeacherException
import uk.co.traynor.privategallery.core.brain.NovaBrainConfiguration

/** Never retain credentials, the transcript or private tool results in a retry. */
internal class IntelligenceQuestion(val text: String, val id: String = UUID.randomUUID().toString()) {
    private data class Binding(
        val origin: String,
        val choice: AssistantProviderChoice?,
        val provider: AssistantProvider,
        val fingerprint: String,
    ) {
        override fun toString() = "AssistantRequestBinding(redacted)"
    }

    private val endpoint = AtomicReference<Binding?>()
    private val salt = ByteArray(32).also { SecureRandom().nextBytes(it) }

    private fun fingerprint(approvedText: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        // Bind the exact UTF-16 code units, including distinct unpaired surrogates.
        // A text encoding could replace two different malformed strings identically.
        for (codeUnit in approvedText) {
            digest.update((codeUnit.code ushr 8).toByte())
            digest.update(codeUnit.code.toByte())
        }
        return digest.digest().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }

    fun bind(
        origin: String,
        choice: AssistantProviderChoice? = null,
        approvedText: String = text,
        provider: AssistantProvider = choice?.provider ?: AssistantProvider.NOVA_BRAIN,
    ): Boolean {
        if (choice != null && (choice.provider != provider || !choice.manualAccess.allowsReview())) return false
        val route = Binding(origin, choice, provider, fingerprint(approvedText))
        return endpoint.compareAndSet(null, route) || endpoint.get() == route
    }
}

/** Raw wire replacement for an isolated acceptance fixture. This does not replace
 * IntelligenceCloud (including status/budget validation), request binding, consent
 * or any authority check. The transport must assert permission immediately before
 * writing a POST; the real request also rechecks permission after the reply. */
internal interface IntelligenceRequestTransport {
    fun get(configuration: NovaBrainConfiguration): BrainResponse
    fun post(configuration: NovaBrainConfiguration, payload: ByteArray, assertMaySend: () -> Unit): BrainResponse
    fun gatewayHealth(origin: String): BrainResponse
}

internal class IntelligenceRequest(
    val question: IntelligenceQuestion,
    val provider: AssistantProvider? = null,
    val choice: AssistantProviderChoice? = null,
    private val transport: IntelligenceRequestTransport? = null,
) {
    private val cancelled = AtomicBoolean()
    private val connection = AtomicReference<HttpsURLConnection?>()
    val active: Boolean get() = !cancelled.get()

    fun cancel() {
        cancelled.set(true)
        connection.getAndSet(null)?.let { current ->
            // A blocking HTTPS read must not delay dismissal or run on the UI thread.
            thread(name = "nova-stop-assistant", isDaemon = true) { runCatching { current.disconnect() } }
        }
    }

    private fun track(current: HttpsURLConnection?) {
        connection.set(current)
        if (current != null && !active) throw CancellationException()
    }

    fun execute(
        read: () -> NovaBrainConfiguration?,
        allowed: () -> Boolean,
        client: IntelligenceCloud = transport?.let { wire ->
            // Substitution is restricted to raw replies and writes. Keep the
            // production budget policy and exact response parser.
            IntelligenceCloud(get = wire::get, post = wire::post, gatewayHealth = wire::gatewayHealth)
        } ?: IntelligenceCloud(
            get = { requestTrackedIntelligence(it, track = ::track) },
            post = { config, body, check -> requestTrackedIntelligence(config, body, check, ::track) },
            gatewayHealth = { requestGatewayHealth(it, ::track) },
        ),
        approvedText: String = question.text,
    ): IntelligenceExchange {
        fun failure(reason: String) = IntelligenceExchange(question.text, reason, providerChoice = choice)
        if (!active || !allowed()) throw CancellationException()
        val effectiveProvider = provider ?: AssistantProvider.NOVA_BRAIN
        if (choice != null && choice.provider != effectiveProvider) {
            return failure("The AI provider or connection changed. Review the question again.")
        }
        if (provider == AssistantProvider.LOCAL_ONLY) return failure("Local-only is active.")
        if (choice?.manualAccess?.allowsReview() == false) return failure("Manual cloud questions are denied for this provider. Review AI provider settings.")
        val title = effectiveProvider.title
        val configuration = read() ?: return failure("$title is disconnected. Configure it in Settings. Local commands are available.")
        if (!question.bind(configuration.origin, choice, approvedText, effectiveProvider)) {
            return failure("The approved question or AI connection changed. Start a new question.")
        }
        fun permitted() = active && read() == configuration && allowed() && active
        return try {
            val status = client.status(configuration, provider) {
                if (!permitted()) throw CancellationException()
            }
            status.unavailableFor(provider)?.let { return failure(it) }
            if (approvedText.length > status.contextLimit) {
                return failure("This server cannot accept that much context. Select fewer messages or send a question by itself.")
            }
            val answer = client.ask(configuration, approvedText, true, question.id, status, ::permitted)
            if (!permitted()) throw CancellationException()
            IntelligenceExchange(question.text, answer, cloud = true, providerChoice = choice)
        } catch (missing: IntelligenceRouteUnavailable) {
            failure(if (provider == AssistantProvider.OPENAI_GATEWAY)
                "The assistant route is unavailable on the configured OpenAI gateway." else checkNotNull(missing.message))
        } catch (error: CloudTeacherException) {
            failure(error.failure.userMessage)
        }
    }
}

internal fun assistantConversationFollowUp(
    question: String, previous: List<Pair<String, String>>, limit: Int,
): String {
    val header = "Previous Nova exchanges (context only):\n"
    val current = "\nNew question: " + question
    val room = limit - header.length - current.length
    if (previous.isEmpty() || room < 80) return question
    val recent = previous.takeLast(minOf(4, room / 80))
    val share = (room - recent.size + 1) / recent.size
    val excerpts = recent.joinToString("\n") { (owner, nova) ->
        val ownerExcerpt = owner.take(share / 2).trimEnd(Char::isHighSurrogate)
        val prefix = "Owner: $ownerExcerpt\nNova: "
        prefix + nova.take(share - prefix.length).trimEnd(Char::isHighSurrogate)
    }
    return header + excerpts + current
}
