# Milestone implementation plan
Status updated 2026-12-19. The operator reports HC-05 connectivity with missing scan data. Device verification of the Android fix is pending. Neon `dev` holds the schema and tests. No database changes were made during this Android update.
| Milestone | Owner area | Deliverables | Status |
|---|---|---|---|
| M0 | Team | repo setup, branding verification, contract docs | DONE (dev); pilot policy items in DECISIONS.md open |
| M1 | Backend/DB | migrations 001–007, synthetic seed, auth, roles, registration | DONE on Neon `dev` |
| M2 | Backend/DB | card link/resolve, shares, lock, gate visits, idempotency, audit | DONE on Neon `dev` (13/13 tests PASS incl. T09 race) |
| M3 | Web | Student Portal + Admin Dashboard (full management actions) | DONE (production builds PASS; browser QA / T22 pending) |
| M4 | Android | HC-05 serial scans, automatic lookup, LINK confirmation, system bar insets | Local debug and unsigned release builds passed, 15/15 unit tests passed, lint 0 errors. T25 and phone layout check pending. See handoffs/android.md. |
| M5 | Backend/Android | `/gate/cache`, `/gate/sync`, Option D disabled gate, `OfflinePolicy.kt` + tests | DONE (software layer); encrypted Room/Keystore device test pending |
| M6 | Team | OpenAPI 3.1 (37 paths), secret hygiene, security headers | IN PROGRESS (software checks PASS; T22, T24, T25 & pilot SOP open) |
| M7 | Team | limited pilot, support and rollback readiness | NOT STARTED (requires M6 exit & college approval) |

Do not deploy against `production`, import real student data, or enable manual offline exits without sign-off.

## 2026-12-23 documentation

Completed the root README setup and verification guide. See the [integration handoff](handoffs/integration.md) for results and remaining device checks.
