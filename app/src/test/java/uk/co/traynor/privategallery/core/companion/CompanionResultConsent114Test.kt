package uk.co.traynor.privategallery.core.companion

import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.companion.CompanionCloudConsentPolicy.Mode
import uk.co.traynor.privategallery.core.companion.CompanionCloudConsentPolicy.Snapshot
import uk.co.traynor.privategallery.core.companion.CompanionCloudConsentPolicy.Status

class CompanionResultConsent114Test {
    private val policy = CompanionCloudConsentPolicy
    private val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY,
        "7c0f793e-297a-4db3-8fcb-f4dcf820059e", "8ceffa55-0e31-4ca6-b489-e3abc54a5a10")
    private val scope = CompanionConsentScope.CAPTURED_CONTEXT
    private val authority = "3:31aa0d42-7b4a-4c98-8a22-f09f4e93e120:" + "a".repeat(64)
    private val boot = 4
    private val start = 100_000L
    private val general = Snapshot(checkNotNull(policy.newRecord(Mode.ALWAYS_ALLOW, choice, start, boot)))
    private val captured = Snapshot(checkNotNull(policy.newRecord(Mode.ALLOW_ONE_HOUR, choice, start, boot, scope, authority)))

    private fun current(g: Snapshot = general, c: Snapshot = captured, elapsed: Long = start,
                        sourceAuthority: String = authority): CompanionResultConsent =
        CompanionResultConsent(g, policy.status(g, choice, elapsed, boot),
            c, policy.status(c, choice, elapsed, boot, scope, sourceAuthority))

    @Test fun expiryRetiresResultEvenThoughGrantRecordHasNotChanged() {
        val expires = start + policy.HOUR_MILLIS
        val approved = current(elapsed = expires - 1)
        val expired = current(elapsed = expires)
        assertEquals(Status.ALLOW_ONE_HOUR, approved.capturedStatus)
        assertTrue(approved.matches(current(elapsed = expires - 1)))
        assertEquals(approved.captured, expired.captured)
        assertEquals(Status.FRESH_CONSENT_REQUIRED, expired.capturedStatus)
        assertFalse(approved.matches(expired))
    }

    @Test fun revokeAndRegrantNeverReviveResultForOldRevision() {
        val approved = current()
        val revoked = Snapshot(checkNotNull(policy.newRecord(Mode.REVOKED, choice, start, boot)))
        assertEquals(Status.REVOKED, current(g = revoked).generalStatus)
        assertFalse(approved.matches(current(g = revoked)))
        val replacement = Snapshot(checkNotNull(policy.newRecord(Mode.ALWAYS_ALLOW, choice, start, boot)))
        assertEquals(Status.ALWAYS_ALLOW, current(g = replacement).generalStatus)
        assertFalse(approved.matches(current(g = replacement)))
    }

    @Test fun changedSourceAuthorityAndUnavailableConsentRetireResult() {
        val approved = current()
        assertFalse(approved.matches(current(sourceAuthority = authority.replace("a".repeat(64), "b".repeat(64)))))
        assertFalse(approved.matches(current(c = policy.unavailable)))
    }
}
