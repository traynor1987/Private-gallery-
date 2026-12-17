# Build 106 Notification Centre and Control Centre

Nova Home opens Notification Centre with a downward swipe from the Home surface. The dashboard icon opens Control Centre. Each centre links to the other. Android retains the gesture from the top screen edge. Android Back from Notification Centre returns to Home when Home opened the centres.

The old Home header made Control Centre the fallback when Notifications was absent from the saved gesture setting. The fixed swipe uses the foreground Nova Home navigation and keeps the existing long-press, horizontal pager and widget gesture boundaries. A saved swipe-down Workspace shortcut becomes a double-tap Workspace shortcut on Nova Home.

| Source | What Nova Home displays |
| --- | --- |
| Android | Active notifications from the current Android user. Explicitly public status, progress and transport alerts may show text. Private alerts show app and status only. Secret alerts, messaging content and grouped summaries are excluded. Android owns the native notification actions. |
| What’s Up | A read-only preview from an active branded alert that originally qualified for a body. The encrypted archive is checked again for the current account, trust, concealment and eligibility. What’s Up and Safe Notifications history open their existing authentication routes. |
| Guardian | Aggregate counts for low-concern, held and pending alerts, with explanations. |

Notification Centre uses a secure window. It drops its feed when the launcher loses foreground access, leaves the current environment or enters Sanctuary protection. It does not send Android notification actions, mark conversations read or remove Android notifications.

Control Centre retains its modes, quick actions, brightness and volume controls. The lower panel uses media artwork and transport controls, Quick Launch app tiles, Android permission cards and Guardian counters. Media stays opt-in and uses the existing Android notification access. Each display keeps its separate pinned app layout. The isolated Test Edition can present the layout. Reading Android notifications and controlling other apps’ media require the Production configuration’s listener.

Tor Browser remains available through its existing entry points. Its review is deferred.
