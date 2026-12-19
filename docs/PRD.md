# Product requirements
## Objective
Reduce manual campus vehicle entry/exit logging and improve accountability without replacing the gatekeeper's physical checks. Initial users are enrolled students only. Multiple registered vehicles can belong to one student; each plate has one owner.
## Roles
- Student: register once, manage own profile/vehicles, view visits, grant/revoke access, lock/unlock own vehicles.
- Gatekeeper: verify first RFID link in person, scan cards, select physical plates, process entry/exit, see current gate decisions and report incidents. Cannot unlock a vehicle or grant shares.
- College admin: provision/revoke staff, manage gates/reader assignments, review students, vehicles, visits, exceptions, audits and sync conflicts; approve offline exceptions only within approved procedure. Cannot bypass vehicle locks.
## Functional requirements / acceptance
| ID | Requirement | Acceptance |
|---|---|---|
| R01 | Register student with name, student ID, department, branch/course, year, semester, credential | Duplicate student ID prevented; account awaits gatekeeper verification |
| R02 | Multiple vehicles, unique normalized plates | Duplicate plate rejected transactionally; owner visible only to authorized users |
| R03 | Gatekeeper RFID verification | In-person matching then one unique active card linked; audit created; online required |
| R04 | BLE scan | Authorized gatekeeper phone receives UID with event ID; repeated scan doesn't create duplicate visit |
| R05 | Entry | Verified student, valid active vehicle, active ownership/share, no open visit; physical match; successful online commit or flagged provisional offline entry |
| R06 | Exit | Active visit and valid access; online fresh lock check; known lock denies everyone; no duplicate exit |
| R07 | Vehicle sharing | Owner grants another verified student with own card; permanent or temporary; owner can revoke; server checks effective time |
| R08 | Owner locks/unlocks | Only owner can modify exit lock; locked exit denied for all, including owner; audited |
| R09 | Option D offline exit | Known lock/invalid/stale safety state denied; any eligible exception independently approved by admin and recorded; otherwise no exit authorization |
| R10 | Student portal | Registration, verification state, vehicle list, sharing, lock status, visit history, account |
| R11 | Gatekeeper app | Login, reader pairing, link, entry/exit, decision feedback, pending sync, manual exception reporting |
| R12 | Admin dashboard | Students, vehicles, gates, staff, active visits, logs, incidents, sync conflicts and exception audit |
| R13 | Recovery | Lost/replaced card revoked and relinked after verification; no silent reassignment |
| R14 | Reliability | Atomic visits and lock changes, idempotent gate actions, immutable application-level audit |
## Non-functional targets (proposed pilot targets)
- Online decision p95 under 2 seconds on normal campus network, excluding physical verification.
- Support mobile student browsers and a gate app usable outdoors; no reliance on color alone.
- Network retry must never duplicate or reverse a visit. Offline state visibly provisional, not proof of authorization.
- Time stored UTC and displayed Asia/Kolkata. College approves data retention, privacy notice and operational procedure.
- Minimum no-PII logging; staff roles constrained to assigned gate/institution.
## Out of scope
Student photographs, notifications, visitors/staff vehicle access, public parking, merchants, payments, bookings, EV/fuel, QR tickets, automatic barrier control, biometric verification. Notifications are later-phase.
