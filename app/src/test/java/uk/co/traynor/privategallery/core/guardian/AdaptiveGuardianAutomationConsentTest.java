package uk.co.traynor.privategallery.core.guardian;

public final class AdaptiveGuardianAutomationConsentTest {
    private static final long NOW = 1_000_000L;
    private static final long ELAPSED = 10_000L;
    private static final AdaptiveGuardianAutomationConsent.Scope MAIN =
            AdaptiveGuardianAutomationConsent.Scope.MAIN_WHATSAPP_ONLY;
    private static AdaptiveGuardianPolicy.Input row(String id, String account, long profile,
            AdaptiveGuardianPolicy.Assessment assessment, boolean partial, boolean reviewed, long time) {
        return new AdaptiveGuardianPolicy.Input(
                new AdaptiveGuardianPolicy.Source(id.repeat(64), "com.whatsapp", account, profile, "person-key:example"),
                assessment, true, true, partial, reviewed, time, time, NOW, 42, 60);
    }
    private static AdaptiveGuardianAutomationConsent.Grant arm() {
        return AdaptiveGuardianAutomationConsent.arm(MAIN, 42, 60, ELAPSED, 3_600_000, true, true, true);
    }
    @org.junit.Test public void consentNeverEscalatesOrCrossesProfilesAndIsSingleUse() {
        var high = AdaptiveGuardianPolicy.Assessment.HIGH;
        var threat = AdaptiveGuardianPolicy.Assessment.THREAT_LIKE;
        var valid = row("a", "MAIN_WHATSAPP", 42, high, false, false, NOW);
        require(arm() != null);
        require(AdaptiveGuardianAutomationConsent.arm(MAIN, 42, 60, ELAPSED, 1, false, true, true) == null);
        require(AdaptiveGuardianAutomationConsent.arm(MAIN, 42, 60, ELAPSED, 1, true, true, false) == null);
        require(AdaptiveGuardianAutomationConsent.arm(MAIN, 42, 61, ELAPSED, 1, true, true, true) == null);
        require(AdaptiveGuardianAutomationConsent.arm(MAIN, 42, 60, ELAPSED, Long.MAX_VALUE, true, true, true) == null);
        var grant = arm();
        require(!AdaptiveGuardianAutomationConsent.claim(grant, row("a", "DUAL_MESSENGER", 43, high, false, false, NOW), ELAPSED+1, true, true, true));
        require(!AdaptiveGuardianAutomationConsent.claim(grant, row("a", "MAIN_WHATSAPP", 42, threat, false, false, NOW), ELAPSED+1, true, true, true));
        require(!AdaptiveGuardianAutomationConsent.claim(grant, row("a", "MAIN_WHATSAPP", 42, high, true, false, NOW), ELAPSED+1, true, true, true));
        require(!AdaptiveGuardianAutomationConsent.claim(grant, row("a", "MAIN_WHATSAPP", 42, high, false, true, NOW), ELAPSED+1, true, true, true));
        require(!AdaptiveGuardianAutomationConsent.claim(grant, row("a", "MAIN_WHATSAPP", 42, high, false, false, NOW-300_001), ELAPSED+1, true, true, true));
        require(!AdaptiveGuardianAutomationConsent.claim(grant, valid, ELAPSED+1, true, true, false));
        require(AdaptiveGuardianAutomationConsent.claim(grant, valid, ELAPSED+1, true, true, true));
        require(!AdaptiveGuardianAutomationConsent.claim(grant, valid, ELAPSED+2, true, true, true));
        require(AdaptiveGuardianAutomationConsent.validAtCommit(grant, valid, ELAPSED+2, true, true, true));
        require(!AdaptiveGuardianAutomationConsent.validAtCommit(grant, row("b", "MAIN_WHATSAPP", 42, high, false, false, NOW), ELAPSED+2, true, true, true));
        require(!AdaptiveGuardianAutomationConsent.validAtCommit(grant, valid, ELAPSED+2, true, true, true));
        grant = arm();
        require(AdaptiveGuardianAutomationConsent.claim(grant, valid, ELAPSED+1, true, true, true));
        AdaptiveGuardianAutomationConsent.revoke(grant);
        require(!AdaptiveGuardianAutomationConsent.validAtCommit(grant, valid, ELAPSED+2, true, true, true));
        grant = AdaptiveGuardianAutomationConsent.arm(MAIN, 42, 60, ELAPSED, 2, true, true, true);
        require(!AdaptiveGuardianAutomationConsent.claim(grant, valid, ELAPSED+2, true, true, true));
        require(!AdaptiveGuardianAutomationConsent.claim(grant, valid, ELAPSED, true, true, true));
        var inApp = AdaptiveGuardianAutomationConsent.arm(
            AdaptiveGuardianAutomationConsent.Scope.WHATS_UP_MAIN_ROWS_ONLY, 42, 60, ELAPSED, 3000, true, true, true);
        require(AdaptiveGuardianAutomationConsent.claim(inApp,
            row("a", "MAIN_WHATSAPP", 42, threat, false, false, NOW), ELAPSED+1, true, true, true));
        require(AdaptiveGuardianAutomationConsent.isVerifiedMainRow(42, "com.whatsapp", "MAIN_WHATSAPP", 42));
        require(!AdaptiveGuardianAutomationConsent.isVerifiedMainRow(42, "com.whatsapp", "DUAL_MESSENGER", 43));
        require(!AdaptiveGuardianAutomationConsent.isVerifiedMainRow(42, "com.whatsapp", null, 42));
        require(!AdaptiveGuardianAutomationConsent.isVerifiedMainRow(42, "com.whatsapp", "MAIN_WHATSAPP", 43));
        require(!AdaptiveGuardianAutomationConsent.isVerifiedMainRow(42, "com.facebook.orca", "MAIN_WHATSAPP", 42));
        var launch = AdaptiveGuardianAutomationConsent.arm(
            AdaptiveGuardianAutomationConsent.Scope.WHATS_UP_ROWS_AND_NOVA_MAIN_LAUNCH,
            42, 60, ELAPSED, 3000, true, true, true);
        require(AdaptiveGuardianAutomationConsent.claim(launch, valid, ELAPSED+1, true, true, true));
        require(AdaptiveGuardianAutomationConsent.isVerifiedPersonalNovaTarget(42, 42, "com.whatsapp", true));
        require(!AdaptiveGuardianAutomationConsent.isVerifiedPersonalNovaTarget(42, 42, "com.whatsapp", false));
        require(!AdaptiveGuardianAutomationConsent.isVerifiedPersonalNovaTarget(42, 43, "com.whatsapp", true));
        require(!AdaptiveGuardianAutomationConsent.isVerifiedPersonalNovaTarget(42, 42, "com.whatsapp.w4b", true));
        require(!AdaptiveGuardianAutomationConsent.isVerifiedPersonalNovaTarget(42, 42, "com.android.dialer", true));
        for (var scope : new AdaptiveGuardianAutomationConsent.Scope[]{
                AdaptiveGuardianAutomationConsent.Scope.WHATS_UP_ROWS_AND_QUIET_NOVA_NOTICES,
                AdaptiveGuardianAutomationConsent.Scope.WHATS_UP_ROWS_LAUNCH_AND_QUIET_NOVA_NOTICES}) {
            var quiet = AdaptiveGuardianAutomationConsent.arm(scope, 42, 60, ELAPSED, 3000, true, true, true);
            require(!AdaptiveGuardianAutomationConsent.claim(quiet,
                row("a", "DUAL_MESSENGER", 43, high, false, false, NOW), ELAPSED+1, true, true, true));
            require(AdaptiveGuardianAutomationConsent.claim(quiet, valid, ELAPSED+1, true, true, true));
            AdaptiveGuardianAutomationConsent.revoke(quiet);
            require(!AdaptiveGuardianAutomationConsent.validAtCommit(quiet, valid, ELAPSED+2, true, true, true));
        }
        grant=arm();
        require(!AdaptiveGuardianAutomationConsent.claim(grant, valid, ELAPSED+1, false, true, true));
        require(!AdaptiveGuardianAutomationConsent.claim(grant, valid, ELAPSED+1, true, true, true));
    }
    private static void require(boolean value) {
        if (!value) throw new AssertionError("Guardian automation consent policy failed");
    }
}
