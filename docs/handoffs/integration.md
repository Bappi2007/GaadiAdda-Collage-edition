# integration handoff

- Status: IN PROGRESS (Backend/DB + Web builds + BLE v1 host codec verified; physical hardware, Android APK, and pilot SOP open)
- Owner: coding agent
- Scope: Cross-component integration; INTEGRATION, TESTING, DEPLOYMENT.
- Date / branch / milestone: 2026-12-19 / `feat/m0-m1-bootstrap` / M0–M5
- Evidence summary:
  - Database migrations `001`–`007` + synthetic seed on Neon `dev` (`br-plain-rice-bn001vxc`) — PASS (`production` untouched).
  - `npm run build` (Backend syntax check + Student-Portal + Admin-Dashboard) — PASS.
  - `python Hardware\ESP32-RFID\tests\test_ble_frame_v1.py` — PASS (4/4, simulated binary protocol only).
  - `Web/Backend/openapi.json` — valid OpenAPI 3.1.0 spec (37 paths) matching implemented `/api/v1` contract.
  - Tracked-file secret hygiene audit (`git ls-files`) — zero `.env.local`/`.neon`/credential files tracked.
  - Live header & envelope check — `X-Powered-By` disabled, `x-request-id` emitted, `/health` 200, unauthenticated `/api/v1/admin/students` 401.
- Safety gates still closed:
  - Neon `production` migrations NOT run.
  - `OFFLINE_EXCEPTIONS_ENABLED` = `false`.
  - No real student data imported.
  - Branch `feat/m0-m1-bootstrap` kept separate from `main`.
- Blockers: Pilot decisions in `docs/DECISIONS.md`, Android SDK/Gradle, ESP32 toolchain & reader specs, live browser QA (T22), backup/restore drill (T24), physical hardware test (T25).
- Next action: Commit & PR `feat/m0-m1-bootstrap`, run interactive web QA (T22), and resolve open pilot decisions before M6 staging/pilot.

## 2026-12-23 README refresh

Updated README.md, docs/TASKS.md and this handoff. No migration, environment, endpoint or application changes. npm run build passed, npm test passed 16/16 on dev, and python Hardware/ESP32-RFID/tests/test_ble_frame_v1.py passed 4/4. Local README paths resolve. No lint script. Fresh database setup was not exercised. Gradle unavailable locally. Next, verify HC-05 scan delivery on a phone and resolve campus scope and reader decisions before pilot use.
