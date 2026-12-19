# Milestone implementation plan
All tasks are NOT STARTED; this kit is a design handoff.
| Milestone | Owner area | Deliverables | Exit criteria/dependencies |
|---|---|---|---|
| M0 | Team | confirm decisions and hardware, repo setup, contract agreement | open blockers logged; synthetic env ready |
| M1 | Backend/DB | migrations, auth, scoped roles, student and vehicle registration | clean migration, role tests, duplicate IDs/plates rejected |
| M2 | Backend/DB | card link/resolve, shares, lock, gate visits, audit | transaction/concurrency tests + API contract |
| M3 | Web | both portals with original branding | responsive UI, functional API integration, error states |
| M4 | Android/Hardware | BLE mock + real reader transport, online gate workflow | physical card test, link/entry/exit, disconnect/retry |
| M5 | Backend/Android | offline cache, provisional entry, queue sync, conflict dashboard | offline/reboot/duplicate tests; exception disabled pending sign-off |
| M6 | Team | staging integration, security review, backup/restore, pilot SOP | acceptance tests, actual device evidence, college approval |
| M7 | Team | limited pilot, support and rollback readiness | named gate/device/staff; monitored issue log |
Parallelize M3 mock clients and M4 BLE mock after M1 API contract frozen. M2 final contract blocks end-to-end UI integration. No real deployment before M6. Update status and handoffs after each task.
## Later phases
Notifications, more campus roles, advanced analytics, expansion to other institutions, approved hardware upgrades. Each needs its own requirements and privacy review.
