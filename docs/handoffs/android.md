# android handoff

- Status: Local Android builds passed. Real phone and reader verification pending.
- Owner: coding agent
- Scope: Android/Gatekeeper-App; ANDROID, HARDWARE, API, SECURITY.
- Date / branch: 2026-12-19 / `main`
- Key files updated:
  - `Android/Gatekeeper-App/app/src/main/AndroidManifest.xml` (Classic BT SPP permissions + `MAIN`/`LAUNCHER` + padded canonical logo adaptive icon)
  - `Android/Gatekeeper-App/app/build.gradle.kts` (defaults `API_BASE_URL` to `https://gaadiadda-collage-edition.onrender.com/`, `DEFAULT_GATE_ID`/`DEFAULT_DEVICE_ID` matching `seed_synthetic.js`)
  - `Android/Gatekeeper-App/app/src/main/java/com/gaadiadda/college/gatekeeper/ble/Hc05SppClient.kt` (connects to paired `HC-05`, live `ReaderConnectionState`, `1500ms` dedupe, strict ASCII hex validation)
  - `Android/Gatekeeper-App/app/src/main/java/com/gaadiadda/college/gatekeeper/data/ApiClient.kt` (Retrofit client)
  - `Android/Gatekeeper-App/app/src/main/java/com/gaadiadda/college/gatekeeper/ui/GatekeeperScreen.kt` (Login screen, live green/amber/red reader connection indicator, auto-lookup vehicle plate selector, LINK mode, ENTRY/EXIT decisions)
  - `Android/Gatekeeper-App/app/src/main/java/com/gaadiadda/college/gatekeeper/MainActivity.kt` (runtime BT permission, auto-connect after login, auto `POST /api/v1/gate/cards/resolve` when ENTRY or EXIT is ready)
  - `Android/Gatekeeper-App/app/src/test/java/com/gaadiadda/college/gatekeeper/ble/Hc05SppClientTest.kt`

## HC-05 and LINK update, 2026-12-19

- The operator confirmed `btSerial.println(uid);`. In `ble/Hc05Frames.kt` and `ble/Hc05SppClient.kt`, serial data is assembled across packets, bounded and validated up to CR or LF. The UI distinguishes no data, incomplete lines, invalid data, repeated scans and a count of valid reads. No UID display or logging. Reconnect closes the previous socket.
- `MainActivity.kt` and `ui/GatekeeperScreen.kt` keep the first scan during confirmation and ignore taps during requests or displayed results. LINK requires an exact eligible lookup. Editing the ID, changing mode, disconnecting or waiting 30 seconds invalidates a pending card. The timeout is a local UI safeguard. Only confirm after in-person verification. The manifest removes the platform action bar and Compose respects safe drawing insets.
- No endpoint, migration, environment or release signing changes. Existing student lookup, resolve and link contracts apply. Android-local `.gitignore` excludes Gradle/Kotlin state and SDK paths.
- Local command from `Android/Gatekeeper-App` with JDK 17, Gradle 8.10.2 and SDK 35 was `gradle --max-workers 3 testDebugUnitTest lintDebug assembleDebug assembleRelease --continue`. Passed 15/15 including `ble/Hc05SppClientTest.kt` and `ui/GatekeeperScreenModelTest.kt`. Lint passed with 11 warnings after a first analysis failure while test files were being added. Debug and unsigned release built. In-place release updates still require the CI signing key.
- Next device check (T25) — sign out of other reader clients. Confirm the connection controls are below the status bar. Using authorized lab data, find an unlinked student, tap, change the ID and verify the confirmation disappears. Find again, tap, verify identity and confirm. Select ENTRY, remove and re-tap after two seconds, then verify student and vehicle lookup. Check EXIT separately. No physical tap, visual phone check or live API mutation was performed here.
- If the no-data message persists after taps, check that the ESP8266 sends bytes to the HC-05 at matching serial settings (expected 9600 baud). If unreadable, verify two hex digits per byte including leading zeros. Keep real UID values out of screenshots and logs.
