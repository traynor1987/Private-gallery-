# Build 107 · Permissions & Access

Build 106 introduces the entry point in Launcher Settings, NovaOS Systems
and Privacy Dashboard. It exposes separate Android permission and role
controls and keeps the existing action confirmations. Scoped, persistent
decision rules and migration are scheduled for Build 107. The existing
Wave E camera scope remains in its own acceptance ledger.

Use NovaOS Design 2.0 Premium for review, state changes, and history. Present
Android's actual status and a direct settings link beside any relevant NovaOS
decision. Android owns runtime permission prompts, the default messaging role,
Health Connect permissions and the document and photo pickers.

| Choice | Effect |
| --- | --- |
| Always allow | Store the narrowly scoped rule only for eligible NovaOS capability checks. |
| Allow this time | Permit the specific operation in memory. Clear it on use, cancellation, space lock or relevant session change. |
| Ask every time | Review that scoped capability each time it is needed. |
| Don't allow | Deny that scoped capability until the owner changes it. |

Bind eligible decisions to the authenticated space and the application,
account, provider and capability wherever those dimensions apply. Invalidate
old grants and in-flight operations at the actual data or dispatch boundary
when the owner revokes them or any bound identity changes. Reuse authenticated
encryption and bounded, redacted history. Include individual revoke, reset to
Ask, and an explanation of each capability. Keep Primary and Hidden decisions
and history isolated. Migration should keep existing restrictive choices and
require a fresh decision where the previous scope cannot be proven.

## Prompt inventory and migration boundaries

| Area | Existing control | Build 107 acceptance |
| --- | --- | --- |
| Messaging | Android default SMS chooser, Guardian access, Whats Up protected composer and approved handoff | Group genuine capability prompts while retaining account identity, Guardian restrictions, recipient/SIM/attachment review and an explicit confirmation for every send. |
| AI analysis and cloud providers | Provider-specific connection settings, Ask Nova, Whats Up Nova Mode, Guardian and Storage Intelligence excerpt review | Use one scoped capability model. Show the actual destination and exact approved excerpt before every external disclosure. Preserve provider isolation and Local-only. |
| Contacts and calendar | Android contacts grant, local calendar and the built-in app's controls | Show runtime grant separately. Scope writable data and require any existing authentication or sensitive-action approval. |
| Health and files | Health Connect permission screens, Android file/media selection and current verified document grants | Display Android grants and route to the original settings. Respect provider revocation and revalidate access when using a stored grant. |
| Clipboard and other integrations | Protected Share Hub / Clipboard, Guardian and Sanctuary special-access controls | Retain explicit sensitive export and protection boundaries. Record only redacted capability decisions. |
| App Lock | Per-app, per-profile Android-credential prompt on supported Nova Home launches | Keep app-launch authentication separate from grant decisions. A permission choice never opens an otherwise locked app. |

Verify expiry, process restart, account and provider changes, Primary and Hidden
space switches, and revocation racing a queued action. Assert that persistent
permissions cannot authorise autonomous messaging, unrestricted cloud
disclosure, disabled Android permissions, or a bypass of protected-space
authentication, Guardian protection, Sanctuary policy or required confirmation.
