package uk.co.traynor.privategallery.intelligence

import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection
import kotlin.concurrent.thread
import uk.co.traynor.privategallery.core.brain.CloudTeacherException
import uk.co.traynor.privategallery.core.brain.NovaBrainConfiguration

/** Never retain credentials, the transcript or private tool results in a retry. */
internal class IntelligenceQuestion(val text: String, val id: String = UUID.randomUUID().toString()) {
    private val endpoint = AtomicReference<String?>()
    fun bind(origin: String): Boolean = endpoint.compareAndSet(null, origin) || endpoint.get() == origin
}

internal class IntelligenceRequest(val question: IntelligenceQuestion) {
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
        client: IntelligenceCloud = IntelligenceCloud(
            get = { requestTrackedIntelligence(it, track = ::track) },
            post = { config, body, check -> requestTrackedIntelligence(config, body, check, ::track) },
        ),
        approvedText: String = question.text,
    ): IntelligenceExchange {
        fun failure(reason: String) = IntelligenceExchange(question.text, reason)
        if (!active || !allowed()) throw CancellationException()
        val configuration = read() ?: return failure("Cloud is disconnected. Configure Nova Brain in Settings. Local commands are available.")
        if (!question.bind(configuration.origin)) return failure("Nova Brain changed. Start a new question to use this server.")
        fun permitted() = active && allowed() && read() == configuration
        return try {
            if (!permitted()) throw CancellationException()
            val status = client.status(configuration)
            status.unavailableMessage?.let { return failure(it) }
            if (approvedText.length > status.contextLimit) {
                return failure("This server cannot accept that much context. Select fewer messages or send a question by itself.")
            }
            val answer = client.ask(configuration, approvedText, true, question.id, status, ::permitted)
            if (!permitted()) throw CancellationException()
            IntelligenceExchange(question.text, answer, cloud = true)
        } catch (missing: IntelligenceRouteUnavailable) {
            failure(checkNotNull(missing.message))
        } catch (error: CloudTeacherException) {
            failure(error.failure.userMessage)
        }
    }
}

internal fun assistantFollowUp(question: String, previous: Pair<String, String>?, limit: Int): String {
    val header = "Previous Nova exchange (context only):\n"
    val current = "\nNew question: " + question
    val room = limit - header.length - current.length
    if (previous == null || room < 80) return question
    val context = "Owner: ${previous.first}\nNova: ${previous.second}"
    return header + context.take(room).trimEnd(Char::isHighSurrogate) + current
}
