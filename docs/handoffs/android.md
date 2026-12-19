# android handoff

- Status: IN PROGRESS (BLE frame v1 parser, mock scanner, Option D policy & manifest scaffolded; build BLOCKED locally)
- Owner: coding agent
- Scope: Android/Gatekeeper-App; ANDROID, HARDWARE, OFFLINE-SYNC, API, SECURITY.
- Date / branch / milestone: 2026-12-19 / `feat/m0-m1-bootstrap` / M4–M5
- Files changed:
  - `Android/Gatekeeper-App/app/src/main/AndroidManifest.xml`
  - `Android/Gatekeeper-App/app/src/main/java/com/gaadiadda/college/gatekeeper/ble/BleFrameParser.kt`
  - `Android/Gatekeeper-App/app/src/main/java/com/gaadiadda/college/gatekeeper/ble/MockBleScanner.kt`
  - `Android/Gatekeeper-App/app/src/main/java/com/gaadiadda/college/gatekeeper/domain/OfflinePolicy.kt`
  - `Android/Gatekeeper-App/app/src/test/java/com/gaadiadda/college/gatekeeper/ble/BleFrameParserTest.kt`
- Tested commands/results: NOT RUN — `java`/`javac`/`gradle`/Android SDK are not installed on this machine. Equivalent binary frame v1 contract verified in Python (`Hardware/ESP32-RFID/tests/test_ble_frame_v1.py`, 4/4 PASS).
- Blockers: Install Android Studio / JDK + Gradle wrapper; confirm minimum Android OS and device inventory; physical ESP32/card pairing test required before M6.
- Next action: Build Gradle wrapper, Compose screens, Retrofit/OkHttp client, Keystore-backed encrypted Room cache/queue, and run `BleFrameParserTest` + physical device integration tests.
