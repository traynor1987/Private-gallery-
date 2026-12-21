# E03 — explicit saved ordinary note to local task

Base reviewed V10 source e8c08924b8eff2ed9e096093d38fd1b24ae13719.

The saved, unchanged ordinary note editor now offers Create linked task. A
secure dialog requires an owner-entered title and explicit Create task; the
note body, title, tags, attachment and protected notebook contents are not
copied. The request is one-use and retires on pause/disposal/cancellation.
The existing authenticated Space-bound encrypted Tasks library preserves
other tasks using revision-checked writes. The library is re-read and the
exact saved, ordinary note checked again immediately before writing; changed,
draft, protected, retired or missing sources are refused. The existing link
route opens the actual saved task for optional explicit due/reminder editing,
without scheduling an alarm or granting provider permission from Notes.
The original note is unchanged. There is no external provider, cloud or AI
action, no new permissions, no new portable storage schema, no signing.

Two Android synthetic regressions were added to NovaNotesPresentation107Test:
linkedTaskRequiresExactSavedOrdinarySourceAndSingleCurrentRequest checks
protected/retired/invalid/changed/draft/reused refusal, encrypted task fields
and fresh-context persistence; linkedTaskDialogRequiresOwnerEntryAndPersistsOnlyAfterConfirmation
checks empty title/cancel/confirm and unchanged note. These are authored;
Android compilation and instrumentation remain to be run. The previous V10
receipt is retained for its exact source, not this change.

Remaining original E03: AI summary with explicit consent, actual note→reminder
journey through the existing Task editor with an accepted reminder, physical
cover/inner device evidence, and safe larger attachments. Current 24 KiB/file
and 3/file count retained intentionally: NovaCoreAppDocuments limits each
whole library and recovery draft JSON to 262144 characters, including base64
and every other note. A blanket cap increase could prevent durable commits or
break portable-reader compatibility; larger bounded attachments need genuine
aggregate-size and portable storage review, not a weakened encrypted limit.
