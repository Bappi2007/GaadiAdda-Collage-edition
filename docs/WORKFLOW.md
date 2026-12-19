# End-to-end workflow
## 1. One-time onboarding
1. Student opens portal; creates account and enters name, student ID, department, branch/course, year, semester and one or more plates.
2. Backend normalizes and validates inputs; account remains PENDING_VERIFICATION.
3. At gate, verified gatekeeper searches student ID, checks official college card and registry/physical proof under college policy, then scans RFID.
4. ESP32 emits candidate UID over BLE. App confirms card belongs to displayed student and sends linking request online. Server rejects duplicate active UID or inactive student; atomically activates account/link, records gatekeeper and time.
5. Student can view verification status. Lost/replaced cards are revoked then linked again using the same verification flow.
## 2. Entry
1. Gatekeeper sets ENTRY mode, scans student's own card.
2. App resolves verified student; displays owned and currently shared eligible plates; gatekeeper visually compares actual plate and selects it.
3. Backend checks staff gate assignment, active card/student, vehicle, ownership/share, no open visit, and request idempotency; commits visit and audit in a single transaction.
4. App shows committed ENTRY AUTHORIZED only after server success. If network unavailable and approved cache policy permits entry, show PROVISIONAL ENTRY, persist event locally, queue sync; otherwise escalate or deny.
## 3. Exit
1. Gatekeeper selects EXIT mode and scans driver's own RFID. Match plate to physical vehicle and an existing visit.
2. Backend locks vehicle row, rechecks active access and open visit, checks current lock, and atomically closes the visit and audits decision. Locked vehicle => DENIED regardless of driver's ownership or share.
3. If online unavailable, Option D applies: deny known locks and invalid/stale access; otherwise allow only audited, independently authenticated admin exception with current authoritative verification. Without approval, deny authorization and use campus escalation procedure. Never show online success for a manual exception.
4. After reconnection sync events, confirm committed state or mark conflict for admin review; do not erase manual audit.
## 4. Sharing
Owner enters recipient Student ID, selects permanent or temporary dates, confirms. Backend verifies recipient, grants access; recipient uses their own linked card and can select shared plate. Owner can revoke at any time. Share is not ownership; cannot unlock or reshare. Check access at each entry/exit.
## 5. Vehicle lock
Owner selects vehicle and explicitly confirms lock or unlock. Server changes lock version and writes audit. All subsequent online exits re-evaluate fresh lock; UI cache must not authorize exit. Show current status and last refresh.
## 6. Admin operations
Review current visits, student status, card/device assignments, denial reasons, exception logs, queue conflicts, gatekeeper accounts. Reconcile errors with reason and immutable correction records rather than deleting logs. Disable compromised staff/device/card; retain record per approved retention policy.
