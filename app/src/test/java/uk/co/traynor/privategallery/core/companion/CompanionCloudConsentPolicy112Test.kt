package uk.co.traynor.privategallery.core.companion

import org.junit.Assert.*
import org.junit.Test
import uk.co.traynor.privategallery.core.brain.AssistantProvider
import uk.co.traynor.privategallery.core.brain.AssistantProviderChoice
import uk.co.traynor.privategallery.core.brain.ManualAssistantAccessPolicy
import uk.co.traynor.privategallery.core.companion.CompanionCloudConsentPolicy.Mode
import uk.co.traynor.privategallery.core.companion.CompanionCloudConsentPolicy.Status
import uk.co.traynor.privategallery.core.companion.CompanionCloudConsentPolicy.Snapshot

class CompanionCloudConsentPolicy112Test {
    private val p = CompanionCloudConsentPolicy
    private val choice = AssistantProviderChoice(AssistantProvider.OPENAI_GATEWAY,
        "7c0f793e-297a-4db3-8fcb-f4dcf820059e", "8ceffa55-0e31-4ca6-b489-e3abc54a5a10")
    @Test fun absentAndOneShotRequireExactReview() {
        assertEquals(Status.ASK_EVERY_TIME, p.status(p.absent, choice, 10L, 1))
        assertTrue(p.canReview(Status.ASK_EVERY_TIME))
        assertNull(p.newRecord(Mode.ALLOW_ONCE, choice, 10L, 1))
    }
    @Test fun preciseHourExpiresAndRebootInvalidatesIt() {
        val record = p.newRecord(Mode.ALLOW_ONE_HOUR, choice, 100L, 7)!!
        val saved = Snapshot(record)
        assertEquals(Status.ALLOW_ONE_HOUR, p.status(saved, choice, 100L + p.HOUR_MILLIS - 1, 7))
        assertEquals(Status.FRESH_CONSENT_REQUIRED, p.status(saved, choice, 100L + p.HOUR_MILLIS, 7))
        assertEquals(Status.FRESH_CONSENT_REQUIRED, p.status(saved, choice, 101L, 8))
        assertNull(p.newRecord(Mode.ALLOW_ONE_HOUR, choice, 100L, -1))
    }
    @Test fun alwaysIsBoundToProviderSelectionConnectionAndAccess() {
        val record = p.newRecord(Mode.ALWAYS_ALLOW, choice, 100L, 7)!!
        val saved = Snapshot(record)
        assertEquals(Status.ALWAYS_ALLOW, p.status(saved, choice, Long.MAX_VALUE, 8))
        val revised = "9a1b793e-297a-4db3-8fcb-f4dcf820059e"
        for (changed in listOf(choice.copy(selectionRevision = revised), choice.copy(connectionRevision = revised),
                choice.copy(provider = AssistantProvider.NOVA_BRAIN)))
            assertEquals(Status.FRESH_CONSENT_REQUIRED, p.status(saved, changed, 200L, 7))
        val deny = choice.copy(manualAccess = ManualAssistantAccessPolicy.fresh(ManualAssistantAccessPolicy.Decision.DENY))
        assertEquals(Status.PROVIDER_BLOCKED, p.status(saved, deny, 200L, 7))
        assertNull(p.newRecord(Mode.ALWAYS_ALLOW, deny, 100L, 7))
        assertNull(p.newRecord(Mode.ALWAYS_ALLOW, choice.copy(connectionRevision = null), 100L, 7))
    }
    @Test fun capturedConsentIsEncryptedUnderSeparateDisclosureScopeAndAuthorityBinding() {
        val scope = CompanionConsentScope.CAPTURED_CONTEXT
        val authority = "3:31aa0d42-7b4a-4c98-8a22-f09f4e93e120:" + "a".repeat(64)
        val changedPolicy = authority.replace("f09f4e93e120", "f09f4e93e121")
        val changedSources = authority.substringBeforeLast(':') + ":" + "b".repeat(64)
        val legacy = p.newRecord(Mode.ALWAYS_ALLOW, choice, 100L, 7)!!
        assertEquals(Status.FRESH_CONSENT_REQUIRED, p.status(Snapshot(legacy), choice, 100L, 7, scope, authority))
        assertEquals(p.unavailable, p.decode(p.encode(legacy), legacy.revision, scope))
        assertNull(p.newRecord(Mode.ALWAYS_ALLOW, choice, 100L, 7, scope))
        val scoped = p.newRecord(Mode.ALWAYS_ALLOW, choice, 100L, 7, scope, authority)!!
        val encoded = p.encode(scoped, scope)
        val saved = p.decode(encoded, scoped.revision, scope)
        assertEquals(Snapshot(scoped), saved)
        assertEquals(p.unavailable, p.decode(encoded, scoped.revision))
        assertEquals(Status.ALWAYS_ALLOW, p.status(saved, choice, 100L, 7, scope, authority))
        assertEquals(Status.FRESH_CONSENT_REQUIRED, p.status(saved, choice, 100L, 7, scope, authority.replaceFirst("3:", "4:")))
        assertEquals(Status.FRESH_CONSENT_REQUIRED, p.status(saved, choice, 100L, 7, scope, changedPolicy))
        assertEquals(Status.FRESH_CONSENT_REQUIRED, p.status(saved, choice, 100L, 7, scope, changedSources))
        assertEquals(Status.FRESH_CONSENT_REQUIRED, p.status(saved, choice, 100L, 7, scope, null))
    }

    @Test fun oldCapturedScopeDecodesButRequiresFreshExplicitBroaderConsent() {
        val scope = CompanionConsentScope.CAPTURED_CONTEXT
        val authority = "3:31aa0d42-7b4a-4c98-8a22-f09f4e93e120:" + "a".repeat(64)
        val oldMaterial = listOf(scope.id + "|" + authority, choice.provider.name,
            choice.selectionRevision, choice.connectionRevision, choice.manualAccess.decision()!!.name,
            choice.manualAccess.revision() ?: "-").joinToString("|")
        val oldBinding = java.security.MessageDigest.getInstance("SHA-256")
            .digest(oldMaterial.toByteArray(Charsets.US_ASCII)).joinToString("") { "%02x".format(it.toInt() and 255) }
        val renewed = p.newRecord(Mode.ALWAYS_ALLOW, choice, 100L, 7, scope, authority)!!
        val old = renewed.copy(binding = oldBinding)
        val decoded = p.decode(p.encode(old, scope), old.revision, scope)
        assertEquals(Snapshot(old), decoded)
        assertEquals(Status.FRESH_CONSENT_REQUIRED, p.status(decoded, choice, 100L, 7, scope, authority))
        assertEquals(Status.ALWAYS_ALLOW, p.status(Snapshot(renewed), choice, 100L, 7, scope, authority))
    }

    @Test fun revokedAndMissingOrMismatchedRecordsFailClosed() {
        val record = p.newRecord(Mode.REVOKED, null, 0L, -1)!!
        val bytes = p.encode(record)
        val decoded = p.decode(bytes, record.revision)
        assertEquals(Snapshot(record), decoded)
        assertEquals(Status.REVOKED, p.status(decoded, choice, 10L, 1))
        for (broken in listOf(p.decode(bytes, null), p.decode(null, record.revision),
            p.decode(bytes, "9a1b793e-297a-4db3-8fcb-f4dcf820059e"),
            p.decode(bytes.toString(Charsets.US_ASCII).replace(Mode.REVOKED.name, Mode.ALLOW_ONCE.name).toByteArray(), record.revision))) {
            assertEquals(Status.UNAVAILABLE, p.status(broken, choice, 10L, 1))
            assertFalse(p.canReview(p.status(broken, choice, 10L, 1)))
        }
        assertFalse(p.canReview(Status.REVOKED))
    }

    @Test fun distinctPrivateDomainsNeverGrantCapturedOrOtherDomains() {
        val domains = listOf(CompanionConsentScope.GUARDIAN_SUMMARY, CompanionConsentScope.PRIMARY_REMINDERS,
            CompanionConsentScope.PRIMARY_TASKS, CompanionConsentScope.PRIMARY_CALENDAR, CompanionConsentScope.PRIMARY_NOTES)
        for (domain in domains) {
            val record = p.newRecord(Mode.ALWAYS_ALLOW, choice, 100L, 7, domain, "3")!!
            val saved = p.decode(p.encode(record, domain), record.revision, domain)
            assertEquals(Status.ALWAYS_ALLOW, p.status(saved, choice, 100L, 7, domain, "3"))
            assertEquals(Status.FRESH_CONSENT_REQUIRED, p.status(saved, choice, 100L, 7, domain, "4"))
            assertFalse(domain.allowsAutomatic("ALWAYS_ALLOW", true))
            assertNull(p.newRecord(Mode.ALWAYS_ALLOW, choice, 100L, 7, domain, null))
            for (other in CompanionConsentScope.values().filterNot { it == domain })
                assertEquals(p.unavailable, p.decode(p.encode(record, domain), record.revision, other))
            val retired = p.newRecord(Mode.REVOKED, choice, 100L, 7, domain)!!
            assertEquals(Status.REVOKED, p.status(Snapshot(retired), choice, 100L, 7, domain, "3"))
        }
    }
}
