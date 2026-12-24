# D05 — immediate reviewed Main display pause

Parent: `31d53a66942d0d8f12d5ee8947cfe0ea92b42a3e`.

A current eligible high-concern or severe local Main WhatsApp recommendation now
offers separate **Review pausing Main in What’s Up** and **Pause once now** actions.
The disclosure explicitly says that the action is a What's Up verified personal
Main-row display pause, not system app blocking or Android DND. A separate
manual Sanctuary handoff remains unchanged. Message-only suggestions cannot
obtain this broader display-pause action.

The existing typed one-use owner permit now binds this distinct action, source,
recommendation and monotonic expiry. Under Guardian's encrypted archive lock,
dispatch recomputes current eligibility, profile and duration, rejects dismissed,
stale, reviewed or changed evidence and current authority loss, and commits
through the existing pause controller. This controller requires connected
capture access, current opted-in settings, verified personal profile, ordinary
launcher environment, no current Sanctuary, and no already active or armed
pause. The cap is the exact current recommendation, at most 60 minutes. No
automatic grant, DND, quiet channel, Nova Launcher block, app launch, archive
hold modification, or separate persistent capability is enabled. Friends/Dual
profiles and all unrelated applications remain unaffected. The existing live
pause flow drops paused source bodies and closes the retired thread, displays
the remaining monotonic time and permits authenticated early cancellation.
Process restart, opt-out, loss of capture permission or existing policy
retirement remain fail-closed for consent; no extension or implicit re-arm.

An authenticated What's Up view that witnessed an active pause displays a
generic dismissible ended receipt when it ends. It claims only that the pause
ended and existing review/hold requirements are unchanged. It contains no
message text, counts or identifiers, is not a notification, is not persisted,
and retires if owner view authority is lost.

Verification: the exact new and existing action, suggestion and automation
Java policy test methods passed using the OpenJDK 21 compiler with Java 17
source/target; a local compile-only JUnit annotation stub and standalone runner
were used. Android instrumentation adds a disposable emulator current encrypted
row→exact approval→pause→duplicate refusal→owner cancellation→unchanged
encrypted row fixture, including Friends and cross-profile refusal and no
launch/quiet/Sanctuary expansion. Compose tests cover separate second tap,
revocation, and the authenticated ended-receipt lifecycle. These Android tests
are authored, not executed by this commit. Actual device capture, named
provider behavior, physical Dual Messenger, quiet-channel admission, and
external Android-level per-profile launch/audio feasibility remain separate
unverified acceptance; no claim of system DND or external block is made.
No Build 106, security gate, publication, signing or paid AI change.
