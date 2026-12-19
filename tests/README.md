# Cross-component acceptance test status

Record actual evidence only (`PASS`, `FAIL`, `BLOCKED`, `NOT RUN`).

| Area | Command / Check | Status | Notes |
|---|---|---|---|
| Migrations `001`–`007` (idempotent) | `node --env-file-if-exists=.env.local Web/Database/migrate.js` (x2) | PASS | Neon `dev` branch only; `production` untouched |
| Synthetic seed | `node --env-file-if-exists=.env.local Web/Database/seeds/seed_synthetic.js` | PASS | Synthetic campus, gates, devices, staff only |
| Backend build + Web builds | `npm run build` | PASS | Backend `node --check` + Student-Portal + Admin-Dashboard Vite builds |
| Backend contract tests (T01–T05, T07–T15, T17, T19) | `npm --prefix Web/Backend test` | PASS (13/13) | Live Neon `dev` branch; 0 failed (66.6s) |
| BLE binary frame v1 codec (simulated) | `python Hardware\ESP32-RFID\tests\test_ble_frame_v1.py` | PASS | 4/4 host-side protocol tests; **NOT** physical hardware |
| Android unit tests / APK build | Gradle (`BleFrameParserTest.kt`) | BLOCKED | `java`/`gradle`/Android SDK not installed locally |
| ESP32 firmware compile & real card (T25) | PlatformIO / Arduino + physical card | BLOCKED | `pio`/`arduino-cli` missing; reader model/protocol unspecified |
| Interactive browser / a11y QA (T22) | Manual / Playwright | NOT RUN | Vite dev servers ready via `npm run dev:student` / `npm run dev:admin` |
| Backup/restore drill (T24) | Staging restore test | NOT RUN | Requires M6 staging approval |
