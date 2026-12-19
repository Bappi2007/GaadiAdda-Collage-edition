# System architecture
```mermaid
flowchart LR
  RFID[College ID card] --> Reader[Compatible RFID reader]
  Reader --> MCU[ESP32 firmware]
  MCU -->|BLE GATT| Android[Gatekeeper Android]
  Android --> Room[(Encrypted local cache / queue)]
  Android -->|HTTPS JSON| API[Express API]
  Student[Student Portal] -->|HTTPS| API
  Admin[College Admin Dashboard] -->|HTTPS| API
  API --> DB[(PostgreSQL)]
```
## Boundaries
- Web apps use shared HTTPS REST contracts, independent builds and role-bound sessions. Web clients never connect directly to PostgreSQL.
- Android is BLE central and HTTP client; only authorized staff devices access restricted gate operations. Room is local working cache; not authoritative for exit.
- ESP32 is BLE peripheral and RFID reader transport only; no student records, internet or exit policy.
- API modules: auth; students/cards; vehicles/shares/locks; gates/devices; visits/decisions; offline reconciliation/exceptions; admin/audit. All mutations validate inputs and role/resource scope in service layer; repository layer uses parameterized SQL.
- DB is authoritative. Audit append-only for application roles. Outbox is optional for later notifications, not required in MVP.
## API request path
Validate HTTP/session → authorize permission and campus/gate scope → normalize/validate payload → transaction → lock and validate current state → mutate and audit → commit → respond; safe domain denials are persisted without partial state changes.
## Environments
Local synthetic dev, isolated staging and approved campus pilot. Separate database, credentials, origins and reader/device registrations. API TLS required outside loopback; avoid exposing DB.
