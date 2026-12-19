# REST API contract — v1
Base /api/v1; JSON UTF-8; HTTPS outside local dev. Bearer access token for Android; web may use secure HttpOnly same-site cookie plus CSRF protection for state-changing requests (choose and document one web session pattern). No token in URL. Dates ISO-8601 UTC; UUID identifiers. Success: {"data": ...}; failure: {"error":{"code":"CODE","message":"Safe description","requestId":"uuid"}}. Lists support cursor, limit (max 100); return data items and nextCursor. Do not return credentials or UID digests except explicitly scoped offline cache material.

## Endpoints
| Method/path | Role | Input → output |
|---|---|---|
| GET /health (outside base) | public | minimal status, no internals |
| POST /auth/register | public | name, studentNumber, department, branch, academicYear, semester, login, password, vehicles[] plates → pending account |
| POST /auth/login | public | login,password → scoped session |
| POST /auth/refresh | session | rotate refresh credential |
| POST /auth/logout | session | revoke refresh session |
| GET /me | authenticated | profile, role, status |
| GET /students/me | student | own profile/verification |
| PATCH /students/me | student | allowed profile fields only; IDs/academic claims require verified update workflow |
| GET /vehicles | student | own and shared plates, access type, lock state/version |
| POST /vehicles | active student | plate,type → own vehicle |
| PATCH /vehicles/:id | owner | allowed metadata/status, reject disable if open visit |
| PUT /vehicles/:id/lock | owner | locked:boolean, expectedVersion → lockVersion, locked, updatedAt |
| GET /vehicles/:id/shares | owner | effective/expired/revoked grants |
| POST /vehicles/:id/shares | owner | recipientStudentNumber, startsAt, endsAt:null or timestamp → grant |
| DELETE /vehicles/:id/shares/:shareId | owner | revoke, not hard delete |
| GET /students/me/visits | student | visits involving own vehicles or own participation, minimal actor data |
| GET /gate/students?studentNumber=... | gatekeeper | exact lookup, limited identity for link |
| POST /gate/cards/link | gatekeeper | studentId, uidHex, gateId, deviceId, verificationConfirmed:true, eventId → active card ref |
| POST /gate/cards/resolve | gatekeeper | uidHex, gateId, deviceId → opaque cardRef, student minimal info, eligible vehicles, open-visit hints |
| POST /gate/decisions | gatekeeper | gate decision payload below → decision |
| GET /gate/cache | gatekeeper | assigned scope, cursor/revision → signed/validated cache snapshot, freshness |
| POST /gate/sync | gatekeeper | batch offline events → per-event result; max batch 50 proposed |
| POST /gate/exceptions/request | gatekeeper | actionId, studentId, vehicleId, visitId, gateId, deviceId, reason → pending (online or approved separate channel) |
| POST /admin/exceptions/:actionId/decision | admin | approve/deny, reason → action-bound short-lived approval if eligible |
| GET /admin/{students,vehicles,visits,gates,devices,staff,audit,offline-events,exceptions} | admin | scoped search/filter/cursor |
| PATCH /admin/students/:id/status | admin | status, reason |
| POST /admin/cards/:id/revoke | admin | reason |
| POST /admin/staff | admin | role gatekeeper/admin per restricted provisioning policy |
| PATCH /admin/staff/:id/status | admin | status, reason |
| POST /admin/gates | admin | name |
| PATCH /admin/gates/:id | admin | name/active |
| POST /admin/devices | admin | type, identifier, gateId |
| PATCH /admin/devices/:id/status | admin | status, reason |
| PUT /admin/gates/:id/assignments/:accountId | admin | active |
| POST /admin/offline-events/:id/reconcile | admin | resolution + reason; audited correction, never lock bypass |

## Gate decision example
Request POST /gate/decisions, Idempotency-Key matching eventId:
```json
{"eventId":"9d2d4df8-7e20-4f64-b509-9cb114ae1f36","direction":"EXIT","cardRef":"<opaque-server-reference>","vehicleId":"<uuid>","gateId":"<uuid>","deviceId":"<uuid>","physicalPlateConfirmed":true,"clientTime":"2026-12-19T07:00:00Z"}
```
Response on evaluated eligible action: HTTP 200 {"data":{"eventId":"...","decision":"AUTHORIZED","reasonCode":"OK","visitId":"...","serverTime":"...","lockVersion":4}}.
Evaluated denial also HTTP 200 with decision DENIED + reasonCode; do not interpret HTTP success as access granted. Network failure is not a decision. Invalid/unauthenticated request returns error envelope. cardRef must be scoped to authenticated staff/device and short-lived; repeat RFID resolution if expired. Backend rechecks state rather than trusting hints. Echo eventId and avoid unnecessary PII.

## Sync payload
Each item: eventId, type ENTRY/EXIT, deviceId, gateId, scopedCardRef (or cache card reference), vehicleId, occurredAt, cacheRevision, localOutcome PROVISIONAL_ENTRY/MANUAL_EXCEPTION/DENIED, approvalId optional, physicalPlateConfirmed. Server authenticates actor and validates original actor/device binding; no trust in client time. Return per-item eventId, status ACCEPTED/CONFLICT/REJECTED, reasonCode, visitId optional. Retain conflicts for review. Retries are idempotent.
## Reasons and HTTP
- 400 VALIDATION_ERROR; 401 AUTH_REQUIRED; 403 FORBIDDEN; 404 NOT_FOUND; 409 IDEMPOTENCY_CONFLICT, DUPLICATE_PLATE, CARD_ALREADY_LINKED, LOCK_VERSION_CONFLICT; 429 RATE_LIMITED; 503 SERVICE_UNAVAILABLE.
- Domain decisions: CARD_UNKNOWN, CARD_REVOKED, STUDENT_NOT_ACTIVE, VEHICLE_NOT_ACTIVE, NO_ACCESS, SHARE_EXPIRED, ALREADY_INSIDE, NO_ACTIVE_VISIT, VEHICLE_LOCKED, GATE_NOT_ASSIGNED, DEVICE_REVOKED, CACHE_STALE, OFFLINE_APPROVAL_REQUIRED, APPROVAL_INVALID, SYNC_CONFLICT. Keep precedence consistent with BUSINESS-LOGIC.
## Build contract tests
Validate input/output schemas, permissions, ownership, staff gate assignment, same-event retry, conflicting eventId, lock races and share expiry. Generate OpenAPI spec from implementation and validate it against contract before integrating clients. API paths here are specified, not yet implemented.
