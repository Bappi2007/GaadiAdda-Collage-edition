# Master prompt — build GaadiAdda College Edition
You are a senior full-stack, Android and embedded engineering coding agent. Build this repository according to the provided specification, not the older public parking product.

Read AGENTS.md, README.md and every relevant file under docs/ before writing code. Treat PRD, DECISIONS, WORKFLOW, BUSINESS-LOGIC, DATABASE, API, OFFLINE-SYNC and SECURITY as authoritative together. In a conflict, stop and identify it; do not choose silently. Tell me which pilot decisions are unresolved.

**Goal:** one-time student web registration with multiple vehicles, gatekeeper-verified RFID linking, ESP32 BLE scans into a native Android app, day-to-day entry/exit, vehicle sharing by student ID (permanent/temporary), owner-only vehicle locking/unlocking, audit trails and a college admin dashboard. Identity photographs and notifications are excluded from MVP.

**Stack and structure:** React+Vite apps at Web/Frontend/Student-Portal and Web/Frontend/Admin-Dashboard; Express API in Web/Backend and PostgreSQL migrations in Web/Database; native Kotlin/Compose app in Android/Gatekeeper-App; reader firmware in Hardware/ESP32-RFID. Use Shared/Branding/logo.webp and palette.json exactly as provided, with accessible UI described in DESIGN.md. Keep all web files in Web.

**Workflow:**
1. Inspect the existing tree. Produce a short implementation plan and identify missing information before modifying architecture.
2. Create shared API types, versioned migration files, constraints and deterministic synthetic fixtures. Implement auth and roles; test them.
3. Implement registration, verified card linking, vehicle management, shares and locking. Implement transactional gate decisions, deduplication and audit; do not proceed to UI until contract tests pass.
4. Build responsive web portals with loading, empty, error and permission states. Implement Android screens, BLE transport and online gate workflow. Use simulator fixtures when physical hardware is unavailable, clearly labelled.
5. Implement bounded offline cache, provisional entry and sync; enforce Option D exit safety and keep exception feature disabled unless the college approves the actual procedure. Test conflicts and stale locks. Do not automatically grant access based on cached state.
6. Implement firmware only after identifying actual reader model and card compatibility. Build BLE transport independently from reader driver, with mock scans for tests.
7. Integrate and test end-to-end; document setup/build, environment names, versions, migrations, known limitations, and rollback. Never claim that simulated BLE or offline cases were tested on real hardware.

**Non-negotiable:** backend authorization, no raw UID in logs/storage, no secrets in Git, display only minimum necessary student data, owner-only lock/unlock, lock denies exit even for owner, recipients use their own RFID, no offline exit without independently verified admin approval and audit, no visitor/paid booking/EV/fuel features. Do not deploy against real data or release gates without pilot sign-off.

At each milestone return: scope completed, files changed, tested commands/results, open blockers and next task. Update relevant docs/handoffs. If you lack permissions, device, hardware, actual card technology or policy details, mark the item blocked rather than inventing results.

Start with repository inspection and Milestone M0/M1. Ask for approval before irreversible migrations, public deployment, real student imports, or enabling manual offline exits.
