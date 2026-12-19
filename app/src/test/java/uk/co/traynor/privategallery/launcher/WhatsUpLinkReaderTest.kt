package uk.co.traynor.privategallery.launcher

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test

class WhatsUpLinkReaderTest {
    @Test fun parsersMustAgreeOnHttpsOrigin() {
        assertEquals("example.com", whatsUpNetworkUrl("https://example.com/path")?.host)
        assertEquals("example.com", whatsUpNetworkUrl("HTTPS://EXAMPLE.COM:443")?.host)
        listOf(
            "https://example.com@evil.com/path", "https://example.com\\@evil.com/path",
            "https://example.com:8443/", "https://127.0.0.1/", "https://host.local/",
            "https://[::ffff:127.0.0.1]/", "http://example.com", "intent://example.com",
            "https://example.com/\u202e"
        ).forEach { value -> assertNull(value, whatsUpNetworkUrl(value)) }
    }

    @Test fun deniedOrInvalidRequestNeverTouchesTransport() = runBlocking {
        var requests = 0
        val transport: suspend (String) -> WhatsUpLinkResult = {
            requests++
            WhatsUpLinkResult.Page("Synthetic")
        }
        assertNull(authorizedWhatsUpLinkRead(WhatsUpLinkSelection("id", "body", "https://example.com/a"),
            { false }, transport))
        assertNull(authorizedWhatsUpLinkRead(WhatsUpLinkSelection("id", "body", "http://example.com/a"),
            { true }, transport))
        assertEquals(0, requests)
    }

    @Test fun sourceRevocationDiscardsResultAndAuthorizedRequestReturnsIt() = runBlocking {
        var allowed = true
        var requests = 0
        val selection = WhatsUpLinkSelection("id", "body", "https://example.com/a")
        val result = authorizedWhatsUpLinkRead(selection, { allowed }) {
            requests++
            allowed = false // Simulate lock/source change while request runs.
            WhatsUpLinkResult.Page("Synthetic response must not be shown")
        }
        assertNull(result)
        assertEquals(1, requests)
        allowed = true
        assertEquals(WhatsUpLinkResult.Page("Synthetic allowed response"),
            authorizedWhatsUpLinkRead(selection, { allowed }) {
                requests++
                WhatsUpLinkResult.Page("Synthetic allowed response")
            })
        assertEquals(2, requests)
    }
    @Test fun readerDisposalCancelsInFlightTransport() = runBlocking {
        var started = false
        var cancelled = false
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            authorizedWhatsUpLinkRead(WhatsUpLinkSelection("id", "body", "https://example.com/a"), { true }) {
                started = true
                try { awaitCancellation() } finally { cancelled = true }
            }
            fail("Cancelled reader must not publish a result")
        }
        assertTrue(started)
        job.cancelAndJoin()
        assertTrue(cancelled)
    }
}
