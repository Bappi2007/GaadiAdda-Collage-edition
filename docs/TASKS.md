# Milestone implementation plan
Status updated 2026-12-19. Neon `dev` branch (`br-plain-rice-bn001vxc`) holds M1–M2–M5 schema & tests; `production` remains untouched.
| Milestone | Owner area | Deliverables | Status |
|---|---|---|---|
| M0 | Team | confirm decisions and hardware, repo setup, contract agreement | IN PROGRESS (spec scaffolded; pilot decisions in DECISIONS.md open) |
| M1 | Backend/DB | migrations, auth, scoped roles, student and vehicle registration | DONE on Neon `dev` |
| M2 | Backend/DB | card link/resolve, shares, lock, gate visits, audit | DONE on Neon `dev` |
| M3 | Web | both portals with original branding | BUILT (Vite builds PASS; browser QA / T22 pending) |
| M4 | Android/Hardware | BLE mock + real reader transport, online gate workflow | PARTIAL (frame v1 codec, mock driver, Option D policy & Kotlin sources scaffolded; APK/firmware build & real hardware BLOCKED) |
| M5 | Backend/Android | offline cache, provisional entry, queue sync, conflict dashboard | PARTIAL (backend `/gate/cache`, `/gate/sync`, Option D disabled gate + Android `OfflinePolicy.kt` ready; encrypted Room queue & device tests pending) |
| M6 | Team | staging integration, security review, backup/restore, pilot SOP | NOT STARTED (requires T22, T24, T25, security review & pilot sign-off) |
| M7 | Team | limited pilot, support and rollback readiness | NOT STARTED (requires M6 exit & college approval) |

Do not deploy against `production`, import real student data, or enable manual offline exits without sign-off.
## Later phases
Notifications, more campus roles, advanced analytics, expansion to other institutions, approved hardware upgrades. Each needs its own requirements and privacy review.
