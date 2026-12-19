# Decisions and open questions
## Confirmed by project owner
- Students only in initial scope; gatekeeper verifies identity during RFID linking.
- ESP32 to Android via BLE; no student photos.
- Multiple vehicles per student; unique plate ownership.
- Permanent and temporary vehicle sharing, recipient uses own card.
- Owner locks/unlocks; lock blocks exit for everyone including owner.
- Option D hybrid offline exit: known lock/invalid access denied; otherwise independently admin-approved audited manual exception, or deny.
- Admin dashboard in MVP; notifications later.
- Web/Frontend/Student-Portal, Web/Frontend/Admin-Dashboard, Web/Backend, Web/Database are the web tree. React/Vite, Node/Express, PostgreSQL, Kotlin Android.
## Proposed implementation decisions (review before pilot)
- Password authentication for student/staff; online verification, short-lived access tokens and rotated refresh tokens; admin-created staff accounts.
- Vehicle lock is an exit lock, not physical immobilization; entry remains subject to normal entry policy. Clarify if college wants entry blocked too.
- Exit may use owner or currently authorized recipient, even if a different authorized person entered; record both actors. If share expired/revoked, student must contact owner/admin; admin cannot bypass a lock or create access without approved policy.
- Temporary shares use UTC start inclusive/end exclusive; permanent shares have no end. Grant to verified recipient only; no onward sharing. Vehicle ownership changes handled by verified administrative process, not automatic transfer.
- Offline entry provisional with preloaded verified cache; suggested max cache freshness 15 min, subject to college policy; sync conflicts reviewed, not silently overwritten.
- Offline exit exceptions disabled until an independently authenticated, fresh approval path can check authoritative lock/access, bind approval to exactly one action, and audit it. If no such path works, deny authorization and use human safety escalation.
- No physical restraint or obstruction of emergency evacuation. College emergency procedures take precedence over software and must be documented separately.
## Open questions before live use
1. Actual RFID reader model, card frequency/protocol, ESP32 board, compatibility, wiring/power and BLE security options.
2. College student roster/verification method and proof of vehicle ownership; institutional account policy.
3. Exact campus gate count, staff roster, device provisioning and offline exception communication/approval procedure.
4. Maximum offline cache age, handling of physical entry after a failed sync, lost-card procedure and emergency/safety SOP.
5. Data retention, deletion, privacy notice, incident access, backup policy, hosting location.
6. Vehicle types, student ID/plate formats and rules for ownership change; exit when student is inactive or no authorized driver remains.
7. Pilot traffic/load target, Android minimum supported OS and acceptable decision latency.
Do not treat these as settled. Use configurable safe defaults for development and synthetic tests; require sign-off before real deployment.
