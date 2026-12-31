package uk.co.traynor.privategallery.core.guardian

import org.junit.Assert.*
import org.junit.Test

class GuardianCapturePolicyTest {
    @Test fun dismissalTestRetriesOnlyTheOriginalKeyUntilItFinishes() {
        val test = GuardianMainDismissalTest("exact token", 60_000)

        assertTrue(test.mayTarget("original", 1))
        assertTrue(test.bind("original", 1))
        assertTrue(test.mayTarget("original", 59_999))
        assertFalse(test.mayTarget("other", 2))
        assertFalse(test.bind("other", 2))
        assertFalse(test.mayTarget("original", 60_000))
    }

    @Test fun dismissalRequiresBothListenerCallbackAndAbsence() {
        assertEquals(GuardianRemovalObservation.WAITING, guardianRemovalObservation(false, false, false, false))
        assertEquals(GuardianRemovalObservation.ABSENT_UNCONFIRMED, guardianRemovalObservation(false, false, false, true))
        assertEquals(GuardianRemovalObservation.CONFIRMED, guardianRemovalObservation(false, true, false, false))
        assertEquals(GuardianRemovalObservation.REPOSTED, guardianRemovalObservation(true, true, true, false))
        assertEquals(GuardianRemovalObservation.UNVERIFIED, guardianRemovalObservation(null, true, false, true))
        assertEquals(GuardianRemovalObservation.UNVERIFIED, guardianRemovalObservation(true, true, false, true))
    }

    @Test fun callsAreOnlyAttributedToTheDefaultDialerOrAnObservedWhatsAppProfile() {
        assertEquals(GuardianCallSource.PHONE, guardianCallSource("phone", "phone", true, ProbeAccount.MAIN))
        assertNull(guardianCallSource("phone", "phone", false, ProbeAccount.UNRESOLVED))
        assertNull(guardianCallSource("other", "phone", true, ProbeAccount.MAIN))
        assertEquals(GuardianCallSource.MAIN, guardianCallSource("com.whatsapp", "phone", true, ProbeAccount.MAIN))
        assertEquals(GuardianCallSource.FRIENDS, guardianCallSource("com.whatsapp", "phone", false, ProbeAccount.FRIENDS))
        assertEquals(GuardianCallSource.UNRESOLVED, guardianCallSource("com.whatsapp", "phone", false, ProbeAccount.UNRESOLVED))
    }

    @Test fun captureRequiresExplicitOptInAndPositivePersonalIdentity() {
        assertTrue(canCaptureGuardianNotification(true, "com.whatsapp", ProbeAccount.MAIN, false))
        assertFalse(canCaptureGuardianNotification(false, "com.whatsapp", ProbeAccount.MAIN, false))
        assertFalse(canCaptureGuardianNotification(true, "com.whatsapp", ProbeAccount.FRIENDS, false))
        assertFalse(canCaptureGuardianNotification(true, "com.whatsapp", ProbeAccount.UNRESOLVED, false))
        assertFalse(canCaptureGuardianNotification(true, "com.whatsapp", ProbeAccount.MAIN, true))
        assertFalse(canCaptureGuardianNotification(true, "com.whatsapp", ProbeAccount.MAIN, false, call = true))
        assertFalse(canCaptureGuardianNotification(true, "com.android.phone", ProbeAccount.MAIN, false))
    }

    @Test fun dismissalRequiresAnEnabledClearablePersonalMessageWithVerifiedIdentity() {
        fun allowed(enabled: Boolean = true, account: ProbeAccount = ProbeAccount.MAIN,
            summary: Boolean = false, call: Boolean = false, identity: Boolean = true,
            clearable: Boolean = true, category: String? = "msg", packageName: String = GUARDIAN_WHATSAPP,
        ) = guardianMayDismissMessage(enabled, packageName, account, summary, call, identity, clearable, category)
        assertTrue(allowed())
        assertFalse(allowed(enabled = false))
        assertFalse(allowed(account = ProbeAccount.FRIENDS))
        assertFalse(allowed(account = ProbeAccount.UNRESOLVED))
        assertFalse(allowed(summary = true))
        assertFalse(allowed(call = true))
        assertFalse(allowed(identity = false))
        assertFalse(allowed(clearable = false))
        assertFalse(allowed(category = null))
        assertFalse(allowed(category = "alarm"))
        assertFalse(allowed(packageName = "android"))
    }

    @Test fun senderDisplayNamesRejectEmptyAndFormattingOnlyValues() {
        assertNull(guardianSenderDisplayName(null))
        assertNull(guardianSenderDisplayName("\u202E\n  "))
        assertEquals("Alice", guardianSenderDisplayName(" Alice\u202E "))
    }
    @Test fun conversationSelectionRequiresStableIdentityAndSmsRejectsLikelyCodes() {
        assertEquals("shortcut:123", guardianConversationId("123", "person", null, true))
        assertEquals("person-key:abc", guardianConversationId(null, "abc", null, false))
        assertNull(guardianConversationId(null, "abc", null, true))
        assertNull(guardianConversationId(null, null, null, false))
        assertTrue(guardianMayKeepSms("See you at the shop this evening"))
        assertFalse(guardianMayKeepSms("Your verification code is 351 249"))
        assertFalse(guardianMayKeepSms("Use 482731 to continue"))
    }
    @Test fun mainCaptureRecoversWithoutSilentlyExpandingConsent() {
        val main = GuardianConversationKey(GUARDIAN_WHATSAPP, 0, "shortcut:incoming")
        val rule = GuardianContact(main, "Sample sender")
        assertFalse(guardianCaptureAllowed(false, main, null))
        assertTrue(guardianCaptureAllowed(true, main, null))
        assertTrue(guardianCaptureAllowed(false, main, rule))
        assertFalse(guardianCaptureAllowed(true, main, rule.copy(enabled = false)))
        assertFalse(guardianCaptureAllowed(true, main, rule.copy(retain = false)))
        assertFalse(guardianCaptureAllowed(true, main.copy(app = "example.sms"), null))
        assertFalse(guardianCaptureAllowed(true, main, rule.copy(key = main.copy(profile = 10))))
    }

    @Test fun explicitSourceConsentIsAppScopedAndDoesNotOverrideIndividualExclusions() {
        val messenger = GuardianConversationKey(GUARDIAN_MESSENGER, 0, "shortcut:fixture")
        val phones = "example.current.messages"
        assertTrue(guardianServiceCaptureOptedIn(GUARDIAN_MESSENGER_ACCOUNT, messenger.app, true, null, null))
        assertFalse(guardianServiceCaptureOptedIn(GUARDIAN_MESSENGER_ACCOUNT, messenger.app, false, null, null))
        assertFalse(guardianServiceCaptureOptedIn(GUARDIAN_MESSENGER_ACCOUNT, phones, true, phones, phones))
        assertTrue(guardianServiceCaptureOptedIn(GUARDIAN_PHONE_MESSAGES_ACCOUNT, phones, false, phones, phones))
        assertFalse(guardianServiceCaptureOptedIn(GUARDIAN_PHONE_MESSAGES_ACCOUNT, phones, false, phones, "example.new.messages"))
        assertFalse(guardianServiceCaptureOptedIn(GUARDIAN_PHONE_MESSAGES_ACCOUNT, phones, false, null, phones))
        assertTrue(guardianCaptureAllowed(false, messenger, null, serviceOptedIn = true))
        assertFalse(guardianCaptureAllowed(false, messenger,
            GuardianContact(messenger, "Fictional sender", retain = false), serviceOptedIn = true))
    }

    @Test fun transientSecondaryCaptureRequiresSourceConsentAndNoExclusions() {
        val transient = checkNotNull(guardianTransientConversation("fixture-notification-key"))
        assertEquals("notification:fixture-notification-key", transient)
        assertNull(guardianTransientConversation(" "))
        assertNull(guardianTransientConversation("x".repeat(500)))
        assertTrue(guardianSecondaryTransientCapture("DUAL_MESSENGER", transient))
        assertTrue(guardianSecondaryTransientCapture(GUARDIAN_PHONE_MESSAGES_ACCOUNT, transient))
        assertFalse(guardianSecondaryTransientCapture("MAIN_WHATSAPP", transient))
        assertFalse(guardianSecondaryTransientCapture("DUAL_MESSENGER", "shortcut:person"))

        assertFalse(guardianTransientCaptureAllowed("DUAL_MESSENGER", transient, false, false, false))
        assertFalse(guardianTransientCaptureAllowed("DUAL_MESSENGER", transient, false, true, false))
        assertTrue(guardianTransientCaptureAllowed("DUAL_MESSENGER", transient, true, false, false))
        assertFalse(guardianTransientCaptureAllowed("DUAL_MESSENGER", transient, true, false, true))

        assertFalse(guardianTransientCaptureAllowed(GUARDIAN_PHONE_MESSAGES_ACCOUNT, transient, false, false, false))
        assertFalse(guardianTransientCaptureAllowed(GUARDIAN_PHONE_MESSAGES_ACCOUNT, transient, true, false, false))
        assertTrue(guardianTransientCaptureAllowed(GUARDIAN_PHONE_MESSAGES_ACCOUNT, transient, false, true, false))
        assertFalse(guardianTransientCaptureAllowed(GUARDIAN_PHONE_MESSAGES_ACCOUNT, transient, false, true, true))

        // Stable per-contact consent remains governed by the existing rule.
        val key = GuardianConversationKey(GUARDIAN_WHATSAPP, 12, "shortcut:person")
        assertTrue(guardianTransientCaptureAllowed("DUAL_MESSENGER", key.conversation, false, false, true))
        assertTrue(guardianCaptureAllowed(false, key, GuardianContact(key, "Fixture")))
        assertFalse(guardianCaptureAllowed(true, key, GuardianContact(key, "Fixture", enabled = false)))
    }

}
