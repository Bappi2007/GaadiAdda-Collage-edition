# Integration and team handoff
1. Team agrees API paths, DTOs, reason codes, schema and BLE frames; use synthetic fixtures matching docs.
2. Backend exposes staging health and reproducible seed; database owner supplies migration revision only (not private credentials).
3. Web and Android use configured API URL; build mock clients against same contract until backend available.
4. Hardware and Android exchange BLE protocol tests first, then physical test card and actual ESP32. Confirm secure enrollment and actual card compatibility.
5. Run registration → RFID link → entry → share → lock → denied exit → unlock → authorized exit with same student/vehicle fixture. Repeat with recipient and expiry/revocation.
6. Simulate network loss, lost response, duplicate events, two gatekeepers and stale cache. Validate app queue, backend logs and admin review. No real exception path until approved.
7. Document versions, environment variables and run commands. Merge component changes via PRs or coordinated sequential merges; pull latest before changing shared contracts. No copying entire folders blindly.
## Handoff template
- Status: NOT STARTED / IN PROGRESS / BLOCKED / DONE
- Owner, date, milestone, commit/PR reference
- Changed files and interfaces
- API paths/DTOs/schema revision or BLE version; env/config names (never values)
- Commands and actual results, physical vs simulated
- Open issues, assumptions, dependencies
- Next action and who needs to integrate
