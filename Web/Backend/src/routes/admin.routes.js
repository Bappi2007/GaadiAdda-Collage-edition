import express from "express";
import { getPool } from "../config/db.js";
import { env } from "../config/env.js";
import { requireAuth, requireRole } from "../middleware/auth.js";
import { writeAudit } from "../utils/audit.js";
import { hashPassword } from "../utils/crypto.js";
import { AppError, asyncHandler, sendData } from "../utils/errors.js";
import { isUuid, isValidNonEmptyString, parseLimit } from "../utils/normalize.js";
import { getCampusSyncPolicy } from "../utils/syncPolicy.js";
import { syncHub } from "../ws/syncHub.js";

const router = express.Router();

router.use(requireAuth, requireRole("ADMIN"));

router.get(
  "/students",
  asyncHandler(async (req, res) => {
    const limit = parseLimit(req.query.limit, 50);
    const pool = getPool();
    const result = await pool.query(
      `SELECT s.id, s.student_number, s.mobile_number, s.full_name, s.department, s.branch,
              s.academic_year, s.semester, s.status, s.created_at,
              EXISTS (SELECT 1 FROM rfid_cards c WHERE c.student_id = s.id AND c.status = 'ACTIVE') AS card_linked
       FROM students s
       WHERE s.campus_id = $1
       ORDER BY s.created_at DESC
       LIMIT $2`,
      [req.auth.campusId, limit]
    );
    return sendData(res, {
      items: result.rows.map((s) => ({
        id: s.id,
        studentNumber: s.student_number,
        mobileNumber: s.mobile_number ?? null,
        fullName: s.full_name,
        department: s.department,
        branch: s.branch,
        memberType: s.branch === "FACULTY" ? "FACULTY" : "STUDENT",
        academicYear: s.academic_year,
        semester: s.semester,
        status: s.status,
        cardLinked: s.card_linked,
        createdAt: s.created_at,
      })),
    });
  })
);

router.patch(
  "/students/:id/status",
  asyncHandler(async (req, res) => {
    const studentId = req.params.id;
    const { status, reason } = req.body ?? {};
    if (!isUuid(studentId) || !["ACTIVE", "SUSPENDED"].includes(status) || !isValidNonEmptyString(reason, 3, 300)) {
      throw new AppError(400, "VALIDATION_ERROR", "Valid student id, status, and reason are required.");
    }
    const pool = getPool();
    const client = await pool.connect();
    try {
      await client.query("BEGIN");
      const upd = await client.query(
        `UPDATE students SET status = $1, updated_at = now()
         WHERE id = $2 AND campus_id = $3
         RETURNING id, account_id, status`,
        [status, studentId, req.auth.campusId]
      );
      if (upd.rowCount === 0) throw new AppError(404, "NOT_FOUND", "Student not found.");
      await client.query(
        "UPDATE accounts SET status = $1, updated_at = now() WHERE id = $2",
        [status, upd.rows[0].account_id]
      );
      await writeAudit(client, {
        campusId: req.auth.campusId,
        actorAccountId: req.auth.accountId,
        action: `ADMIN_STUDENT_${status}`,
        entityType: "student",
        entityId: studentId,
        requestId: req.requestId,
        safeMetadata: { reason: reason.trim() },
      });
      await client.query("COMMIT");
      return sendData(res, { id: studentId, status });
    } catch (err) {
      await client.query("ROLLBACK").catch(() => {});
      throw err;
    } finally {
      client.release();
    }
  })
);

router.post(
  "/cards/:id/revoke",
  asyncHandler(async (req, res) => {
    const cardId = req.params.id;
    const { reason } = req.body ?? {};
    if (!isUuid(cardId) || !isValidNonEmptyString(reason, 3, 300)) {
      throw new AppError(400, "VALIDATION_ERROR", "Valid card id and reason are required.");
    }
    const pool = getPool();
    const client = await pool.connect();
    try {
      await client.query("BEGIN");
      const upd = await client.query(
        `UPDATE rfid_cards
         SET status = 'REVOKED', revoked_at = COALESCE(revoked_at, now())
         WHERE id = $1 AND campus_id = $2
         RETURNING id, student_id, revoked_at`,
        [cardId, req.auth.campusId]
      );
      if (upd.rowCount === 0) throw new AppError(404, "NOT_FOUND", "Card not found.");
      await writeAudit(client, {
        campusId: req.auth.campusId,
        actorAccountId: req.auth.accountId,
        action: "ADMIN_CARD_REVOKED",
        entityType: "rfid_card",
        entityId: cardId,
        requestId: req.requestId,
        safeMetadata: { studentId: upd.rows[0].student_id, reason: reason.trim() },
      });
      await client.query("COMMIT");
      syncHub.notifyCampus(req.auth.campusId, "CARD_REVOKED");
      return sendData(res, { id: cardId, status: "REVOKED", revokedAt: upd.rows[0].revoked_at });
    } catch (err) {
      await client.query("ROLLBACK").catch(() => {});
      throw err;
    } finally {
      client.release();
    }
  })
);

router.get(
  "/vehicles",
  asyncHandler(async (req, res) => {
    const limit = parseLimit(req.query.limit, 50);
    const pool = getPool();
    const result = await pool.query(
      `SELECT v.id, v.plate_display, v.plate_normalized, v.type, v.status,
              v.exit_locked, v.lock_version, v.updated_at,
              s.student_number AS owner_student_number,
              s.full_name AS owner_full_name,
              EXISTS (SELECT 1 FROM visits vi WHERE vi.vehicle_id = v.id AND vi.state = 'OPEN') AS has_open_visit
       FROM vehicles v
       JOIN students s ON s.id = v.owner_student_id
       WHERE v.campus_id = $1
       ORDER BY v.updated_at DESC
       LIMIT $2`,
      [req.auth.campusId, limit]
    );
    return sendData(res, {
      items: result.rows.map((v) => ({
        id: v.id,
        plateDisplay: v.plate_display,
        plateNormalized: v.plate_normalized,
        type: v.type,
        status: v.status,
        exitLocked: v.exit_locked,
        lockVersion: Number(v.lock_version),
        ownerStudentNumber: v.owner_student_number,
        ownerFullName: v.owner_full_name,
        hasOpenVisit: v.has_open_visit,
        updatedAt: v.updated_at,
      })),
    });
  })
);

router.get(
  "/visits",
  asyncHandler(async (req, res) => {
    const limit = parseLimit(req.query.limit, 50);
    const state = req.query.state;
    const pool = getPool();
    const params = [req.auth.campusId, limit];
    let stateClause = "";
    if (state === "OPEN" || state === "CLOSED") {
      params.push(state);
      stateClause = "AND vi.state = $3";
    }
    const result = await pool.query(
      `SELECT vi.id, vi.state, vi.entered_at, vi.exited_at,
              ve.plate_display,
              es.student_number AS entry_student_number,
              xs.student_number AS exit_student_number,
              eg.name AS entry_gate_name,
              xg.name AS exit_gate_name
       FROM visits vi
       JOIN vehicles ve ON ve.id = vi.vehicle_id
       JOIN students es ON es.id = vi.entry_student_id
       LEFT JOIN students xs ON xs.id = vi.exit_student_id
       JOIN gates eg ON eg.id = vi.entry_gate_id
       LEFT JOIN gates xg ON xg.id = vi.exit_gate_id
       WHERE vi.campus_id = $1 ${stateClause}
       ORDER BY vi.entered_at DESC
       LIMIT $2`,
      params
    );
    return sendData(res, {
      items: result.rows.map((r) => ({
        id: r.id,
        state: r.state,
        plateDisplay: r.plate_display,
        entryStudentNumber: r.entry_student_number,
        exitStudentNumber: r.exit_student_number,
        entryGateName: r.entry_gate_name,
        exitGateName: r.exit_gate_name,
        enteredAt: r.entered_at,
        exitedAt: r.exited_at,
      })),
    });
  })
);

// Full-detail entry/exit log (includes both AUTHORIZED and DENIED attempts; never exposes raw UIDs).
router.get(
  "/gate-events",
  asyncHandler(async (req, res) => {
    const limit = parseLimit(req.query.limit, 100);
    const { direction, outcome, gateId } = req.query;
    const pool = getPool();
    const params = [req.auth.campusId, limit];
    const clauses = ["ge.campus_id = $1"];

    if (direction === "ENTRY" || direction === "EXIT") {
      params.push(direction);
      clauses.push(`ge.type = $${params.length}`);
    }
    if (["AUTHORIZED", "DENIED", "PROVISIONAL_ENTRY", "MANUAL_EXCEPTION"].includes(outcome)) {
      params.push(outcome);
      clauses.push(`ge.outcome = $${params.length}`);
    }
    if (typeof gateId === "string" && isUuid(gateId)) {
      params.push(gateId);
      clauses.push(`ge.gate_id = $${params.length}`);
    }

    const result = await pool.query(
      `SELECT ge.id, ge.event_key, ge.type AS direction, ge.source,
              ge.client_time, ge.received_at, ge.outcome, ge.reason_code,
              g.id AS gate_id, g.name AS gate_name,
              act.login AS operator_login,
              ve.id AS vehicle_id, ve.plate_display, ve.type AS vehicle_type,
              ve.exit_locked, ve.lock_version,
              own.student_number AS owner_student_number,
              own.full_name AS owner_full_name,
              drv.student_number AS driver_student_number,
              drv.full_name AS driver_full_name,
              drv.department AS driver_department,
              drv.branch AS driver_branch,
              vi.id AS visit_id, vi.state AS visit_state,
              vi.entered_at AS visit_entered_at, vi.exited_at AS visit_exited_at
       FROM gate_events ge
       JOIN gates g ON g.id = ge.gate_id
       JOIN accounts act ON act.id = ge.actor_account_id
       LEFT JOIN vehicles ve ON ve.id = ge.vehicle_id
       LEFT JOIN students own ON own.id = ve.owner_student_id
       LEFT JOIN rfid_cards rc ON rc.id = ge.card_id
       LEFT JOIN students drv ON drv.id = rc.student_id
       LEFT JOIN visits vi ON vi.id = ge.visit_id
       WHERE ${clauses.join(" AND ")}
       ORDER BY ge.received_at DESC
       LIMIT $2`,
      params
    );

    return sendData(res, {
      items: result.rows.map((r) => ({
        id: r.id,
        eventKey: r.event_key,
        direction: r.direction,
        source: r.source,
        clientTime: r.client_time,
        receivedAt: r.received_at,
        outcome: r.outcome,
        reasonCode: r.reason_code,
        gateId: r.gate_id,
        gateName: r.gate_name,
        operatorLogin: r.operator_login,
        vehicleId: r.vehicle_id,
        plateDisplay: r.plate_display,
        vehicleType: r.vehicle_type,
        exitLocked: r.exit_locked,
        lockVersion: r.lock_version !== null ? Number(r.lock_version) : null,
        ownerStudentNumber: r.owner_student_number,
        ownerFullName: r.owner_full_name,
        driverStudentNumber: r.driver_student_number,
        driverFullName: r.driver_full_name,
        driverDepartment: r.driver_department,
        driverBranch: r.driver_branch,
        visitId: r.visit_id,
        visitState: r.visit_state,
        visitEnteredAt: r.visit_entered_at,
        visitExitedAt: r.visit_exited_at,
      })),
    });
  })
);

router.get(
  "/gates",
  asyncHandler(async (req, res) => {
    const pool = getPool();
    const result = await pool.query(
      `SELECT id, name, active, created_at FROM gates WHERE campus_id = $1 ORDER BY name ASC`,
      [req.auth.campusId]
    );
    return sendData(res, { items: result.rows });
  })
);

router.post(
  "/gates",
  asyncHandler(async (req, res) => {
    const { name } = req.body ?? {};
    if (!isValidNonEmptyString(name, 2, 100)) {
      throw new AppError(400, "VALIDATION_ERROR", "Gate name is required.");
    }
    const pool = getPool();
    const gRes = await pool.query(
      `INSERT INTO gates (campus_id, name, active) VALUES ($1, $2, true)
       RETURNING id, name, active, created_at`,
      [req.auth.campusId, name.trim()]
    );
    await writeAudit(pool, {
      campusId: req.auth.campusId,
      actorAccountId: req.auth.accountId,
      action: "ADMIN_GATE_CREATED",
      entityType: "gate",
      entityId: gRes.rows[0].id,
      requestId: req.requestId,
      safeMetadata: { name: name.trim() },
    });
    return sendData(res, gRes.rows[0], 201);
  })
);

router.patch(
  "/gates/:id",
  asyncHandler(async (req, res) => {
    const gateId = req.params.id;
    if (!isUuid(gateId)) throw new AppError(400, "VALIDATION_ERROR", "Invalid gate id.");
    const pool = getPool();
    const cur = await pool.query(
      "SELECT id, name, active FROM gates WHERE id = $1 AND campus_id = $2",
      [gateId, req.auth.campusId]
    );
    if (cur.rowCount === 0) throw new AppError(404, "NOT_FOUND", "Gate not found.");
    const name = typeof req.body?.name === "string" ? req.body.name.trim() : cur.rows[0].name;
    const active = typeof req.body?.active === "boolean" ? req.body.active : cur.rows[0].active;
    const upd = await pool.query(
      "UPDATE gates SET name = $1, active = $2 WHERE id = $3 RETURNING id, name, active",
      [name, active, gateId]
    );
    return sendData(res, upd.rows[0]);
  })
);

router.get(
  "/devices",
  asyncHandler(async (req, res) => {
    const pool = getPool();
    const result = await pool.query(
      `SELECT d.id, d.gate_id, g.name AS gate_name, d.device_identifier, d.type, d.status, d.enrolled_at, d.revoked_at
       FROM devices d
       JOIN gates g ON g.id = d.gate_id
       WHERE d.campus_id = $1
       ORDER BY d.enrolled_at DESC`,
      [req.auth.campusId]
    );
    return sendData(res, { items: result.rows });
  })
);

router.post(
  "/devices",
  asyncHandler(async (req, res) => {
    const { type, identifier, gateId } = req.body ?? {};
    if (!["ANDROID", "READER"].includes(type) || !isValidNonEmptyString(identifier, 2, 100) || !isUuid(gateId)) {
      throw new AppError(400, "VALIDATION_ERROR", "Valid type, identifier, and gateId are required.");
    }
    const pool = getPool();
    const dRes = await pool.query(
      `INSERT INTO devices (campus_id, gate_id, device_identifier, type, status)
       VALUES ($1, $2, $3, $4, 'ACTIVE')
       RETURNING id, gate_id, device_identifier, type, status, enrolled_at`,
      [req.auth.campusId, gateId, identifier.trim(), type]
    );
    await writeAudit(pool, {
      campusId: req.auth.campusId,
      actorAccountId: req.auth.accountId,
      action: "ADMIN_DEVICE_CREATED",
      entityType: "device",
      entityId: dRes.rows[0].id,
      requestId: req.requestId,
      safeMetadata: { type, gateId },
    });
    return sendData(res, dRes.rows[0], 201);
  })
);

router.patch(
  "/devices/:id/status",
  asyncHandler(async (req, res) => {
    const deviceId = req.params.id;
    const { status, reason } = req.body ?? {};
    if (!isUuid(deviceId) || !["ACTIVE", "REVOKED"].includes(status) || !isValidNonEmptyString(reason, 3, 300)) {
      throw new AppError(400, "VALIDATION_ERROR", "Valid device id, status, and reason are required.");
    }
    const pool = getPool();
    const upd = await pool.query(
      `UPDATE devices
       SET status = $1, revoked_at = CASE WHEN $1 = 'REVOKED' THEN now() ELSE NULL END
       WHERE id = $2 AND campus_id = $3
       RETURNING id, status, revoked_at`,
      [status, deviceId, req.auth.campusId]
    );
    if (upd.rowCount === 0) throw new AppError(404, "NOT_FOUND", "Device not found.");
    await writeAudit(pool, {
      campusId: req.auth.campusId,
      actorAccountId: req.auth.accountId,
      action: `ADMIN_DEVICE_${status}`,
      entityType: "device",
      entityId: deviceId,
      requestId: req.requestId,
      safeMetadata: { reason: reason.trim() },
    });
    return sendData(res, upd.rows[0]);
  })
);

router.get(
  "/staff",
  asyncHandler(async (req, res) => {
    const pool = getPool();
    const result = await pool.query(
      `SELECT id, login, role, status, created_at
       FROM accounts
       WHERE campus_id = $1 AND role IN ('GATEKEEPER', 'ADMIN')
       ORDER BY created_at DESC`,
      [req.auth.campusId]
    );
    return sendData(res, { items: result.rows });
  })
);

router.post(
  "/staff",
  asyncHandler(async (req, res) => {
    const { login, password, role } = req.body ?? {};
    if (!["GATEKEEPER", "ADMIN"].includes(role) || !isValidNonEmptyString(login, 3, 80) || !isValidNonEmptyString(password, 8, 128)) {
      throw new AppError(400, "VALIDATION_ERROR", "Valid login, password (min 8), and role are required.");
    }
    const pool = getPool();
    const accRes = await pool.query(
      `INSERT INTO accounts (campus_id, login, password_hash, role, status)
       VALUES ($1, $2, $3, $4, 'ACTIVE')
       RETURNING id, login, role, status, created_at`,
      [req.auth.campusId, login.trim().toLowerCase(), hashPassword(password), role]
    );
    await writeAudit(pool, {
      campusId: req.auth.campusId,
      actorAccountId: req.auth.accountId,
      action: "ADMIN_STAFF_CREATED",
      entityType: "account",
      entityId: accRes.rows[0].id,
      requestId: req.requestId,
      safeMetadata: { role },
    });
    return sendData(res, accRes.rows[0], 201);
  })
);

router.patch(
  "/staff/:id/status",
  asyncHandler(async (req, res) => {
    const accountId = req.params.id;
    const { status, reason } = req.body ?? {};
    if (!isUuid(accountId) || !["ACTIVE", "SUSPENDED"].includes(status) || !isValidNonEmptyString(reason, 3, 300)) {
      throw new AppError(400, "VALIDATION_ERROR", "Valid account id, status, and reason are required.");
    }
    const pool = getPool();
    const upd = await pool.query(
      `UPDATE accounts SET status = $1, updated_at = now()
       WHERE id = $2 AND campus_id = $3 AND role IN ('GATEKEEPER', 'ADMIN')
       RETURNING id, role, status`,
      [status, accountId, req.auth.campusId]
    );
    if (upd.rowCount === 0) throw new AppError(404, "NOT_FOUND", "Staff account not found.");
    await writeAudit(pool, {
      campusId: req.auth.campusId,
      actorAccountId: req.auth.accountId,
      action: `ADMIN_STAFF_${status}`,
      entityType: "account",
      entityId: accountId,
      requestId: req.requestId,
      safeMetadata: { reason: reason.trim() },
    });
    return sendData(res, upd.rows[0]);
  })
);

router.put(
  "/gates/:id/assignments/:accountId",
  asyncHandler(async (req, res) => {
    const { id: gateId, accountId } = req.params;
    const { active } = req.body ?? {};
    if (!isUuid(gateId) || !isUuid(accountId) || typeof active !== "boolean") {
      throw new AppError(400, "VALIDATION_ERROR", "Valid gateId, accountId, and boolean active required.");
    }
    const pool = getPool();
    await pool.query(
      `INSERT INTO gate_assignments (account_id, gate_id, active, updated_at)
       VALUES ($1, $2, $3, now())
       ON CONFLICT (account_id, gate_id)
       DO UPDATE SET active = EXCLUDED.active, updated_at = now()`,
      [accountId, gateId, active]
    );
    await writeAudit(pool, {
      campusId: req.auth.campusId,
      actorAccountId: req.auth.accountId,
      action: "ADMIN_GATE_ASSIGNMENT_UPDATED",
      entityType: "gate_assignment",
      entityId: gateId,
      requestId: req.requestId,
      safeMetadata: { accountId, active },
    });
    return sendData(res, { gateId, accountId, active });
  })
);

router.get(
  "/audit",
  asyncHandler(async (req, res) => {
    const limit = parseLimit(req.query.limit, 50);
    const pool = getPool();
    const result = await pool.query(
      `SELECT id, actor_account_id, action, entity_type, entity_id, request_id, safe_metadata, occurred_at
       FROM audit_log
       WHERE campus_id = $1
       ORDER BY occurred_at DESC
       LIMIT $2`,
      [req.auth.campusId, limit]
    );
    return sendData(res, { items: result.rows });
  })
);

router.get(
  "/offline-events",
  asyncHandler(async (req, res) => {
    const limit = parseLimit(req.query.limit, 50);
    const pool = getPool();
    const result = await pool.query(
      `SELECT id, event_key, gate_id, device_id, actor_id, vehicle_id, direction,
              occurred_at, cache_revision, local_outcome, reconciliation_status, reason, received_at
       FROM offline_events
       WHERE campus_id = $1
       ORDER BY received_at DESC
       LIMIT $2`,
      [req.auth.campusId, limit]
    );
    return sendData(res, { items: result.rows });
  })
);

router.post(
  "/offline-events/:id/reconcile",
  asyncHandler(async (req, res) => {
    const eventId = req.params.id;
    const { resolution, reason } = req.body ?? {};
    if (
      !isUuid(eventId) ||
      !["ACCEPTED", "REJECTED", "CONFLICT"].includes(resolution) ||
      !isValidNonEmptyString(reason, 3, 300)
    ) {
      throw new AppError(400, "VALIDATION_ERROR", "Valid id, resolution, and reason are required.");
    }
    const pool = getPool();
    const upd = await pool.query(
      `UPDATE offline_events
       SET reconciliation_status = $1, reason = $2, reconciled_by = $3, reconciled_at = now()
       WHERE id = $4 AND campus_id = $5
       RETURNING id, reconciliation_status, reason, reconciled_at`,
      [resolution, reason.trim(), req.auth.accountId, eventId, req.auth.campusId]
    );
    if (upd.rowCount === 0) throw new AppError(404, "NOT_FOUND", "Offline event not found.");
    await writeAudit(pool, {
      campusId: req.auth.campusId,
      actorAccountId: req.auth.accountId,
      action: "ADMIN_OFFLINE_EVENT_RECONCILED",
      entityType: "offline_event",
      entityId: eventId,
      requestId: req.requestId,
      safeMetadata: { resolution, reason: reason.trim() },
    });
    return sendData(res, upd.rows[0]);
  })
);

router.get(
  "/exceptions",
  asyncHandler(async (req, res) => {
    const pool = getPool();
    const result = await pool.query(
      `SELECT id, action_id, gate_id, vehicle_id, student_id, visit_id, device_id,
              approved_by, decision, reason, checked_lock_version, issued_at, expires_at, consumed_at
       FROM exception_approvals
       WHERE campus_id = $1
       ORDER BY issued_at DESC
       LIMIT 50`,
      [req.auth.campusId]
    );
    return sendData(res, {
      offlineExceptionsEnabled: env.offlineExceptionsEnabled,
      items: result.rows,
    });
  })
);

router.post(
  "/exceptions/:actionId/decision",
  asyncHandler(async (_req, _res) => {
    if (!env.offlineExceptionsEnabled) {
      throw new AppError(
        403,
        "OFFLINE_APPROVAL_REQUIRED",
        "Manual offline exit exceptions are disabled until college approval."
      );
    }
    throw new AppError(503, "SERVICE_UNAVAILABLE", "Exception workflow awaiting pilot procedure.");
  })
);

router.get(
  "/visitors",
  asyncHandler(async (req, res) => {
    const limit = parseLimit(req.query.limit, 100);
    const state = req.query.state === "OPEN" || req.query.state === "CLOSED" ? req.query.state : null;
    const pool = getPool();
    const params = [req.auth.campusId, limit];
    let stateClause = "";
    if (state) {
      params.push(state);
      stateClause = `AND ve.state = $3`;
    }
    const result = await pool.query(
      `SELECT ve.id, ve.plate_display, ve.plate_normalized, ve.visitor_name, ve.state,
              ve.entered_at, ve.exited_at, ve.source,
              eg.name AS entry_gate_name, xg.name AS exit_gate_name
       FROM visitor_entries ve
       JOIN gates eg ON eg.id = ve.entry_gate_id
       LEFT JOIN gates xg ON xg.id = ve.exit_gate_id
       WHERE ve.campus_id = $1 ${stateClause}
       ORDER BY ve.entered_at DESC
       LIMIT $2`,
      params
    );
    return sendData(res, {
      items: result.rows.map((r) => ({
        id: r.id,
        plateDisplay: r.plate_display,
        plateNormalized: r.plate_normalized,
        visitorName: r.visitor_name,
        state: r.state,
        enteredAt: r.entered_at,
        exitedAt: r.exited_at,
        entryGateName: r.entry_gate_name,
        exitGateName: r.exit_gate_name,
        source: r.source,
      })),
    });
  })
);

router.get(
  "/sync-policy",
  asyncHandler(async (req, res) => {
    const policy = await getCampusSyncPolicy(getPool(), req.auth.campusId);
    return sendData(res, policy);
  })
);

router.patch(
  "/sync-policy",
  asyncHandler(async (req, res) => {
    const {
      syncIntervalSeconds,
      offlineEntryEnabled,
      offlineEntryMaxAgeSeconds,
      offlineExitEnabled,
      offlineExitMaxAgeSeconds,
    } = req.body ?? {};

    const pool = getPool();
    const current = await getCampusSyncPolicy(pool, req.auth.campusId);

    const nextInterval = syncIntervalSeconds ?? current.syncIntervalSeconds;
    const nextEntryEnabled = offlineEntryEnabled ?? current.offlineEntryEnabled;
    const nextEntryMaxAge = offlineEntryMaxAgeSeconds ?? current.offlineEntryMaxAgeSeconds;
    const nextExitEnabled = offlineExitEnabled ?? current.offlineExitEnabled;
    const nextExitMaxAge = offlineExitMaxAgeSeconds ?? current.offlineExitMaxAgeSeconds;

    if (
      !Number.isInteger(nextInterval) || nextInterval < 5 || nextInterval > 300 ||
      typeof nextEntryEnabled !== "boolean" ||
      !Number.isInteger(nextEntryMaxAge) || nextEntryMaxAge < 60 || nextEntryMaxAge > 86400 ||
      typeof nextExitEnabled !== "boolean" ||
      !Number.isInteger(nextExitMaxAge) || nextExitMaxAge < 30 || nextExitMaxAge > 1800
    ) {
      throw new AppError(400, "VALIDATION_ERROR", "Invalid sync policy parameters.");
    }

    const client = await pool.connect();
    try {
      await client.query("BEGIN");
      await client.query(
        `INSERT INTO campus_sync_policy
           (campus_id, sync_interval_seconds, offline_entry_enabled, offline_entry_max_age_seconds,
            offline_exit_enabled, offline_exit_max_age_seconds, updated_at, updated_by)
         VALUES ($1, $2, $3, $4, $5, $6, now(), $7)
         ON CONFLICT (campus_id) DO UPDATE SET
           sync_interval_seconds = EXCLUDED.sync_interval_seconds,
           offline_entry_enabled = EXCLUDED.offline_entry_enabled,
           offline_entry_max_age_seconds = EXCLUDED.offline_entry_max_age_seconds,
           offline_exit_enabled = EXCLUDED.offline_exit_enabled,
           offline_exit_max_age_seconds = EXCLUDED.offline_exit_max_age_seconds,
           updated_at = now(),
           updated_by = EXCLUDED.updated_by`,
        [
          req.auth.campusId,
          nextInterval,
          nextEntryEnabled,
          nextEntryMaxAge,
          nextExitEnabled,
          nextExitMaxAge,
          req.auth.accountId,
        ]
      );
      await writeAudit(client, {
        campusId: req.auth.campusId,
        actorAccountId: req.auth.accountId,
        action: "ADMIN_SYNC_POLICY_UPDATED",
        entityType: "campus_sync_policy",
        entityId: req.auth.campusId,
        requestId: req.requestId,
        safeMetadata: {
          syncIntervalSeconds: nextInterval,
          offlineEntryEnabled: nextEntryEnabled,
          offlineEntryMaxAgeSeconds: nextEntryMaxAge,
          offlineExitEnabled: nextExitEnabled,
          offlineExitMaxAgeSeconds: nextExitMaxAge,
        },
      });
      await client.query("COMMIT");
      syncHub.notifyCampus(req.auth.campusId, "POLICY_CHANGED");
      return sendData(res, await getCampusSyncPolicy(pool, req.auth.campusId));
    } catch (err) {
      await client.query("ROLLBACK").catch(() => {});
      throw err;
    } finally {
      client.release();
    }
  })
);

export { router as adminRouter };
