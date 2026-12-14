package uk.co.traynor.privategallery.launcher

/** Keeps one verified system result while the reader's own window regains authority. */
internal class WhatsUpProofHandoff {
    private var expiresAt = 0L
    private var readySince: Long? = null

    fun offer(now: Long) {
        expiresAt = now + 3_000L
        readySince = null
    }

    fun clear() {
        expiresAt = 0L
        readySince = null
    }

    fun advance(now: Long, allowed: Boolean, foreground: Boolean): Outcome {
        if (expiresAt == 0L) return Outcome.IDLE
        if (!allowed || now >= expiresAt) {
            clear()
            return Outcome.DISCARDED
        }
        if (!foreground) {
            readySince = null
            return Outcome.WAITING
        }
        val since = readySince ?: now.also { readySince = it }
        if (now - since < 32L) return Outcome.WAITING
        clear()
        return Outcome.ACCEPTED
    }

    enum class Outcome { IDLE, WAITING, ACCEPTED, DISCARDED }
}
