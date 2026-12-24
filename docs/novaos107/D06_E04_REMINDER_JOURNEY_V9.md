# D06 / E04 — owner-visible reminder journey

Source baseline: 3693d0b94a002b00ea74d37ad9fcff9451b72470 (V9).

* Floating Companion still opens the data-free, authenticated Primary reminder editor. Typed bread phrase -> explicit reviewed details -> explicit Save; no automatic task or AI call.
* The generic ongoing persistent reminder now has an immutable, data-free **Review in Tasks** action and tap destination. Both use the existing private core-app entry, whose authority retirement, authentication and Sanctuary route checks are unchanged. No task ID, title, message, due date, completion or snooze authority in the notification.
* The actual Tasks screen observes the encrypted delivery index during active Primary UI. Snooze is only offered for a matching outstanding delivery, disappears after a successful snooze and is never granted from wall-clock inference. A stale/missing schedule is unavailable. Completion, recurrence and encrypted storage remain in the existing authoritative task library.
* Persistent notification channel blocking is distinguished from app-wide permission denial; explicit Android settings access does not grant permission implicitly. Test Edition cannot post notifications or open a permission grant path from the reminder editor.
* Existing notification boot receiver, encrypted index, recurrence and snooze delay are preserved. Android alarm delivery may be delayed by OS policy. Ongoing notices may be dismissed by Android.

Verification: exact Java Companion reminder policy suite passed locally using the system Java compiler, including eight new delivery-state combinations. Android synthetic tests exercise no-payload route, actual bread Apply/Save/Complete UI, an overdue reminder Snooze/Complete UI, and existing encrypted reopen/recurrence with exact persistent delivery-state assertions. These Android cases are not yet executed against this commit. Test Edition isolates encrypted scheduler I/O and cannot prove OS posting, reboot or channel permission behavior.

Widget blocker: existing private Home2 has only the portable clock/media/recents/mind/note/search widget types; its exact 106 reader rejects any other portable enum. A Tasks shortcut exists via the established authenticated core-app route, but adding a persistent Home2 widget requires a new type and explicit old-reader compatibility disposition (or a separately reviewed data-free OS widget provider/manifest and Test Edition restrictions). No widget type has been repurposed, no old archive shape altered, and no widget pass claimed. The modern launcher Android widget host is not a built-in Nova Tasks widget.

External acceptance remaining: exact candidate Android test compilation/execution, real Fold owner-authorized overlay permission, confirmation/lock/Driving/Sanctuary transitions, global and per-channel permission/revoke, persistent generic notification delivery/tap; actual reboot and snooze re-delivery; full D06/E04 widget behavior and certification.
