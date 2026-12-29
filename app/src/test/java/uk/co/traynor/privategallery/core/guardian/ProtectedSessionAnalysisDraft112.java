package uk.co.traynor.privategallery.core.guardian;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * TEST-ONLY review proposal. This cannot read captures, credentials or provider
 * bodies, trigger requests, change a session or authorize a production dispatcher.
 * The existing GuardianMessageAnalysisScheduler continues to deny active Sanctuary.
 * A production design would require an independently reviewed atomic encrypted
 * claim/receipt transaction and its own consent UI and transport gate.
 */
final class ProtectedSessionAnalysisDraft112 {
    private static final long MINUTE = 60_000L;
    // Provisional synthetic limits, not production policy or user-approved settings.
    private static final long MAX_CAPTURE_AGE = 5 * MINUTE;
    static final int HARD_REQUEST_LIMIT = 8;
    private static final int MAX_SOURCE_KEYS = 16;

    // All identifiers are synthetic opaque digests; no bodies, sender or credentials.
    record Binding(String session, int boot, long sessionStarted, long sessionExpires,
                   String protectionProfile, String ownerProfile, String account,
                   String conversation, String provider, String selectionRevision,
                   String connectionRevision, String automaticConsentRevision,
                   String separateConsentRevision) {
        boolean valid(long now) {
            return sessionStarted >= 0 && sessionStarted <= now && now < sessionExpires &&
                sessionExpires - sessionStarted <= 120 * MINUTE && boot >= 0 &&
                digest(session) && digest(protectionProfile) && digest(ownerProfile) &&
                digest(account) && digest(conversation) && digest(provider) &&
                digest(selectionRevision) && digest(connectionRevision) &&
                digest(automaticConsentRevision) && digest(separateConsentRevision);
        }
        @Override public String toString() { return "Binding(redacted)"; }
    }

    // Separate consent is not inferred from standard cloud consent or a previous session.
    record Grant(Binding binding, boolean explicitSeparateApproval, boolean ownerAuthenticated,
                 long approvedAt, long expires, int requestLimit) {
        boolean valid(long now) {
            return binding != null && binding.valid(now) && explicitSeparateApproval &&
                ownerAuthenticated && approvedAt >= binding.sessionStarted && approvedAt <= now &&
                expires > now && expires <= binding.sessionExpires &&
                requestLimit > 0 && requestLimit <= HARD_REQUEST_LIMIT;
        }
        @Override public String toString() { return "Grant(redacted)"; }
    }

    enum SessionType { NONE, ADAPTIVE, MANUAL, OTHER }
    record Runtime(Binding current, SessionType sessionType, boolean grantStillCurrent,
                   boolean originalAutomaticScopeCurrent, boolean captureEnabled,
                   boolean listenerConnected, boolean userUnlocked, boolean deviceUnlocked,
                   boolean interactive, boolean normalEnvironment, boolean privateAccessAllowed,
                   boolean otherProtectionActive, boolean ownerPreviewActive,
                   boolean providerAvailable, boolean budgetAvailable) {
        boolean privacyValid(Grant grant, long now) {
            return grant != null && grant.valid(now) && grant.binding.equals(current) &&
                sessionType == SessionType.ADAPTIVE && grantStillCurrent &&
                originalAutomaticScopeCurrent && captureEnabled && listenerConnected &&
                userUnlocked && deviceUnlocked && interactive && normalEnvironment &&
                privateAccessAllowed && !otherProtectionActive && !ownerPreviewActive;
        }
        // Provider availability and allowance gate new synthetic claims only; the
        // final allowed request can exhaust funds and still be settled safely.
        boolean admissionValid(Grant grant, long now) {
            return privacyValid(grant, now) && providerAvailable && budgetAvailable;
        }
        @Override public String toString() { return "Runtime(redacted)"; }
    }

    record Candidate(String capture, Set<String> sourceKeys, String ownerProfile, String account,
                     String conversation, long capturedAt, boolean verifiedProvenance,
                     boolean newIncoming, boolean complete, boolean contentEligible,
                     boolean originalEligible, boolean held, boolean cooling, boolean concealed,
                     boolean hidden, boolean sensitive, boolean paused, boolean protectedRow,
                     boolean ownerDisagreed) {
        Candidate {
            sourceKeys = sourceKeys == null ? Set.of() : Set.copyOf(sourceKeys);
        }
        boolean valid(Grant grant, long now) {
            Binding binding = grant.binding;
            return digest(capture) && !sourceKeys.isEmpty() && sourceKeys.size() <= MAX_SOURCE_KEYS &&
                sourceKeys.contains(capture) && sourceKeys.stream().allMatch(ProtectedSessionAnalysisDraft112::digest) &&
                binding.ownerProfile.equals(ownerProfile) && binding.account.equals(account) &&
                binding.conversation.equals(conversation) &&
                capturedAt > grant.approvedAt && capturedAt > binding.sessionStarted &&
                capturedAt <= now && now - capturedAt <= MAX_CAPTURE_AGE &&
                verifiedProvenance && newIncoming && complete && contentEligible && originalEligible &&
                !held && !cooling && !concealed && !hidden && !sensitive && !paused &&
                !protectedRow && !ownerDisagreed;
        }
        @Override public String toString() { return "Candidate(redacted)"; }
    }

    // Includes aliases across native/What's Up sources and ordinary claims/receipts.
    // Missing ledger snapshot means deny, never assume no outstanding charge.
    record ExistingLedger(Set<String> handledOrClaimedSourceKeys, boolean exactCurrentSnapshot) {
        ExistingLedger {
            handledOrClaimedSourceKeys = handledOrClaimedSourceKeys == null ? null :
                Set.copyOf(handledOrClaimedSourceKeys);
        }
        boolean valid() { return exactCurrentSnapshot && handledOrClaimedSourceKeys != null &&
            handledOrClaimedSourceKeys.stream().allMatch(ProtectedSessionAnalysisDraft112::digest); }
        @Override public String toString() { return "ExistingLedger(redacted)"; }
    }

    enum Outcome { DENIED, SYNTHETIC_CLAIM_RECORDED, SYNTHETIC_RECEIPT_RECORDED, UNCONFIRMED }
    private enum State { CLAIMED, SETTLED, UNCONFIRMED }
    private record Claim(Candidate candidate, State state) {}

    // This is only an in-memory synthetic ledger. Do not replace the real encrypted ledger with it.
    private final Grant grant;
    private final Map<String, Claim> claims = new HashMap<>();
    private final Set<String> reservedKeys = new HashSet<>();
    private ProtectedSessionAnalysisDraft112(Grant grant) { this.grant = grant; }

    /** Test fixture opening a logically new grant; production must atomically ensure
     * that this consent identity has never existed in its encrypted ledger. */
    static ProtectedSessionAnalysisDraft112 newSyntheticGrant(Grant grant) {
        return new ProtectedSessionAnalysisDraft112(grant);
    }
    private record Snapshot(Grant grant, Map<String, Claim> claims, Set<String> reservedKeys) {}
    synchronized ProtectedSessionAnalysisDraft112 simulateRestart(Grant expected) {
        Snapshot snapshot = new Snapshot(grant, Map.copyOf(claims), Set.copyOf(reservedKeys));
        if (expected == null || !expected.equals(snapshot.grant)) return null;
        ProtectedSessionAnalysisDraft112 restored = new ProtectedSessionAnalysisDraft112(expected);
        // Process interruption leaves in-flight reservations unconfirmed, not retryable.
        snapshot.claims.forEach((id, claim) -> restored.claims.put(id,
            claim.state == State.CLAIMED ? new Claim(claim.candidate, State.UNCONFIRMED) : claim));
        restored.reservedKeys.addAll(snapshot.reservedKeys);
        return restored;
    }

    synchronized Outcome syntheticClaim(Runtime runtime, Candidate candidate, ExistingLedger existing, long now) {
        if (runtime == null || !runtime.admissionValid(grant, now) || candidate == null ||
            !candidate.valid(grant, now) || existing == null || !existing.valid() ||
            claims.size() >= grant.requestLimit || candidate.sourceKeys.stream()
            .anyMatch(key -> reservedKeys.contains(key) || existing.handledOrClaimedSourceKeys.contains(key)))
            return Outcome.DENIED;
        // Reserve before simulation; all aliases remain consumed even on uncertain settlement.
        claims.put(candidate.capture, new Claim(candidate, State.CLAIMED));
        reservedKeys.addAll(candidate.sourceKeys);
        return Outcome.SYNTHETIC_CLAIM_RECORDED;
    }

    synchronized Outcome syntheticSettlement(Runtime runtime, Candidate candidate, long now,
                                              boolean syntheticDecisiveResult,
                                              boolean syntheticUsageSettled) {
        Claim claim = candidate == null ? null : claims.get(candidate.capture);
        if (claim == null || claim.state != State.CLAIMED) return Outcome.DENIED;
        if (runtime == null || !runtime.privacyValid(grant, now) || !candidate.equals(claim.candidate) ||
            !candidate.valid(grant, now) || !syntheticDecisiveResult || !syntheticUsageSettled) {
            // Preserve prior claim; no retry, no decision, no saving a false safe assessment.
            claims.put(claim.candidate.capture, new Claim(claim.candidate, State.UNCONFIRMED));
            return Outcome.UNCONFIRMED;
        }
        claims.put(candidate.capture, new Claim(candidate, State.SETTLED));
        return Outcome.SYNTHETIC_RECEIPT_RECORDED;
    }

    synchronized int syntheticClaimsCount() { return claims.size(); }

    private static boolean digest(String value) { return value != null && value.matches("[a-f0-9]{64}"); }
}
