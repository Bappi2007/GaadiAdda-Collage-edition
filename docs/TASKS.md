# Milestone implementation plan
Status updated 2026-12-19. Physical RFID reader hardware is **ON STANDBY** per user direction. Neon `dev` branch (`br-plain-rice-bn001vxc`) holds M1–M5 schema & tests; `production` remains untouched.
| Milestone | Owner area | Deliverables | Status |
|---|---|---|---|
| M0 | Team | repo setup, branding verification, contract docs | DONE (dev); pilot policy items in DECISIONS.md open |
| M1 | Backend/DB | migrations 001–007, synthetic seed, auth, roles, registration | DONE on Neon `dev` |
| M2 | Backend/DB | card link/resolve, shares, lock, gate visits, idempotency, audit | DONE on Neon `dev` (13/13 tests PASS incl. T09 race) |
| M3 | Web | Student Portal + Admin Dashboard (full management actions) | DONE (production builds PASS; browser QA / T22 pending) |
| M4 | Android | Gradle KTS, Retrofit API, Room entities, Compose UI, BLE v1 parser, mock scanner | SOURCE COMPLETE (JDK/Android SDK build pending); RFID reader hardware **ON STANDBY** |
| M5 | Backend/Android | `/gate/cache`, `/gate/sync`, Option D disabled gate, `OfflinePolicy.kt` + tests | DONE (software layer); encrypted Room/Keystore device test pending |
| M6 | Team | OpenAPI 3.1 (37 paths), secret hygiene, security headers | IN PROGRESS (software checks PASS; T22, T24, T25 & pilot SOP open) |
| M7 | Team | limited pilot, support and rollback readiness | NOT STARTED (requires M6 exit & college approval) |

Do not deploy against `production`, import real student data, or enable manual offline exits without sign-off.
