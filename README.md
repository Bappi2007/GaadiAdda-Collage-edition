# GaadiAdda College Edition

GaadiAdda helps campus gatekeepers check whether a student can bring a vehicle into campus or take it out. The gatekeeper scans a college card, checks the physical plate against the selected vehicle and confirms the action. The API checks authorization and records the visit. The software does not operate a barrier.

**Development status** • The web apps, API and database can run together with synthetic data. The Android client includes reader integrations. Physical scan delivery and campus procedures still need verification before a pilot.

<p align="left">
  <a href="https://github.com/Bappi2007/GaadiAdda-Collage-edition/releases/latest/download/GaadiAdda-Gatekeeper.apk">
    <img src="https://img.shields.io/badge/Download_Gatekeeper_App-Android_APK-082B68?style=for-the-badge&logo=android&logoColor=FF6900" alt="Download Gatekeeper Android App (APK)" />
  </a>
  &nbsp;
  <a href="https://github.com/Bappi2007/GaadiAdda-Collage-edition/releases">
    <img src="https://img.shields.io/badge/All_Releases-View_History-FF6900?style=for-the-badge&labelColor=082B68" alt="View All Releases" />
  </a>
</p>

## Run the web stack

Use Node.js 22.13+ with npm and an isolated PostgreSQL database that supports the pgcrypto extension. Run these commands from the repository root. Each web package has its own lockfile.

```sh
npm ci
npm --prefix Web/Backend ci
npm --prefix Web/Frontend/Student-Portal ci
npm --prefix Web/Frontend/Admin-Dashboard ci
```

Create or edit **.env.local in the repository root**. Keep it out of Git. Point both connections at the same development database. For local PostgreSQL, both can use the same direct URL.

| Variable | Purpose |
| --- | --- |
| DATABASE_URL | Runtime queries and API tests. Use a pooled URL when available. |
| DATABASE_URL_UNPOOLED | Direct connection for migrations and seeding. |
| JWT_ACCESS_SECRET, UID_HMAC_SECRET, CARD_REF_SECRET | Set separate random secrets for shared environments. Production requires at least 16 characters each. |
| SEED_ADMIN_PASSWORD, SEED_GATEKEEPER_PASSWORD | Optional overrides for synthetic staff accounts. Use the same values for seeding and tests. |

Review [backend settings](Web/Backend/src/config/env.js) for additional options. Never put secrets in Vite variables.

### Prepare the database

Confirm the database target before continuing. The seed and contract tests write data. Use synthetic data only.

```sh
node --env-file=.env.local Web/Database/migrate.js
node --env-file=.env.local Web/Database/seeds/seed_synthetic.js
```

The [migration runner](Web/Database/migrate.js) skips previously applied migrations. The [seed script](Web/Database/seeds/seed_synthetic.js) creates a campus, gate, device, staff accounts and gate assignment. It does not populate a student roster.

### Start the services

Run each command in a separate terminal from the repository root.

| Command | Open | What to check |
| --- | --- | --- |
| `npm start` | [API health](http://localhost:3000/health) | Both status and database should report `ok`. HTTP 503 means the database check failed. |
| `npm run dev:student` | [Student Portal](http://localhost:5173) | Vehicle registration, sharing and exit locks |
| `npm run dev:admin` | [Admin Dashboard](http://localhost:5174) | Sign in as `admin.synth` and check the seeded gate and device. |

Both React apps use Vite to proxy `/api` and `/health` to port 3000. Leave `VITE_API_BASE_URL` unset for this setup. For a separate API host, set it to the API origin and allow the web origins in `CORS_ORIGINS`. The Express routes are mounted under `/api/v1`.

## Verify the build

| Command from the root | Coverage |
| --- | --- |
| `npm run build` | Checks backend JavaScript syntax and builds both web apps. |
| `npm test` | Runs [API contract tests](Web/Backend/tests/contract/api.test.js) against the prepared database. The suite starts its own server. |
| `python Hardware/ESP32-RFID/tests/test_ble_frame_v1.py` | Checks the Python implementation of the BLE frame format. Firmware and physical scans require separate tests. |

## Android and card readers

[![Download Gatekeeper APK](https://img.shields.io/badge/Download_APK-GaadiAdda_Gatekeeper-082B68?style=for-the-badge&logo=android&logoColor=FF6900)](https://github.com/Bappi2007/GaadiAdda-Collage-edition/releases/latest/download/GaadiAdda-Gatekeeper.apk)

Download the latest **Gatekeeper Android App** directly from [GitHub Releases](https://github.com/Bappi2007/GaadiAdda-Collage-edition/releases/latest) (Android 8.0 / API 26+). Signed CI builds share the same application ID and keystore, so new releases install as **in-place updates** without uninstalling.

The [gatekeeper app](Android/Gatekeeper-App/) uses Kotlin, Jetpack Compose, Room (SQLCipher) and Retrofit. It supports Android API 26 and later. Match the [Android workflow](.github/workflows/android-apk.yml) with JDK 17, Gradle 8.10.2 and Android SDK 35.

The default API URL points to a hosted service. To test against your own environment, replace the example below with an HTTPS origin reachable from the phone. Keep the trailing slash.

```sh
cd Android/Gatekeeper-App
gradle testDebugUnitTest
gradle assembleDebug -PapiBaseUrl=https://dev.example.org/
```

The app includes HC-05 Bluetooth Classic serial and ESP32 BLE GATT clients. See the [ESP8266 RC522 + HC-05 bridge](Hardware/ESP8266-RC522-HC05/README.md) for the verified `D1`/`D2` (`9600` baud) wiring and sketch. The [ESP32 directory](Hardware/ESP32-RFID/) contains a C frame codec, reader interface and mock driver. Confirm the board, reader, wiring and card protocol before connecting hardware. See [Android](docs/ANDROID.md) and [hardware](docs/HARDWARE.md).

## Gate policy and pilot limits

- A card scan alone grants no access. The server checks authorization and owns committed state. Gatekeepers must verify the physical plate.
- After registration, a gatekeeper verifies identity and links the student card. Students can share vehicles temporarily or permanently. A recipient uses their own card. An owner lock blocks exit for everyone, including the owner. There is no lock override.
- Offline entry is provisional and subject to cache freshness and server reconciliation. Keep `OFFLINE_EXIT_ENABLED` and `OFFLINE_EXCEPTIONS_ENABLED` false. Follow [Option D](docs/OFFLINE-SYNC.md) and campus emergency procedures when verification is unavailable.
- The code includes faculty registration, visitor records and plate scanning. The [approved initial scope](docs/DECISIONS.md) covers students only. Faculty and visitor functionality needs explicit policy approval before live use.
- Keep raw card identifiers, student data, credentials and tokens out of logs, demos and Git. Resolve the [open pilot decisions](docs/DECISIONS.md#open-questions-before-live-use) before deployment.

## Project guide

| Area | Source and documentation |
| --- | --- |
| Product | [Requirements](docs/PRD.md) · [Workflow](docs/WORKFLOW.md) · [Business rules](docs/BUSINESS-LOGIC.md) · [Architecture](docs/ARCHITECTURE.md) |
| Services | [Backend](Web/Backend/) · [API contract](docs/API.md) · [Database](Web/Database/) · [Schema guide](docs/DATABASE.md) · [Security](docs/SECURITY.md) |
| Web | [Student Portal](Web/Frontend/Student-Portal/) · [Admin Dashboard](Web/Frontend/Admin-Dashboard/) · [Brand assets](Shared/Branding/) · [Design](docs/DESIGN.md) |
| Delivery | [Tasks](docs/TASKS.md) · [Integration](docs/INTEGRATION.md) · [Testing](docs/TESTING.md) · [Deployment](docs/DEPLOYMENT.md) · [Component handoffs](docs/handoffs/) |

Before editing, read [AGENTS.md](AGENTS.md) and the [component briefs](docs/COMPONENT-PROMPTS.md).
