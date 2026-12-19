# GaadiAdda College Edition — Project Handoff

**Date:** 2026-12-19  
**Active Branch:** `main` (only branch; all other branches deleted per team direction)  
**Latest Commit:** `a3fd128` (`origin/main`)  
**Repository:** `https://github.com/Bappi2007/GaadiAdda-Collage-edition`

---

## 1. Project Overview

GaadiAdda College Edition is an RFID-assisted campus vehicle entry/exit management platform for enrolled students.

- **One-time student web registration** with multiple vehicles (`PENDING_VERIFICATION` until in-person gatekeeper RFID link).
- **Gatekeeper-verified RFID linking** using the student's college ID card.
- **Actual Hardware:** **ESP8266 NodeMCU/D1 Mini + RC522 (13.56 MHz, read-only UID) + HC-05 (Classic Bluetooth SPP)** sending newline-terminated ASCII uppercase hex UID lines (e.g., `<UID>\r\n`, `1500ms` dedupe).
- **Native Android Gatekeeper App** receives UIDs over Classic Bluetooth SPP (`00001101-0000-1000-8000-00805F9B34FB`), shows live reader connection status, and automatically queries the backend.
- **Permanent & temporary vehicle sharing** by Student ID (recipients use their own linked RFID card).
- **Owner-only vehicle exit lock/unlock** (locks deny exit for **everyone**, including the owner; no admin override).
- **College Admin Dashboard** for managing students, vehicles (read-only lock), visits, gates, devices, staff, gate assignments, offline event reconciliation, and append-only audit logs.
- **Option D Offline Safety:** manual offline exit exceptions stay **disabled** (`OFFLINE_EXCEPTIONS_ENABLED=false`) until college-approved SOP exists.
- **Excluded from MVP:** identity photos, notifications, visitors, paid bookings, EV/fuel features, and automatic barrier actuation.

---

## 2. Repository Structure

| Path | Stack | Status |
|---|---|---|
| `Web/Database/` | PostgreSQL (Neon), migrations `001`–`007`, `migrate.js`, `seeds/seed_synthetic.js` | Migrated & seeded on both Neon `dev` and `production` |
| `Web/Backend/` | Node.js + Express 5 + `pg` (`node-postgres`), `openapi.json` (37 paths) | Deployed live on Render; 13/13 contract tests pass on Neon `dev` |
| `Web/Frontend/Student-Portal/` | React 19 + Vite 6 | Built + `vercel.json` same-origin `/api/*` proxy rewrite |
| `Web/Frontend/Admin-Dashboard/` | React 19 + Vite 6 | Built + full management actions + `vercel.json` `/api/*` proxy |
| `Android/Gatekeeper-App/` | Kotlin + Jetpack Compose + Retrofit + Room entities + HC-05 SPP | Wired to live Render backend; built via GitHub Actions |
| `Hardware/ESP32-RFID/` | Optional legacy BLE v1 frame codec + mock driver (`4/4` Python tests) | Kept for future ESP32/iOS migration |
| `Shared/Branding/` | Canonical `logo.webp`, `palette.json`, `tokens.css` | Preserved byte-for-byte across web apps & Android icon |
| `.github/workflows/android-apk.yml` | GitHub Actions APK CI (JDK 17, Gradle `8.10.2`) | Builds signed release APK with auto-incrementing `versionCode` |
| `render.yaml` | Render Blueprint for backend | Secrets marked `sync: false` |
| `docs/` | Authoritative specs & component handoffs | Active reference contracts |

---

## 3. Infrastructure & Environments

- **Backend (Render):** `https://gaadiadda-collage-edition.onrender.com`
  - Health endpoint: `GET /health` → `{"status":"ok","database":"ok"}`
- **Database (Neon Postgres):** Project `mute-field-62262625`
  - **`production` branch** (`br-odd-forest-bn82211x`): migrations `001`–`007` applied & idempotency verified; synthetic seed applied. Connected to Render.
  - **`dev` branch** (`br-plain-rice-bn001vxc`): migrations `001`–`007` + synthetic seed + contract tests run here. Local `.neon` / `.env.local` stays pointed at **`dev`** for safety.
- **Web Portals (Vercel):** Both portals include `vercel.json` proxy rewrites (`/api/:path*` and `/health` → Render) so cookies stay same-origin (no CORS issues). Keep `VITE_API_BASE_URL` **empty/deleted** on both Vercel projects and in local `.env` files.
- **Synthetic Test Accounts** (for dev/staging only — replace/suspend before any real pilot; passwords are stored in seed config/env, never in this doc):
  - Admin: `admin.synth`
  - Gatekeeper (seeded): `gatekeeper.synth`
  - Gatekeeper (lab test, assigned to Main Gate): `test@lab`

---

## 4. Key Recent Work (Commits on `main`)

| Commit | Summary |
|---|---|
| `a3fd128` | Added **Show/Hide password toggle** on Android login screen and clearer `HTTP 401` session-expired error message; provisioned `test@lab` gatekeeper (Main Gate) on both Neon `dev` and `production` and verified live Render login + `/gate/cards/resolve` (no `401`). |
| `fbe50e6` | Wired **HC-05 Classic Bluetooth SPP** client (`Hc05SppClient.kt`), live reader connection badge (`CONNECTED` / `CONNECTING` / `DISCONNECTED` / `ERROR`), auto-lookup via `POST /api/v1/gate/cards/resolve` (not raw `GET /cards/{uid}`), Android Login/Link/Entry/Exit UI, `ApiClient.kt`, `Hc05SppClientTest.kt`, and defaulted `API_BASE_URL` to Render. |
| `c979286` | Fixed `undefined: Failed to fetch` by adding clear `NETWORK_ERROR` handling and same-origin `/api/*` + `/health` proxy rewrites in both `vercel.json` files. |
| `ab410a6` | Fixed GitHub Actions keystore decoding (`tr -d '[:space:]'` + `keytool -list` validation) and removed `feat/m0-m1-bootstrap` so only `main` exists. |
| `12062aa` | Added Android `MAIN`/`LAUNCHER` intent-filter (app drawer visibility) and padded adaptive launcher icon using canonical `Shared/Branding/logo.webp`. |
| `341a3d4` | Completed Admin Dashboard management actions, Android Gradle KTS project, `.github/workflows/android-apk.yml`, `openapi.json`, `render.yaml`, and `vercel.json`. |
| `577bed4` | Completed M1–M3 (database migrations `001`–`007`, Express backend `/api/v1`, 13/13 contract tests on Neon `dev`, both Vite portals). |

---

## 5. Security & Architecture Rules to Preserve

- **No raw RFID UIDs** in URLs, logs, `audit_log`, or persistent device storage. Android sends `{ uidHex, gateId, deviceId }` inside the HTTPS POST body of `POST /api/v1/gate/cards/resolve`; the backend hashes it with keyed HMAC.
- **No secrets in Git:** `.env`, `.env.local`, `.neon`, `*.jks`, `*.keystore`, and `keystore.properties` are gitignored.
- **Owner-only locks:** exit locks deny exit for everyone (including owner); no admin override.
- **Option D offline safety:** `OFFLINE_EXCEPTIONS_ENABLED` stays `false` until college SOP approval.
- **In-place Android updates:** keep `applicationId = "com.gaadiadda.college.gatekeeper"`, the same GitHub release keystore secrets (`GA_KEYSTORE_BASE64`, `GA_KEYSTORE_PASSWORD`, `GA_KEY_ALIAS`, `GA_KEY_PASSWORD`), and let CI auto-increment `versionCode` via `github.run_number`.

---

## 6. Verification Status

| Check | Status | Notes |
|---|---|---|
| Backend contract, concurrency (`T09`) & offline sync (`T15`/`T19`) tests | **PASS (13/13)** | Run on live Neon `dev` branch |
| Neon `production` migrations `001`–`007` + idempotency + seed | **PASS** | Verified against live Render login (`200`) |
| Live Render `test@lab` login + `/gate/cards/resolve` | **PASS** | `200 OK`, no `401`/`403` |
| Web production builds (`npm run build`) | **PASS** | Backend syntax check + Student Portal + Admin Dashboard |
| GitHub Actions Android APK build (Run #4, `fbe50e6`) | **PASS** | Subsequent run triggered by `a3fd128` |
| BLE v1 binary frame host codec test (optional ESP32 path) | **PASS (4/4)** | Python simulated test only |
| Physical HC-05 + RC522 card tap test on Android phone | **PENDING** | Verify live end-to-end with a real paired `HC-05` |
| Interactive browser / accessibility QA (`T22`) & backup/restore (`T24`) | **NOT RUN** | Required before real campus pilot |
| Android Room SQLCipher/Keystore encryption at rest | **PENDING** | Required before offline pilot use |

---

## 7. Next Steps

1. Confirm the GitHub Actions run for `a3fd128` finishes green, download and install the APK, and verify the **Show/Hide password** toggle.
2. Pair **`HC-05`** in Android Bluetooth Settings (PIN `1234` or `0000`), sign in as `test@lab`, confirm the green **`● READER CONNECTED (HC-05)`** badge, link a real test card in **LINK** mode, then test **ENTRY / EXIT**.
3. On **Vercel** (both Student Portal & Admin Dashboard), confirm `VITE_API_BASE_URL` is empty/removed and redeployed so both sites use the same-origin `/api/*` proxy.
4. Before real campus pilot: replace/suspend synthetic & lab test accounts (`admin.synth`, `gatekeeper.synth`, `test@lab`), add Room encryption at rest, complete `T22`/`T24` drills, and resolve open items in `docs/DECISIONS.md`.

---

## 8. Useful Commands

```powershell
# Local dev (3 terminals; local .env files stay empty to use Vite proxy -> http://127.0.0.1:3000)
npm start
npm run dev:student
npm run dev:admin

# Build & backend contract tests (runs against Neon dev via .env.local)
npm run build
npm test

# Re-run migrations safely
node --env-file-if-exists=.env.local Web/Database/migrate.js
```
