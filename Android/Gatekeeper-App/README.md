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
- `ui/theme/GaadiAddaTheme.kt` & `ui/components/GaadiAddaComponents.kt` — strict 4-colour Material 3 theme, typography, shapes, vector icons, and reusable flat components
- `ui/GatekeeperViewModel.kt` — rotation-safe `ViewModel` + `StateFlow`, stale-callback guard (`operationToken`), local-first verification, frozen `eventId` retry payload
- `ui/GatekeeperScreen.kt` — Login, Home (**Entry**, **Exit**, **Link RFID**, secondary **Plate Check (Visitor / Lookup)**), **Reader**, **History & Sync**, **Settings**
- `ui/PlateScannerScreen.kt`, `ocr/PlateOcrAnalyzer.kt`, `domain/IndianPlateParser.kt` — offline CameraX + **bundled** Google ML Kit Latin OCR (`com.google.mlkit:text-recognition:16.0.1`) for non-student/visitor plate screening & visual verification
- `data/local/GaadiAddaDatabase.kt`, `GaadiAddaEntities.kt`, `GateVerificationDao.kt`, `SyncLookupKeyStore.kt` — SQLCipher-encrypted Room database (256-bit passphrase wrapped in Android Keystore) storing keyed HMAC-SHA256 card digests (zero raw UIDs)
- `sync/AutoSyncEngine.kt`, `sync/SyncWebSocketClient.kt`, `work/OfflineSyncWorker.kt` — single-flight mutex-guarded bootstrap/incremental delta sync, 15s foreground coroutine polling, WebSocket delta hints (`/ws/gate-sync`), WorkManager exponential backoff retries
- `domain/LocalGateVerifier.kt` — pure-Kotlin verifier enforcing leading-`0x00`-preserving HMAC-SHA256 matching, owned/shared access, expiry, exit locks, duplicate-entry/missing-visit checks, clock rollback/reboot detection, and configurable offline freshness windows
- `data/GatekeeperApi.kt`, `data/ApiClient.kt`, `data/GateRepository.kt` — Retrofit/OkHttp HTTPS client (no body logging)
- `ble/ScanSource.kt` — `Hc05SppScanSource.kt` (confirmed ESP8266 + RC522 + HC-05 SPP hardware) and `Esp32BleGattClient.kt` (proposed BLE GATT v1 UUIDs, configurable)
- `src/debug/` & `src/release/` — debug-only simulation fixtures strictly excluded from release builds

## Offline Vehicle Number Plate OCR Rules (Non-Student / Visitor Screening)
- **Bundled on-device model:** Uses `com.google.mlkit:text-recognition:16.0.1` + CameraX `1.4.1` so OCR works 100% offline with zero Play Services download.
- **No image retention:** `ImageAnalysis.Analyzer` processes `ImageProxy` frames strictly in memory and calls `imageProxy.close()` immediately after recognition. No vehicle photo is ever saved to disk, database, or network.
- **Indian plate validation:** Supports all official State/UT RTO codes (`MH12AB1234`, `KA01M1234`, `DL4CAF1234`, `GJ051234`), Bharat `BH` series (`22BH1234AA`, year `>= 21`), 2-line stacked plates, `IND` sticker noise filtering, and conservative positional OCR confusion repair (`O/Q/D→0`, `I/L→1`, `Z→2`, `S→5`, `G→6`, `B→8`).
- **Manual Visitor / Non-Student Entry & Exit (`visitor_entries`, Room v2 `MIGRATION_1_2`):**
  - **Entry:** Scan number plate offline with CameraX + bundled ML Kit → review/edit detected plate → enter **Visitor Full Name** → tap **Confirm Visitor Entry**. Saved immediately in encrypted Room DB and synced to `POST /api/v1/gate/visitors/entry`. Duplicate open entries are blocked (`ALREADY_INSIDE`).
  - **Exit:** Scan/search plate → matches open visitor entry locally (or online via `GET /api/v1/gate/visitors/open` if recorded at another gate) → tap **Confirm Visitor Exit**. Closes atomically and syncs to `POST /api/v1/gate/visitors/exit`.
  - **Security separation:** Registered student/faculty plates are **blocked** from Visitor mode (`REGISTERED_VEHICLE_USE_RFID`) so RFID verification and owner exit locks can never be bypassed. No automatic gate opening and no vehicle images stored.
  - **DB migration:** Backend uses [010_visitor_entries.sql](../../Web/Database/migrations/010_visitor_entries.sql) (separate from `visits`); Admin audits via `GET /api/v1/admin/visitors`.

## Verification Note
- No JDK / Gradle / Android SDK is installed on this Windows host, so `testDebugUnitTest`, `lintDebug`, `assembleDebug`, and `assembleRelease` must run in Android Studio or GitHub Actions (`.github/workflows/android-apk.yml`).
- Physical testing checklist before pilot: CameraX focus/torch on outdoor Indian HSRP & 2-line plates, camera permission denial fallback, manual plate edit & match accuracy, zero image files written to app storage, bundled ML Kit working in Airplane Mode, SQLCipher native library packaging (`16KB` page-size), and ESP32/HC-05 RFID end-to-end flow.
- Test suites under `app/src/test/`: `IndianPlateParserTest.kt`, `LocalGateVerifierTest.kt` (includes 10,000-student lookup benchmark), `OfflineSyncFlowTest.kt`, `GatekeeperScreenModelTest.kt`, `OfflinePolicyTest.kt`, `ApiClientTest.kt`, `BleFrameParserTest.kt`, `Esp32BleDedupTest.kt`, `Hc05SppClientTest.kt`.
