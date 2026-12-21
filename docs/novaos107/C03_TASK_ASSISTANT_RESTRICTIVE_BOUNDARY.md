# C03 — actual fixed Tasks assistant boundary (restrictive correction)

The prior built-in Tasks permission dialog stated assistant/integration task reads were blocked, but the local assistant's conversational Briefing and Find used the same workspace library as the authenticated owner agenda. The command path could consequently read task titles, including while the holder's legacy scope was restrictive.

This correction separates two existing routes:
- Direct authenticated owner agenda card and Nova Tasks UI preserve the current owner access and existing protection checks.
- Conversational Briefing and Find omit task reads completely while the fixed built-in integration remains restrictive. Assistant agenda uses calendar only, with an explicit user-visible Tasks denial; Find continues notes/calendar and states why Tasks were excluded. There is no assistant task-source dispatch, new authority, implicit migration or paid request. Confirmed task writes remain separate. No new task-source answer is sent to chat, persistence or external provider. Past owner-saved encrypted chat records are not silently erased. Local exchanges remain excluded from existing cloud follow-up context.

Existing restrictive denial persistence is unchanged: RECORDED_DENY and UNAVAILABLE_DENY (including missing, corrupt and replay) cannot become a grant. A future owner-reviewed restrictive migration/reset with independent freshness and actual exact local scoped dispatch still requires separate implementation and verification.

Focused Android workspace regression: retain direct owner agenda and confirmed creation; verify conversational agenda/Find exclude Tasks; deliberately malformed synthetic Tasks document makes owner agenda fail while assistant commands still read independent notes/calendar under both unavailable and recorded denial, including fresh workspace instances. Android execution pending.
