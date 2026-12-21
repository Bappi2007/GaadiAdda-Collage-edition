# GaadiAdda College Edition — Gatekeeper Android App

Native Kotlin / Jetpack Compose / Material 3 gatekeeper client for `com.gaadiadda.college.gatekeeper`.

## Branding Rules (Strict 4-Colour Palette)
Only these four colours are used across `GaadiAddaTheme` and all screens (no dark theme, no dynamic colour, no gradients, no extra semantic colours):
- **Navy Blue:** `#082B68` (text, primary buttons, icons, outlines)
- **Vibrant Orange:** `#FF6900` (selected mode, focus, accents; paired with Navy text)
- **White:** `#FFFFFF` (main background, cards, text on Navy)
- **Light Grey:** `#F3F6FA` (secondary surfaces and panels)

The canonical `ic_launcher_logo.webp` is copied byte-for-byte from `Shared/Branding/logo.webp` (`SHA-256: 9137FEB892C39CC20170380D564167374B398E8AF723390AFE851BB326016F0A`) with a separate `"College Edition"` subtitle.

## Architecture
- `ui/theme/GaadiAddaTheme.kt` — strict 4-colour Material 3 theme
- `ui/GatekeeperViewModel.kt` — rotation-safe `ViewModel` + `StateFlow`, stale-callback guard (`operationToken`), frozen `eventId` retry payload
- `ui/GatekeeperScreen.kt` — Login, Home (**Entry**, **Exit**, **Link RFID**), **Reader**, **History & Sync** (device-local), **Settings**
- `data/GatekeeperApi.kt` & `data/ApiClient.kt` — Retrofit/OkHttp HTTPS client (no body logging)
- `data/GateRepository.kt` — real API integration verifying echoed `eventId` and handling `HTTP 200` with `DENIED` and `RESULT_UNKNOWN`
- `data/SecureSessionStore.kt` & `data/LocalHistoryStore.kt` — Android Keystore `AES/GCM/NoPadding` encrypted storage; operator-scoped local history with zero raw UIDs
- `ble/ScanSource.kt` — shared transport interface
  - `ble/Hc05SppScanSource.kt` wrapping existing `Hc05SppClient.kt` / `Hc05Frames.kt` (confirmed physical ESP8266 + RC522 + HC-05 Classic BT SPP hardware)
  - `ble/Esp32BleGattClient.kt` (proposed ESP32 BLE GATT v1 UUIDs `8b4d1000..1003`, configurable, untested on physical ESP32 hardware)
- `src/debug/` — debug-only `MockBleScanner.kt` and `DebugSimulationProvider.kt` (excluded from release builds)
- `src/release/` — `ReleaseSimulationProvider.kt` (no-op; zero fake fixtures or login bypasses)

## Verification Note
- No JDK / Gradle / Android SDK is installed on this Windows host, so `testDebugUnitTest`, `lintDebug`, and `assembleDebug` must run in Android Studio or GitHub Actions (`.github/workflows/android-apk.yml`).
- Physical ESP32 BLE GATT hardware tests and Room SQLCipher migration remain pending.
- Offline exit exceptions remain disabled (`OfflinePolicy.OFFLINE_EXCEPTIONS_ENABLED = false`).
