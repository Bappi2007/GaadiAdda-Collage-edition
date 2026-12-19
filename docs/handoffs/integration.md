# integration handoff

- Status: IN PROGRESS (Backend/DB + Web builds + BLE v1 host codec verified; physical hardware, Android APK, and pilot SOP open)
- Owner: coding agent
- Scope: Cross-component integration; INTEGRATION, TESTING, DEPLOYMENT.
- Date / branch / milestone: 2026-12-19 / `feat/m0-m1-bootstrap` / M0–M5
- Evidence summary:
  - Database migrations `001`–`007` + synthetic seed on Neon `dev` (`br-plain-rice-bn001vxc`) — PASS (`production` untouched).
  - `npm run build` (Backend syntax check + Student-Portal + Admin-Dashboard) — PASS.
  - `python Hardware\ESP32-RFID\tests\test_ble_frame_v1.py` — PASS (4/4, simulated binary protocol only).
  - `npm --prefix Web/Backend test` — contract/concurrency/offline-sync suite against live Neon `dev`.
- Safety gates still closed:
  - Neon `production` migrations NOT run.
  - `OFFLINE_EXCEPTIONS_ENABLED` = `false`.
  - No real student data imported.
  - Branch `feat/m0-m1-bootstrap` kept separate from `main`.
- Blockers: Pilot decisions in `docs/DECISIONS.md`, Android SDK/Gradle, ESP32 toolchain & reader specs, live browser QA (T22), backup/restore drill (T24), physical hardware test (T25).
- Next action: Commit & PR `feat/m0-m1-bootstrap`, run interactive web QA (T22), and resolve open pilot decisions before M6 staging/pilot.
