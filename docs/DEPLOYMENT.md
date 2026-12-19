# Local, staging and pilot deployment
## Recommended layout
Vercel projects for both Vite apps (separate roots); Render service for Express (Web/Backend); managed PostgreSQL with restricted credentials or approved campus host. Confirm current provider limits, costs, regions and privacy suitability before choosing; no account resources created. Use campus-controlled DNS/TLS and authorized pilot access. Keep public health response minimal.
## Proposed environment variables
Backend: NODE_ENV, PORT, DATABASE_URL, WEB_ORIGINS, ACCESS_TOKEN_SECRET, REFRESH_TOKEN_SECRET (if needed by chosen design), RFID_HMAC_KEY, OFFLINE_CACHE_SIGNING_KEY, OFFLINE_CACHE_TTL_SECONDS, OFFLINE_EXCEPTIONS_ENABLED=false, LOG_LEVEL. Strong secrets from approved secret store; distinct environments; never commit values.
Web apps: VITE_API_BASE_URL only public configuration; no secrets.
Android: build-time API_BASE_URL (nonsecret), environment-specific application config; runtime enrollment and secure credentials. Firmware: board/reader pin config after hardware confirmed, reader identity and secure provisioning (no hardcoded shared secret).
## Setup steps
1. Install compatible Node/Postgres, Android SDK/JDK/Gradle and selected ESP32 toolchain. Pin versions after testing.
2. Create local DB; migrate; seed synthetic roles/vehicles. Set backend env; start API. Build portal projects separately. Startup commands finalized in each component README when package files exist.
3. Set Android API URL for emulator/device (local emulator host mapping if needed); use encrypted staging TLS on real devices; build debug APK. Select confirmed board/reader and build firmware. Do not expose development endpoints to public network.
4. Stage migrations on backup/copy; verify health, role checks, CORS, TLS, cache, audit and tests. Configure production secrets and least-privilege DB role. Provision staff/device manually.
## Release checklist
College privacy/verification/offline/safety approval; backup and proven restore; staging acceptance; no test credentials; actual device/card test; monitor queue age, decision errors, latency and audit; support contact and escalation. Keep manual exception flag false until separate sign-off.
## Rollback
Stop new gate authorizations if unsafe; preserve queue/audit and switch to college's approved manual process. Roll back app/API to compatible version; use forward-fix migrations, restore only through supervised plan preserving real events; reconcile physical visits before reopening. Rotate compromised keys; record incident.
