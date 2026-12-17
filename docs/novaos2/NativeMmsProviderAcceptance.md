# Native MMS provider acceptance

The staged adapter uses Android's public MMS, Part, Addr and Threads provider surfaces. It places a reviewed, normally retained message in an app-owned draft, checks the persisted addresses and every text or binary part, and changes the verified row to Inbox. A retry reconciles an exact Inbox match or rebuilds only the app's own scoped draft. Conflicting, unsupported or unconfirmed records remain in encrypted intake.

Android's thread provider can return the same thread identifier on two SIMs. Nova's native history and projection bind the thread and the subscription. A group requires a verified local line that matches the captured recipients. System provider publication needs owner approval because the completed copy follows Android's messaging permissions.

The reviewed retrieval can submit a notification response only after verified Inbox publication. The retained notice, original transaction identifier, verified receipt and active SIM must match. The journal records dispatch before the Android call and records an app-only platform result. The response declines recipient delivery reports and uses the selected SIM's configured MMSC. A timeout or process interruption leaves the outcome unresolved and prevents blind retransmission. Deferred and mismatched transactions still require carrier-specific verification.

## Physical verification before offering the role

- Check lock-screen and pre-first-unlock delivery, the protected receiver registration and durable carrier notices. Verify unknown-SIM and unsupported notifications stay held.
- On each active SIM, send and receive a plain MMS and an MMS with text and an image. Check Android's thread, subscription, participants, display order, attachment bytes, provider delivery status and carrier acknowledgment. Verify that acknowledgment leaves the outbox and paid-send allowance unchanged.
- Unfold and refold the device, close and restart NovaOS during download and provider publication, then repeat a carrier notification. Check that complete Inbox messages appear once and partial owned drafts are recoverable.
- Test the Android role chooser and loss of the role during receive, review and send. Confirm retained private state stays protected, the current default app continues delivery, and the read-only handoff resumes. Verify RCS registration is preserved where supported by Android and the carrier.

Android exposes carrier send and download through its SmsManager API. OEM provider writes, delivery policy and acknowledgment behavior require device and carrier evidence before this role is enabled. [Android Telephony MMS](https://developer.android.com/reference/android/provider/Telephony.Mms) · [Android MMS parts](https://developer.android.com/reference/android/provider/Telephony.Mms.Part) · [Android SmsManager](https://developer.android.com/reference/android/telephony/SmsManager)
