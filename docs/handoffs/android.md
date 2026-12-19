# android handoff

- Status: READY FOR CI APK BUILD (HC-05 Classic Bluetooth SPP + live Render backend wired)
- Owner: coding agent
- Scope: Android/Gatekeeper-App; ANDROID, HARDWARE, API, SECURITY.
- Date / branch: 2026-12-19 / `main`
- Key files updated:
  - `Android/Gatekeeper-App/app/src/main/AndroidManifest.xml` (Classic BT SPP permissions + `MAIN`/`LAUNCHER` + padded canonical logo adaptive icon)
  - `Android/Gatekeeper-App/app/build.gradle.kts` (defaults `API_BASE_URL` to `https://gaadiadda-collage-edition.onrender.com/`, `DEFAULT_GATE_ID`/`DEFAULT_DEVICE_ID` matching `seed_synthetic.js`)
  - `Android/Gatekeeper-App/app/src/main/java/com/gaadiadda/college/gatekeeper/ble/Hc05SppClient.kt` (connects to paired `HC-05`, live `ReaderConnectionState`, `1500ms` dedupe, strict ASCII hex validation)
  - `Android/Gatekeeper-App/app/src/main/java/com/gaadiadda/college/gatekeeper/data/ApiClient.kt` (Retrofit client)
  - `Android/Gatekeeper-App/app/src/main/java/com/gaadiadda/college/gatekeeper/ui/GatekeeperScreen.kt` (Login screen, live green/amber/red reader connection indicator, auto-lookup vehicle plate selector, LINK mode, ENTRY/EXIT decisions)
  - `Android/Gatekeeper-App/app/src/main/java/com/gaadiadda/college/gatekeeper/MainActivity.kt` (runtime BT permission, auto-connect after login, auto `POST /api/v1/gate/cards/resolve` on every scanned UID)
  - `Android/Gatekeeper-App/app/src/test/java/com/gaadiadda/college/gatekeeper/ble/Hc05SppClientTest.kt`
- Tested: XML verification passed locally; full Gradle unit tests + APK build run in GitHub Actions on push to `main`.
- Next action: Verify physical card tap on `HC-05` + Android phone against live Render backend.
