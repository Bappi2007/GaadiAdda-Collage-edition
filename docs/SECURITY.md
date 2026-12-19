# Security, privacy and safe operation
## Threats and controls
| Threat | Required control |
|---|---|
| Copied/emulated RFID UID | RFID is identifier, not authentication proof; physical identity and plate check, verified initial linking, revoke lost card; no claim of clone resistance |
| Spoofed BLE reader | Staff-device provisioning; expected service/reader identity; secure pairing/bonding and authenticated session where supported; no trust in advertised name alone |
| Replay and duplicates | Unique event IDs, server request hash, scoped card reference, expiry, transaction constraints |
| Student accesses someone else's record | Server role, campus and resource ownership checks; negative API tests |
| Staff misuse | Individually assigned accounts, restricted gate scope, audit, staff revocation; no shared admin password |
| Lock/exit race | Serialize vehicle mutations and exit; check fresh lock inside transaction; no optimistic exit |
| Offline tampering | Secure cache/queue, freshness, no automatic exit, independently approved exceptions only |
| SQL injection/XSS/CSRF | Parameterized queries, schema validation, escaped output, strict CORS, CSP, secure cookies/CSRF when used |
| Data leaks | TLS, salted modern password hashing (Argon2id recommended), refresh token hashing/rotation, key management, redacted logs and restricted DB roles |
## Local handling
Store Android sessions in Keystore-backed encrypted storage. Protect Room data at rest using an approved encryption method; do not assert Room encrypts automatically. Never persist raw UIDs or full roster unnecessarily. Firmware should not persist scans. Cache wipe/deprovision must preserve unresolved audit through controlled recovery, not expose it.
## Privacy
Collect student name, student number, academic details, plates and essential gate records only. No photo, biometric, location tracking beyond gate records, unnecessary phone fields or public lookup. Student lookup by exact ID scoped to gatekeeper/admin; share lookup returns minimum identity. Limit history/export and retention under college-approved policy. Obtain institutional privacy notice and access procedures before real student import.
## Operational safety
System is advisory authorization for human gatekeepers, not automated barrier control or vehicle seizure. A denial prompts established college escalation, never physical coercion or obstruction of emergency evacuation. Document emergency procedures outside access feature. Incident response: isolate affected device/account, preserve audit, revoke credentials, notify authorized college team, reconcile physical visits, rotate keys if needed.
