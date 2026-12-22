import express from "express";
import { getPool } from "../config/db.js";
import { requireAuth, requireRole } from "../middleware/auth.js";
import { writeAudit } from "../utils/audit.js";
import { syncHub } from "../ws/syncHub.js";
import { AppError, asyncHandler, sendData } from "../utils/errors.js";
import {
  isUuid,
  isValidNonEmptyString,
  normalizePlate,
  normalizeStudentNumber,
  parseIsoDate,
  parseLimit,
} from "../utils/normalize.js";

const router = express.Router();

router.use(requireAuth);

async function getStudentForAccount(db, accountId, campusId) {
  const res = await db.query(
    `SELECT id, campus_id, account_id, student_number, mobile_number, full_name, department, branch,
            academic_year, semester, status
     FROM students
     WHERE account_id = $1 AND campus_id = $2`,
    [accountId, campusId]
  );
  if (!res.rows[0]) {
    throw new AppError(404, "NOT_FOUND", "Student profile not found.");
  }
  return res.rows[0];
}

router.get(
  "/students/me",
  requireRole("STUDENT"),
  asyncHandler(async (req, res) => {
    const pool = getPool();
    const s = await getStudentForAccount(pool, req.auth.accountId, req.auth.campusId);
    const cardRes = await pool.query(
      `SELECT id, status, linked_at FROM rfid_cards WHERE student_id = $1 AND status = 'ACTIVE'`,
      [s.id]
    );
    return sendData(res, {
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
      cardLinked: cardRes.rowCount > 0,
      activeCardLinkedAt: cardRes.rows[0]?.linked_at ?? null,
    });
  })
);

router.patch(
  "/students/me",
  requireRole("STUDENT"),
  asyncHandler(async (req, res) => {
    const { fullName } = req.body ?? {};
    if (!isValidNonEmptyString(fullName, 2, 120)) {
      throw new AppError(400, "VALIDATION_ERROR", "Only fullName can be updated directly.");
    }
    const pool = getPool();
    const s = await getStudentForAccount(pool, req.auth.accountId, req.auth.campusId);
    const updated = await pool.query(
      `UPDATE students SET full_name = $1, updated_at = now()
       WHERE id = $2
       RETURNING id, student_number, mobile_number, full_name, department, branch, academic_year, semester, status`,
      [fullName.trim(), s.id]
    );
    await writeAudit(pool, {
      campusId: req.auth.campusId,
      actorAccountId: req.auth.accountId,
      action: "STUDENT_PROFILE_UPDATED",
      entityType: "student",
      entityId: s.id,
      requestId: req.requestId,
      safeMetadata: { fields: ["fullName"] },
    });
    const row = updated.rows[0];
    return sendData(res, {
      id: row.id,
      studentNumber: row.student_number,
      mobileNumber: row.mobile_number ?? null,
      fullName: row.full_name,
      department: row.department,
      branch: row.branch,
      memberType: row.branch === "FACULTY" ? "FACULTY" : "STUDENT",
      academicYear: row.academic_year,
      semester: row.semester,
      status: row.status,
    });
  })
);

router.get(
  "/students/me/visits",
  requireRole("STUDENT"),
  asyncHandler(async (req, res) => {
    const pool = getPool();
    const s = await getStudentForAccount(pool, req.auth.accountId, req.auth.campusId);
    const limit = parseLimit(req.query.limit, 25);
    const cursor = typeof req.query.cursor === "string" ? parseIsoDate(req.query.cursor) : null;

    const params = [s.id, req.auth.campusId, limit + 1];
    let cursorClause = "";
    if (cursor) {
      params.push(cursor.toISOString());
      cursorClause = `AND vi.entered_at < $4`;
    }

    const result = await pool.query(
      `SELECT vi.id, vi.vehicle_id, ve.plate_display, vi.state,
              vi.entered_at, vi.exited_at,
              eg.name AS entry_gate_name, xg.name AS exit_gate_name,
              (vi.entry_student_id = $1) AS entered_by_me,
              (vi.exit_student_id = $1) AS exited_by_me
       FROM visits vi
       JOIN vehicles ve ON ve.id = vi.vehicle_id
       JOIN gates eg ON eg.id = vi.entry_gate_id
       LEFT JOIN gates xg ON xg.id = vi.exit_gate_id
       WHERE vi.campus_id = $2
         AND (ve.owner_student_id = $1 OR vi.entry_student_id = $1 OR vi.exit_student_id = $1)
         ${cursorClause}
       ORDER BY vi.entered_at DESC
       LIMIT $3`,
      params
    );

    const hasMore = result.rows.length > limit;
    const rows = hasMore ? result.rows.slice(0, limit) : result.rows;
    return sendData(res, {
      items: rows.map((r) => ({
        id: r.id,
        vehicleId: r.vehicle_id,
        plateDisplay: r.plate_display,
        state: r.state,
        enteredAt: r.entered_at,
        exitedAt: r.exited_at,
        entryGateName: r.entry_gate_name,
        exitGateName: r.exit_gate_name,
        enteredByMe: r.entered_by_me,
        exitedByMe: r.exited_by_me,
      })),
      nextCursor: hasMore ? rows[rows.length - 1].entered_at : null,
    });
  })
);

router.get(
  "/vehicles",
  requireRole("STUDENT"),
  asyncHandler(async (req, res) => {
    const pool = getPool();
    const s = await getStudentForAccount(pool, req.auth.accountId, req.auth.campusId);

    const ownedRes = await pool.query(
      `SELECT v.id, v.plate_display, v.plate_normalized, v.type, v.status,
              v.exit_locked, v.lock_version, v.updated_at,
              EXISTS (SELECT 1 FROM visits vi WHERE vi.vehicle_id = v.id AND vi.state = 'OPEN') AS has_open_visit
       FROM vehicles v
       WHERE v.campus_id = $1 AND v.owner_student_id = $2
       ORDER BY v.created_at DESC`,
      [req.auth.campusId, s.id]
    );

    const sharedRes = await pool.query(
      `SELECT v.id, v.plate_display, v.plate_normalized, v.type, v.status,
              v.exit_locked, v.lock_version, v.updated_at,
              sh.starts_at, sh.ends_at, sh.id AS share_id,
              EXISTS (SELECT 1 FROM visits vi WHERE vi.vehicle_id = v.id AND vi.state = 'OPEN') AS has_open_visit
       FROM vehicle_shares sh
       JOIN vehicles v ON v.id = sh.vehicle_id
       WHERE sh.campus_id = $1
         AND sh.recipient_student_id = $2
         AND sh.revoked_at IS NULL
         AND sh.starts_at <= now()
         AND (sh.ends_at IS NULL OR sh.ends_at > now())
       ORDER BY sh.updated_at DESC`,
      [req.auth.campusId, s.id]
    );

    const items = [
      ...ownedRes.rows.map((v) => ({
        id: v.id,
        plateDisplay: v.plate_display,
        plateNormalized: v.plate_normalized,
        type: v.type,
        status: v.status,
        accessType: "OWNER",
        exitLocked: v.exit_locked,
        lockVersion: Number(v.lock_version),
        hasOpenVisit: v.has_open_visit,
        updatedAt: v.updated_at,
      })),
      ...sharedRes.rows.map((v) => ({
        id: v.id,
        plateDisplay: v.plate_display,
        plateNormalized: v.plate_normalized,
        type: v.type,
        status: v.status,
        accessType: "SHARED",
        shareId: v.share_id,
        startsAt: v.starts_at,
        endsAt: v.ends_at,
        exitLocked: v.exit_locked,
        lockVersion: Number(v.lock_version),
        hasOpenVisit: v.has_open_visit,
        updatedAt: v.updated_at,
      })),
    ];

    return sendData(res, { items });
  })
);

router.post(
  "/vehicles",
  requireRole("STUDENT"),
  asyncHandler(async (req, res) => {
    const pool = getPool();
    const s = await getStudentForAccount(pool, req.auth.accountId, req.auth.campusId);
    if (s.status !== "ACTIVE") {
      throw new AppError(403, "STUDENT_NOT_ACTIVE", "Only active verified students can add vehicles.");
    }
    const norm = normalizePlate(req.body?.plate);
    if (!norm) {
      throw new AppError(400, "VALIDATION_ERROR", "Invalid vehicle plate format.");
    }
    const type = typeof req.body?.type === "string" ? req.body.type.trim().slice(0, 40) : null;

    const client = await pool.connect();
    try {
      await client.query("BEGIN");
      const vRes = await client.query(
        `INSERT INTO vehicles (campus_id, owner_student_id, plate_display, plate_normalized, type, status)
         VALUES ($1, $2, $3, $4, $5, 'ACTIVE')
         RETURNING id, plate_display, plate_normalized, type, status, exit_locked, lock_version, created_at`,
        [req.auth.campusId, s.id, norm.plateDisplay, norm.plateNormalized, type]
      );
      const v = vRes.rows[0];
      await writeAudit(client, {
        campusId: req.auth.campusId,
        actorAccountId: req.auth.accountId,
        action: "VEHICLE_CREATED",
        entityType: "vehicle",
        entityId: v.id,
        requestId: req.requestId,
        safeMetadata: { plateNormalized: v.plate_normalized },
      });
      await client.query("COMMIT");
      return sendData(
        res,
        {
          id: v.id,
          plateDisplay: v.plate_display,
          plateNormalized: v.plate_normalized,
          type: v.type,
          status: v.status,
          exitLocked: v.exit_locked,
          lockVersion: Number(v.lock_version),
        },
        201
      );
    } catch (err) {
      await client.query("ROLLBACK");
      if (err.code === "23505") {
        throw new AppError(409, "DUPLICATE_PLATE", "A vehicle with this plate already exists.");
      }
      throw err;
    } finally {
      client.release();
    }
  })
);

router.patch(
  "/vehicles/:id",
  requireRole("STUDENT"),
  asyncHandler(async (req, res) => {
    const vehicleId = req.params.id;
    if (!isUuid(vehicleId)) throw new AppError(400, "VALIDATION_ERROR", "Invalid vehicle id.");

    const pool = getPool();
    const s = await getStudentForAccount(pool, req.auth.accountId, req.auth.campusId);
    const client = await pool.connect();
    try {
      await client.query("BEGIN");
      const vRes = await client.query(
        `SELECT id, owner_student_id, type, status, plate_display, plate_normalized, exit_locked, lock_version
         FROM vehicles
         WHERE id = $1 AND campus_id = $2
         FOR UPDATE`,
        [vehicleId, req.auth.campusId]
      );
      const v = vRes.rows[0];
      if (!v) throw new AppError(404, "NOT_FOUND", "Vehicle not found.");
      if (v.owner_student_id !== s.id) {
        throw new AppError(403, "FORBIDDEN", "Only the vehicle owner may update this vehicle.");
      }

      const nextStatus = req.body?.status ?? v.status;
      if (nextStatus !== "ACTIVE" && nextStatus !== "INACTIVE") {
        throw new AppError(400, "VALIDATION_ERROR", "status must be ACTIVE or INACTIVE.");
      }
      if (nextStatus === "INACTIVE") {
        const openRes = await client.query(
          "SELECT 1 FROM visits WHERE vehicle_id = $1 AND state = 'OPEN'",
          [vehicleId]
        );
        if (openRes.rowCount > 0) {
          throw new AppError(409, "VALIDATION_ERROR", "Cannot deactivate a vehicle with an open visit.");
        }
      }
      const nextType =
        req.body?.type !== undefined
          ? (typeof req.body.type === "string" ? req.body.type.trim().slice(0, 40) : null)
          : v.type;

      const updated = await client.query(
        `UPDATE vehicles SET type = $1, status = $2, updated_at = now()
         WHERE id = $3
         RETURNING id, plate_display, plate_normalized, type, status, exit_locked, lock_version, updated_at`,
        [nextType, nextStatus, vehicleId]
      );

      await writeAudit(client, {
        campusId: req.auth.campusId,
        actorAccountId: req.auth.accountId,
        action: "VEHICLE_UPDATED",
        entityType: "vehicle",
        entityId: vehicleId,
        requestId: req.requestId,
        safeMetadata: { status: nextStatus },
      });

      await client.query("COMMIT");
      const row = updated.rows[0];
      return sendData(res, {
        id: row.id,
        plateDisplay: row.plate_display,
        plateNormalized: row.plate_normalized,
        type: row.type,
        status: row.status,
        exitLocked: row.exit_locked,
        lockVersion: Number(row.lock_version),
        updatedAt: row.updated_at,
      });
    } catch (err) {
      await client.query("ROLLBACK").catch(() => {});
      throw err;
    } finally {
      client.release();
    }
  })
);

router.put(
  "/vehicles/:id/lock",
  requireRole("STUDENT"),
  asyncHandler(async (req, res) => {
    const vehicleId = req.params.id;
    if (!isUuid(vehicleId)) throw new AppError(400, "VALIDATION_ERROR", "Invalid vehicle id.");

    const { locked, expectedVersion } = req.body ?? {};
    if (typeof locked !== "boolean") {
      throw new AppError(400, "VALIDATION_ERROR", "locked must be a boolean.");
    }
    const expVer =
      expectedVersion !== undefined ? Number.parseInt(String(expectedVersion), 10) : null;
    if (expectedVersion !== undefined && (Number.isNaN(expVer) || expVer < 0)) {
      throw new AppError(400, "VALIDATION_ERROR", "expectedVersion must be a non-negative integer.");
    }

    const pool = getPool();
    const s = await getStudentForAccount(pool, req.auth.accountId, req.auth.campusId);
    const client = await pool.connect();
    try {
      await client.query("BEGIN");
      const vRes = await client.query(
        `SELECT id, owner_student_id, exit_locked, lock_version
         FROM vehicles
         WHERE id = $1 AND campus_id = $2
         FOR UPDATE`,
        [vehicleId, req.auth.campusId]
      );
      const v = vRes.rows[0];
      if (!v) throw new AppError(404, "NOT_FOUND", "Vehicle not found.");
      if (v.owner_student_id !== s.id) {
        throw new AppError(403, "FORBIDDEN", "Only the vehicle owner can lock or unlock this vehicle.");
      }
      const currentVersion = Number(v.lock_version);
      if (expVer !== null && currentVersion !== expVer) {
        throw new AppError(409, "LOCK_VERSION_CONFLICT", "Vehicle lock state changed; refresh and retry.");
      }

      const updRes = await client.query(
        `UPDATE vehicles
         SET exit_locked = $1, lock_version = lock_version + 1, updated_at = now()
         WHERE id = $2
         RETURNING exit_locked, lock_version, updated_at`,
        [locked, vehicleId]
      );
      const row = updRes.rows[0];

      await writeAudit(client, {
        campusId: req.auth.campusId,
        actorAccountId: req.auth.accountId,
        action: locked ? "VEHICLE_LOCKED" : "VEHICLE_UNLOCKED",
        entityType: "vehicle",
        entityId: vehicleId,
        requestId: req.requestId,
        safeMetadata: { locked, lockVersion: Number(row.lock_version) },
      });

      await client.query("COMMIT");
      syncHub.notifyCampus(req.auth.campusId, locked ? "VEHICLE_LOCKED" : "VEHICLE_UNLOCKED");
      return sendData(res, {
        vehicleId,
        locked: row.exit_locked,
        lockVersion: Number(row.lock_version),
        updatedAt: row.updated_at,
      });
    } catch (err) {
      await client.query("ROLLBACK").catch(() => {});
      throw err;
    } finally {
      client.release();
    }
  })
);

router.get(
  "/vehicles/:id/shares",
  requireRole("STUDENT"),
  asyncHandler(async (req, res) => {
    const vehicleId = req.params.id;
    if (!isUuid(vehicleId)) throw new AppError(400, "VALIDATION_ERROR", "Invalid vehicle id.");

    const pool = getPool();
    const s = await getStudentForAccount(pool, req.auth.accountId, req.auth.campusId);
    const vRes = await pool.query(
      "SELECT id, owner_student_id FROM vehicles WHERE id = $1 AND campus_id = $2",
      [vehicleId, req.auth.campusId]
    );
    const v = vRes.rows[0];
    if (!v) throw new AppError(404, "NOT_FOUND", "Vehicle not found.");
    if (v.owner_student_id !== s.id) {
      throw new AppError(403, "FORBIDDEN", "Only the vehicle owner may view shares.");
    }

    const shRes = await pool.query(
      `SELECT sh.id, sh.starts_at, sh.ends_at, sh.revoked_at, sh.updated_at,
              rs.student_number AS recipient_student_number,
              rs.full_name AS recipient_full_name
       FROM vehicle_shares sh
       JOIN students rs ON rs.id = sh.recipient_student_id
       WHERE sh.vehicle_id = $1 AND sh.campus_id = $2
       ORDER BY sh.updated_at DESC`,
      [vehicleId, req.auth.campusId]
    );

    const now = Date.now();
    return sendData(res, {
      items: shRes.rows.map((r) => {
        const isRevoked = r.revoked_at !== null;
        const notStarted = new Date(r.starts_at).getTime() > now;
        const expired = r.ends_at !== null && new Date(r.ends_at).getTime() <= now;
        const effectiveStatus = isRevoked
          ? "REVOKED"
          : expired
            ? "EXPIRED"
            : notStarted
              ? "SCHEDULED"
              : "ACTIVE";
        return {
          id: r.id,
          recipientStudentNumber: r.recipient_student_number,
          recipientFullName: r.recipient_full_name,
          startsAt: r.starts_at,
          endsAt: r.ends_at,
          revokedAt: r.revoked_at,
          effectiveStatus,
          updatedAt: r.updated_at,
        };
      }),
    });
  })
);

router.post(
  "/vehicles/:id/shares",
  requireRole("STUDENT"),
  asyncHandler(async (req, res) => {
    const vehicleId = req.params.id;
    if (!isUuid(vehicleId)) throw new AppError(400, "VALIDATION_ERROR", "Invalid vehicle id.");

    const recipientNumber = normalizeStudentNumber(req.body?.recipientStudentNumber);
    if (!recipientNumber) {
      throw new AppError(400, "VALIDATION_ERROR", "Valid recipientStudentNumber is required.");
    }
    const startsAt = req.body?.startsAt ? parseIsoDate(req.body.startsAt) : new Date();
    if (!startsAt) throw new AppError(400, "VALIDATION_ERROR", "Invalid startsAt timestamp.");

    let endsAt = null;
    if (req.body?.endsAt !== null && req.body?.endsAt !== undefined) {
      endsAt = parseIsoDate(req.body.endsAt);
      if (!endsAt) throw new AppError(400, "VALIDATION_ERROR", "Invalid endsAt timestamp.");
      if (endsAt.getTime() <= startsAt.getTime()) {
        throw new AppError(400, "VALIDATION_ERROR", "endsAt must be after startsAt.");
      }
    }

    const pool = getPool();
    const s = await getStudentForAccount(pool, req.auth.accountId, req.auth.campusId);
    const client = await pool.connect();
    try {
      await client.query("BEGIN");
      const vRes = await client.query(
        `SELECT id, owner_student_id, status FROM vehicles
         WHERE id = $1 AND campus_id = $2 FOR UPDATE`,
        [vehicleId, req.auth.campusId]
      );
      const v = vRes.rows[0];
      if (!v) throw new AppError(404, "NOT_FOUND", "Vehicle not found.");
      if (v.owner_student_id !== s.id) {
        throw new AppError(403, "FORBIDDEN", "Only the vehicle owner may share this vehicle.");
      }
      if (v.status !== "ACTIVE") {
        throw new AppError(409, "VEHICLE_NOT_ACTIVE", "Cannot share an inactive vehicle.");
      }

      const recRes = await client.query(
        `SELECT id, student_number, full_name, status FROM students
         WHERE campus_id = $1 AND student_number = $2`,
        [req.auth.campusId, recipientNumber]
      );
      const recipient = recRes.rows[0];
      if (!recipient) {
        throw new AppError(404, "NOT_FOUND", "Recipient student not found.");
      }
      if (recipient.id === s.id) {
        throw new AppError(400, "VALIDATION_ERROR", "Cannot share a vehicle with yourself.");
      }
      if (recipient.status !== "ACTIVE") {
        throw new AppError(409, "STUDENT_NOT_ACTIVE", "Recipient student must be verified and ACTIVE.");
      }

      // Reusable grant row per (vehicle_id, recipient_student_id).
      const shRes = await client.query(
        `INSERT INTO vehicle_shares
           (campus_id, vehicle_id, recipient_student_id, grantor_student_id, starts_at, ends_at, revoked_at, updated_at)
         VALUES ($1, $2, $3, $4, $5, $6, NULL, now())
         ON CONFLICT (vehicle_id, recipient_student_id)
         DO UPDATE SET starts_at = EXCLUDED.starts_at,
                       ends_at = EXCLUDED.ends_at,
                       revoked_at = NULL,
                       grantor_student_id = EXCLUDED.grantor_student_id,
                       updated_at = now()
         RETURNING id, starts_at, ends_at, revoked_at, updated_at`,
        [
          req.auth.campusId,
          vehicleId,
          recipient.id,
          s.id,
          startsAt.toISOString(),
          endsAt ? endsAt.toISOString() : null,
        ]
      );
      const sh = shRes.rows[0];

      await writeAudit(client, {
        campusId: req.auth.campusId,
        actorAccountId: req.auth.accountId,
        action: "VEHICLE_SHARE_GRANTED",
        entityType: "vehicle_share",
        entityId: sh.id,
        requestId: req.requestId,
        safeMetadata: {
          vehicleId,
          recipientStudentId: recipient.id,
          permanent: endsAt === null,
        },
      });

      await client.query("COMMIT");
      syncHub.notifyCampus(req.auth.campusId, "SHARE_UPDATED");
      return sendData(
        res,
        {
          id: sh.id,
          vehicleId,
          recipientStudentNumber: recipient.student_number,
          recipientFullName: recipient.full_name,
          startsAt: sh.starts_at,
          endsAt: sh.ends_at,
          revokedAt: sh.revoked_at,
          updatedAt: sh.updated_at,
        },
        201
      );
    } catch (err) {
      await client.query("ROLLBACK").catch(() => {});
      throw err;
    } finally {
      client.release();
    }
  })
);

router.delete(
  "/vehicles/:id/shares/:shareId",
  requireRole("STUDENT"),
  asyncHandler(async (req, res) => {
    const { id: vehicleId, shareId } = req.params;
    if (!isUuid(vehicleId) || !isUuid(shareId)) {
      throw new AppError(400, "VALIDATION_ERROR", "Invalid vehicle or share id.");
    }

    const pool = getPool();
    const s = await getStudentForAccount(pool, req.auth.accountId, req.auth.campusId);
    const client = await pool.connect();
    try {
      await client.query("BEGIN");
      const vRes = await client.query(
        "SELECT id, owner_student_id FROM vehicles WHERE id = $1 AND campus_id = $2 FOR UPDATE",
        [vehicleId, req.auth.campusId]
      );
      const v = vRes.rows[0];
      if (!v) throw new AppError(404, "NOT_FOUND", "Vehicle not found.");
      if (v.owner_student_id !== s.id) {
        throw new AppError(403, "FORBIDDEN", "Only the vehicle owner may revoke shares.");
      }

      const upd = await client.query(
        `UPDATE vehicle_shares
         SET revoked_at = COALESCE(revoked_at, now()), updated_at = now()
         WHERE id = $1 AND vehicle_id = $2 AND campus_id = $3
         RETURNING id, revoked_at`,
        [shareId, vehicleId, req.auth.campusId]
      );
      if (upd.rowCount === 0) {
        throw new AppError(404, "NOT_FOUND", "Share grant not found.");
      }

      await writeAudit(client, {
        campusId: req.auth.campusId,
        actorAccountId: req.auth.accountId,
        action: "VEHICLE_SHARE_REVOKED",
        entityType: "vehicle_share",
        entityId: shareId,
        requestId: req.requestId,
        safeMetadata: { vehicleId },
      });

      await client.query("COMMIT");
      syncHub.notifyCampus(req.auth.campusId, "SHARE_UPDATED");
      return sendData(res, { id: upd.rows[0].id, revokedAt: upd.rows[0].revoked_at });
    } catch (err) {
      await client.query("ROLLBACK").catch(() => {});
      throw err;
    } finally {
      client.release();
    }
  })
);

export { router as studentRouter };
