# D06 Companion — local quick reminder details

Base V5 source: `5a73591072c20eec1451d30be021112bb94d1007`.

The opt-in floating Companion already opens a data-free New Reminder route,
which requires existing fresh Primary authentication. Once inside that
actual protected Tasks editor, the owner can type “Remind me to buy bread
tomorrow at 12:00” as the title, inspect the independently parsed exact
details, and explicitly choose **Use these details**. This changes only the
current ephemeral editor. The owner must separately choose **Save reminder**,
using the original encrypted task store, scheduling path and stable task ID.
The normal title/date/time fields remain editable; a missing date or time
is left blank and requires owner choice before save. Relative today/tomorrow
uses the current device zone, explicit 24-hour time only, with future and
DST ambiguity checks. Apply revalidates current Primary authority, exact
editor identity and current date/time interpretation.

The parser sees only text already typed into the authenticated editor, not
captured messages or private overlay data. There is no new provider call,
permission, route payload, cross-session cache, notification text, or
automatic write. Guardian's explicit reviewed-message-to-blank-reminder
boundary remains unchanged; it does not send a phrase across authentication.

Verification: exact host Java methods (existing draft/notification gate
tests and new quick phrase cases) passed with JUnit annotations removed
only in a temporary local copy. Added a separate Test Edition-only
instrumentation method that exercises the bread phrase, empty persistent
store before and after Apply, real enabled Save semantic action, one
durable encrypted task, correct due/time, existing scheduler, and
completion cancellation. The previously accepted manual reminder
fixture remains. New Android variant compilation and execution are
outstanding; this is not a claim of a physical or full D06 pass.
