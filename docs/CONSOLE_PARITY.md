# Console parity

Source of truth: the console's own frontend bundle (`vanguard.eagleyesoc.ai/assets/index-*.js`): its routes, its API client functions and the field names its pages read. Nothing here is taken from guesses or from Postman alone. **None of it has been run against a live server yet.**

## Pages (console route -> app)

| Console route | App | Notes |
|---|---|---|
| `/dashboard` | Dashboard tab | KPIs, trends, breakdowns, recent alerts |
| `/analytics` ("Security Overview") | Dashboard tab | Same `stats/*` endpoints; no separate page |
| `/endpoint-security` (alerts, detail) | Alerts tab | Filters, paging, detail, CSV export, notification deep link |
| Devices | Devices tab | Status filter, host actions, group assignment, bulk actions, CSV export |
| `/endpoint-security/quarantine` | More > Quarantine Files | Restore file, remove log entry |
| `/endpoint-security/suspend-process`, `kill-process`, `registry-deletions` | More | View, remove log entry |
| `/endpoint-security/removable-devices` | More > Removable Device | `alerts?event_category=device_connect` |
| `/custom-ioa` | More > Custom Rules | Create, edit, enable/disable, move, delete, USB-block |
| `/custom-ioa/groups` | More > Rule Groups | Create, edit, delete |
| `/vulnerability-management` | Vulns tab | Findings (+ timeline, top hosts), Software, Apps, Scans, host filter |
| `/settings` | More > Settings | Alert e-mail recipients (CRUD), live-response consent |
| Install Endpoint Agent dialog | More > Install Agent | `GET /api/v1/install` (CID, prerequisites, steps) |
| `/vanguard-guide` (User Manual), `/download`, `/prerequisites`, `/demo`, `/playbook` | not built | Static documentation / marketing pages, not product features |

## API calls the console makes and the app does not

| Call | Why not |
|---|---|
| `POST /agents/{id}/force-uninstall` | Deliberately blocked: destructive, skips the normal uninstall safeguards |
| `GET /hosts?format=csv`, `GET /alerts?format=csv`, `GET /stats/*?format=csv` | Alerts and devices CSV are used; stats CSV is not |

## Permissions

The app reads `GET auth /api/auth/permissions` and hides controls the user lacks (`edr:host_isolate`, `edr:host_command`, `edr:customRule_write/update/delete`, `edr:notification_write/delete`, `edr:setting_write`). The server still enforces them. If the call fails, nothing is hidden.

## Safety rules

- Every write goes through `ReadOnlyGuard`, an allow-list of exact routes (`isAllowedWrite`), covered by `ReadOnlyGuardTest`.
- Every device action, fleet action, delete and consent change asks for confirmation first.
- Not implemented on purpose: MFA, biometric lock (out of scope), force-uninstall.

## Error handling

`util/Errors.kt` classifies every failure (offline, timeout, TLS, 401/403/404/429/5xx, unreadable data) into a plain-language message that never contains URLs, stack traces or server internals. Lists show `ErrorState` (icon, heading, message, Try again) and empty lists show `EmptyState`. Writes keep their dialog open and show the server's own message (409, validation). A crash is recorded (class name only) and the next launch shows a recovery page (`CrashGuard`).

## Tests (`./gradlew testDebugUnitTest`)

Guard allow/deny matrix, error classification and leak checks, alert/stats/vuln/IOA/console parsers, recipient validation, and the write layer against a mock server (paths, bodies, Origin header, error mapping, tenant and permission lookups). UI is not covered by automated tests.

## Frontend source

Forms and behaviours were checked against the console's frontend source (`akshay-dholakiya/edr-frontend`, `src/module/component/custom-ioa/*`, `src/services/customIOAService.js`, `layouts/AppLayout.jsx`): rule form fields and payload, Block USB modal, Assign Agent flow, DSC toggle, and the wrapped auth responses. The console refreshes data on window focus and after every change; the app does the same (`AutoRefresh`: on screen entry, on app resume, every 30 s while visible, paused under open dialogs and deep in paged lists) and re-reads lists, dropdowns and details after each write.
