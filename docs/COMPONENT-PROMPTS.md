# Component prompts for parallel implementation
Paste the master prompt first into each agent, then append the appropriate assignment. Provide the entire repository, not only this page.

## Backend agent
Implement only Web/Backend plus backend tests and docs/handoffs/backend.md. Coordinate schema with database agent. Follow API, BUSINESS-LOGIC, OFFLINE-SYNC and SECURITY. Establish input validation, role scope, sessions and tests; implement registration, verified link, shared vehicle/exit lock and gate decisions transactionally. Use same event ID retry, unique open visit and safe audit. Do not trust client cache; no known locked exit or unapproved exception. Expose synthetic staging fixtures and report API contract changes before UI integration.

## Database agent
Implement only Web/Database and docs/handoffs/database.md. Follow DATABASE and BUSINESS-LOGIC. Create versioned PostgreSQL migrations, scoped foreign keys, unique normalized plates/active cards, partial unique open visits, audit, idempotency and seeds. Test clean install and concurrent mutations; coordinate lock order and rollback/recovery with backend agent. Do not import real student data.

## Web agent
Implement both apps in Web/Frontend and docs/handoffs/frontend.md. React/Vite with shared design mapping; preserve original logo and palette. Build student registration, status, vehicles, lock/share/history, and admin management, visits, gates/devices, staff, audit and conflicts. Every action must use authorized API with loading/error/empty states, no pretend success. Use mock fixtures only in explicit dev mode; replace with API before integration. Test keyboard/mobile and role guards.

## Android agent
Implement Android/Gatekeeper-App and docs/handoffs/android.md. Kotlin/Compose, BLE transport and secure data layer. Follow ANDROID, HARDWARE, API and OFFLINE-SYNC. Build scan/link, entry/exit, physical plate confirmation, result, pending sync. Cache decisions only for provisional entry under policy. Do not auto-authorize offline exit; feature disabled pending procedure. Test parser, queue, retries and actual device separately from simulation.

## Embedded agent
Implement Hardware/ESP32-RFID and docs/handoffs/hardware.md. Confirm board, reader model, card protocol, pin/power specs before wiring. Implement reader interface and mock, UID byte-preserving GATT protocol from HARDWARE, secure provisioning, debounce/ACK and redacted diagnostics. No student data, no write to cards, no gate relay. Coordinate phone and real board tests with Android agent.

## Integration/review agent
Read every handoff and contract. Work in tests/ and docs/handoffs/integration.md; propose patches to owners rather than overwriting others. Run TESTING.md scenarios, validate API/DB/BLE compatibility, test concurrency, offline conflicts, secure handling and actual hardware. Record which commands were actually executed, pass/fail/blocked, and rollback/pilot sign-off readiness. Never claim production readiness from mocks.
