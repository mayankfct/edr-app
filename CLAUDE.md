# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

Native Android client (Kotlin, Jetpack Compose, MVVM) for the EaglEye EDR/XDR "Vanguard" console. **Read-mostly.** User-approved writes only (exact routes in `isAllowedWrite`, each behind a confirm dialog): Custom IOA rules/groups/USB-block/group assignment, device actions (isolate/release, restart, update, uninstall, fleet restart/update, restore quarantined file, remove action-log entry), alert e-mail recipients and live-response consent. Also opt-in alert notifications, CSV export, 15-minute idle sign-out, FLAG_SECURE. Not allowed: force-uninstall. Console parity status is tracked in `docs/CONSOLE_PARITY.md`. Do not add iOS/Flutter/RN/web substitutes. Package `com.forensiccybertech.eagleye`; `minSdk 26`, `compileSdk/targetSdk 35`, Java/Kotlin 17.

## Commands

Run from the repo root (Windows: `gradlew.bat`). The wrapper jar is not committed; Android Studio regenerates it, or run `gradle wrapper --gradle-version 8.11.1`.

- Debug APK: `./gradlew assembleDebug`
- Release APK / AAB: `./gradlew assembleRelease` / `./gradlew bundleRelease` (needs `keystore.properties`, copy from `keystore.properties.example`; without it the release APK is unsigned)
- All unit tests: `./gradlew testDebugUnitTest`
- Single test class / method: `./gradlew testDebugUnitTest --tests "com.forensiccybertech.eagleye.StatsParserTest"` (append `.hosts` for one method)

No lint/format tooling is configured. Build and signing details are in `docs/BUILD_AND_DEPLOY.md`.

## Architecture

Manual DI: `EagleEyeApp` (Application) builds and exposes `session`, `api`, `auth`, `theme`; ViewModels take the `EagleEyeApp` via `viewModelFactory { initializer { ... } }`. No Hilt/Koin.

**Auth and networking is the part that spans several files and must be read together:**
- Login is native (no WebView/browser, a product requirement). `AuthRepository` POSTs `{username, password, returnTo}` to `https://auth.eagleyesoc.ai/api/auth/login`; the central auth server sets session cookies. Requests to the auth host **must carry `Origin: https://auth.eagleyesoc.ai`** (else 403), which `authPost()` in `network/ApiClient.kt` adds.
- There is no token in app code: cookies live in `EncryptedCookieJar` (OkHttp `CookieJar`), persisted encrypted by `SecureTokenStore` (AES-256-GCM key in Android Keystore). `SessionManager` exposes `LoggedOut/LoggedIn/Expired` as a `StateFlow`; `MainActivity` switches between `LoginScreen` and `MainScaffold` on it.
- `ApiClient` interceptor order matters: `ReadOnlyGuard` (allow-list: GET/HEAD; POST only to the auth host paths `/api/auth/login`, `/api/refresh`, `/api/logout`; POST/PUT/DELETE only to `/api/v1/custom-rules[/...]` and `/api/v1/custom-rule-groups[/...]`, plus the exact device/settings routes in `ACTION_ROUTES`, on the app host, see `isAllowedWrite`; everything else gets a synthetic 405 locally) then `SessionInterceptor` (on 401 with `{"action":"refresh_required"}` calls `/api/refresh` once and retries; any other 401 or a redirect from the app host calls `session.expire()`). Redirects are disabled on purpose.
- Any new endpoint must be GET to be allowed. Adding another write/action call means changing `ReadOnlyGuard` (`isAllowedWrite`) and its test deliberately. Writes go through `network/IoaWriter.kt` (`ApiClient.writer`), which sends `Origin: https://vanguard.eagleyesoc.ai` like the console.
- Hosts: API on `vanguard.eagleyesoc.ai` (`BuildConfig.BASE_URL`/`APP_HOST`), auth on `auth.eagleyesoc.ai` (`AUTH_HOST`); both debug and release point at production. Config lives in `app/build.gradle.kts`.

**Data layer:** Retrofit services (`network/AlertsService.kt` holds Alerts/Stats/Vulns/Hosts/Ioa/Actions) return raw `ResponseBody`; JSON is parsed by hand-written tolerant parsers (`data/Alert.kt` `AlertParser`, `data/Stats.kt` `StatsParser`, `data/Vulns.kt` `VulnParser`, `data/VulnExtra.kt` `VulnExtraParser`, `data/Ioa.kt` `IoaParser`), not generated serializers. They accept both real JSON and the OpenSearch-export style (JSON-in-string arrays, comma-formatted numbers) and degrade missing fields to `""`/0.
- **Response shapes were reverse-engineered from the web console's frontend JS and a Postman collection, not from API docs, and have not all been verified against live responses.** The alerts envelope is guessed (`AlertParser` tries several wrappers). Treat parser mismatches as the first suspect for "empty widget" bugs.

**UI:** `ui/MainScaffold.kt` hosts the bottom-nav tabs (Dashboard, Alerts, Devices, Vulns, More) and the overflow menu (theme, sign out). Each tab is one file with its ViewModel and screen (`ui/dashboard/DashboardTab.kt`, `ui/alerts/AlertsTab.kt`, `ui/hosts/HostsTab.kt`, `ui/vulns/VulnsTab.kt`, `ui/more/MoreTab.kt` for Custom IOA and action logs, with the rule/group editors in `ui/more/IoaEditors.kt`). The visual design comes from the designer's "EaglEye Sentinel" Stitch export (tokens in `ui/theme/Theme.kt`: use `Eagle.colors` for card/border/severity colors, `MonoSmall` for hashes/IPs/PIDs/commands, and `SeverityChip`/`MonoBlock` instead of ad-hoc styling). Charts are hand-drawn with Compose `Canvas` in `ui/components/Widgets.kt` (no chart library). `ui/components/AppHeader.kt` is the shared top bar (there is no Material `TopAppBar`). `SuggestField`/`PickerField` are the reusable dropdown inputs. The login screen is always dark; the rest follows `ThemeStore` (System/Light/Dark).

## Conventions specific to this repo

- Dashboard widgets load independently and fail independently (`safe {}` in `DashboardViewModel`); keep that pattern for new widgets.
- The alerts API only filters server-side by severity, process name, agent id, category and time; the "user" filter is applied client-side on loaded alerts.
- Permissions are `INTERNET`, `ACCESS_NETWORK_STATE` and `POST_NOTIFICATIONS` (requested at runtime only when the user turns on alert notifications); backups are disabled and cleartext is off. Don't widen these without a reason.
- Alert notifications (`notify/`) are an opt-in exception to the original "no background work" rule, approved by the user: `AlertPoller` (GET newest alerts, notify those newer than `lastSeenMs` and at/above the chosen severity; first run only sets a baseline) runs every 30 s while the app is started (loop in `MainScaffold`) and via a 15-min `WorkManager` job. Signing out disables it. It is still GET-only, so `ReadOnlyGuard` is unchanged.

## Status

The code has never been compiled locally (no Android SDK on the original dev machine); a teammate builds it. Expect to verify real login (cookie scope across auth/vanguard hosts, `returnTo` acceptance), live response shapes, and MFA (unsupported) against a real account.
