# PostgreSQL schema contract
This is the logical migration specification, not an executed migration. Use UUID primary keys, timestamptz UTC, foreign keys, NOT NULL unless marked optional, checked enums or CHECK constraints. Scope records by campus_id (single campus pilot); use composite scoped FKs or equivalent enforced invariants. Use server-generated timestamps on authoritative rows.

| Table | Core columns and constraints |
|---|---|
| campuses | id, name, timezone, active |
| accounts | id, campus_id, login, password_hash, role STUDENT/GATEKEEPER/ADMIN, status, created_at; UNIQUE(campus_id,login) |
| students | id, campus_id, account_id UNIQUE, student_number, full_name, department, branch, academic_year, semester, status PENDING_VERIFICATION/ACTIVE/SUSPENDED; UNIQUE(campus_id,student_number) |
| rfid_cards | id, campus_id, student_id, uid_digest, status ACTIVE/REVOKED, linked_by, linked_at, revoked_at optional, digest_key_version; unique active digest and active student via partial indexes |
| vehicles | id, campus_id, owner_student_id, plate_display, plate_normalized, type optional, status ACTIVE/INACTIVE, exit_locked boolean default false, lock_version bigint default 0, created_at; UNIQUE(campus_id,plate_normalized) |
| vehicle_shares | id, campus_id, vehicle_id, recipient_student_id, grantor_student_id, starts_at, ends_at optional, revoked_at optional, updated_at; UNIQUE(vehicle_id,recipient_student_id); ends_at > starts_at when set |
| gates | id, campus_id, name, active |
| devices | id, campus_id, gate_id, device_identifier, type ANDROID/READER, status ACTIVE/REVOKED, enrolled_at |
| gate_assignments | account_id, gate_id, active; composite PK |
| visits | id, campus_id, vehicle_id, entry_student_id, entry_gate_id, entry_event_id UNIQUE, entered_at, state OPEN/CLOSED, exit_student_id optional, exit_gate_id optional, exit_event_id optional UNIQUE, exited_at optional; partial UNIQUE(vehicle_id) WHERE state='OPEN'; CHECK closed fields all present and exit >= entry |
| gate_events | id, campus_id, event_key, actor_account_id, gate_id, device_id, card_id optional, vehicle_id optional, visit_id optional, type ENTRY/EXIT, source ONLINE/OFFLINE, client_time, received_at, outcome, reason_code, request_hash; UNIQUE(campus_id,event_key) |
| offline_events | id, campus_id, event_key UNIQUE within campus, gate_id, device_id, actor_id, card_id optional, vehicle_id, direction, occurred_at, cache_revision, cache_generated_at, local_outcome, reconciliation_status PENDING/ACCEPTED/CONFLICT/REJECTED, reason, received_at, approval_id optional |
| exception_approvals | id, campus_id, action_id UNIQUE within campus, gate_id, vehicle_id, student_id, visit_id, device_id, approved_by, decision, reason, checked_lock_version, issued_at, expires_at, consumed_at optional; binds one exact exit |
| audit_log | id, campus_id, actor_account_id optional, action, entity_type, entity_id optional, request_id, safe_metadata JSONB, occurred_at; append-only for application role |
| refresh_sessions | id, account_id, token_digest, expires_at, revoked_at optional, device_id optional |
## Indexes
- students(campus_id,student_number); vehicles(campus_id,owner_student_id), unique plate.
- visits(campus_id,entered_at DESC), visits(vehicle_id,entered_at DESC), partial open index.
- vehicle_shares(recipient_student_id,starts_at,ends_at); gate_events(gate_id,received_at DESC).
- offline_events(reconciliation_status,received_at); audit_log(campus_id,occurred_at DESC).
- Keep FK indexes for deletion/update checks; query plan review against synthetic pilot scale.
## Data rules
UID canonicalization: exact reader UID bytes and length (not an integer; preserve leading zero bytes). Backend computes keyed HMAC with a secret; do not retain plaintext UID. For offline lookup use a scoped keyed digest delivered/derived under approved secure provisioning; never distribute the server master HMAC key. Reader and phone handle raw UID only transiently. Rotate keys with explicit migration/relink plan.
Gate event idempotency: same event key + same authenticated scope and same request hash returns original outcome. Different payload => conflict. Event/audit/visit committed together; denied events recorded with safe metadata. Rollback on DB failure.
Retention and archival are college decisions; maintain referential integrity, avoid cascade-deleting audit, restrict exports. Use synthetic seed data.
## Migration order
001 campus/accounts/students; 002 gates/devices/assignments; 003 cards/vehicles/shares; 004 gate events/visits (add cyclic FK after both); 005 offline approvals/events; 006 audit/refresh sessions; 007 indexes and constraints. Test clean install and upgrade/rollback on staging backup. Do not run destructive down migrations against production.
