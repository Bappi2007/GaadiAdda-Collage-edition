import crypto from "node:crypto";
import express from "express";
import { getPool } from "../config/db.js";
import { env } from "../config/env.js";
import { requireAuth, requireRole } from "../middleware/auth.js";
import { writeAudit } from "../utils/audit.js";
import { fetchGateEventHistory } from "../utils/gateEventHistory.js";
import { syncHub } from "../ws/syncHub.js";
import {
  canonicalizeUidHex,
  computeRequestHash,
  createScopedCardRef,
  digestUid,
  verifyScopedCardRef,
} from "../utils/crypto.js";
import { AppError, asyncHandler, sendData } from "../utils/errors.js";
import {
  isUuid,
  isValidNonEmptyString,
  normalizeMobileNumber,
  normalizeStudentNumber,
  parseIsoDate,
} from "../utils/normalize.js";

const router = express.Router();

router.use(requireAuth, requireRole("GATEKEEPER"));

async function assertGateAndDevice(client, { campusId, accountId, gateId, deviceId }) {
  const assignRes = await client.query(
    `SELECT ga.active, g.active AS gate_active, g.campus_id AS gate_campus_id
     FROM gate_assignments ga
     JOIN gates g ON g.id = ga.gate_id
     WHERE ga.account_id = $1 AND ga.gate_id = $2`,
    [accountId, gateId]
  );
  const assign = assignRes.rows[0];
  if (!assign || !assign.active || !assign.gate_active || assign.gate_campus_id !== campusId) {
    return { ok: false, reasonCode: "GATE_NOT_ASSIGNED" };
  }

  const devRes = await client.query(
    `SELECT id, gate_id, status FROM devices
     WHERE id = $1 AND campus_id = $2`,
    [deviceId, campusId]
  );
  const dev = devRes.rows[0];
  if (!dev || dev.status !== "ACTIVE" || dev.gate_id !== gateId) {
    return { ok: false, reasonCode: "DEVICE_REVOKED" };
  }
  return { ok: true };
}

router.get(
  "/students",
  asyncHandler(async (req, res) => {
    const rawQuery = typeof req.query.studentNumber === "string" ? req.query.studentNumber : "";
    const num = normalizeStudentNumber(rawQuery);
    const mobile = normalizeMobileNumber(rawQuery);
    if (!num && !mobile) {
      throw new AppError(
        400,
        "VALIDATION_ERROR",
        "Exact studentNumber or mobile number query parameter is required."
      );
    }
    const pool = getPool();
    const sRes = await pool.query(
      `SELECT s.id, s.student_number, s.mobile_number, s.full_name, s.department, s.branch,
              s.academic_year, s.semester, s.status,
              EXISTS (SELECT 1 FROM rfid_cards c WHERE c.student_id = s.id AND c.status = 'ACTIVE') AS card_linked
       FROM students s
       WHERE s.campus_id = $1
         AND (
           ($2::text IS NOT NULL AND s.student_number = $2)
           OR ($3::text IS NOT NULL AND s.mobile_number = $3)
         )
       ORDER BY (s.branch = 'FACULTY') DESC, s.created_at DESC
       LIMIT 1`,
      [req.auth.campusId, num, mobile]
    );
    const s = sRes.rows[0];
    if (!s) throw new AppError(404, "NOT_FOUND", "Student or faculty member not found.");

    return sendData(res, {
      id: s.id,
      studentNumber: s.student_number,
      mobileNumber: s.mobile_number ?? null,
      memberType: s.branch === "FACULTY" ? "FACULTY" : "STUDENT",
      fullName: s.full_name,
      department: s.department,
      branch: s.branch,
      academicYear: s.academic_year,
      semester: s.semester,
      status: s.status,
      cardLinked: s.card_linked,
    });
  })
);

router.post(
  "/cards/link",
  asyncHandler(async (req, res) => {
    const { studentId, uidHex, gateId, deviceId, verificationConfirmed, eventId } = req.body ?? {};
    if (
      !isUuid(studentId) ||
      !isUuid(gateId) ||
      !isUuid(deviceId) ||
      !isUuid(eventId) ||
      verificationConfirmed !== true
    ) {
      throw new AppError(
        400,
        "VALIDATION_ERROR",
        "studentId, gateId, deviceId, eventId, and verificationConfirmed=true are required."
      );
    }

    const canonicalUid = canonicalizeUidHex(uidHex);
    if (!canonicalUid) {
      throw new AppError(400, "VALIDATION_ERROR", "Invalid RFID UID hex format.");
    }
    const uidDigest = digestUid(canonicalUid);

    const pool = getPool();
    const client = await pool.connect();
    try {
      await client.query("BEGIN");

      const gateCheck = await assertGateAndDevice(client, {
        campusId: req.auth.campusId,
        accountId: req.auth.accountId,
        gateId,
        deviceId,
      });
      if (!gateCheck.ok) {
        throw new AppError(403, gateCheck.reasonCode, "Gate assignment or device is not active.");
      }

      const sRes = await client.query(
        `SELECT id, account_id, status FROM students
         WHERE id = $1 AND campus_id = $2
         FOR UPDATE`,
        [studentId, req.auth.campusId]
      );
      const student = sRes.rows[0];
      if (!student) throw new AppError(404, "NOT_FOUND", "Student not found.");
      if (student.status === "SUSPENDED") {
        throw new AppError(409, "STUDENT_NOT_ACTIVE", "Cannot link card to a suspended student.");
      }

      const cardRes = await client.query(
        `INSERT INTO rfid_cards
           (campus_id, student_id, uid_digest, status, linked_by, digest_key_version)
         VALUES ($1, $2, $3, 'ACTIVE', $4, $5)
         RETURNING id, linked_at`,
        [req.auth.campusId, studentId, uidDigest, req.auth.accountId, env.uidKeyVersion]
      );
      const card = cardRes.rows[0];

      if (student.status === "PENDING_VERIFICATION") {
        await client.query(
          "UPDATE students SET status = 'ACTIVE', updated_at = now() WHERE id = $1",
          [studentId]
        );
        await client.query(
          "UPDATE accounts SET status = 'ACTIVE', updated_at = now() WHERE id = $1",
          [student.account_id]
        );
      }

      // Never store raw UID or UID digest in audit_log!
      await writeAudit(client, {
        campusId: req.auth.campusId,
        actorAccountId: req.auth.accountId,
        action: "RFID_CARD_LINKED",
        entityType: "rfid_card",
        entityId: card.id,
        requestId: req.requestId,
        safeMetadata: { studentId, gateId, deviceId, eventId },
      });

      await client.query("COMMIT");
      syncHub.notifyCampus(req.auth.campusId, "CARD_LINKED");
      return sendData(
        res,
        {
          cardId: card.id,
          studentId,
          studentStatus: "ACTIVE",
          linkedAt: card.linked_at,
        },
        201
      );
    } catch (err) {
      await client.query("ROLLBACK").catch(() => {});
      if (err.code === "23505") {
        throw new AppError(
          409,
          "CARD_ALREADY_LINKED",
          "Either this card or this student already has an active RFID link."
        );
      }
      throw err;
    } finally {
      client.release();
    }
  })
);

router.post(
  "/cards/resolve",
  asyncHandler(async (req, res) => {
    const { uidHex, gateId, deviceId } = req.body ?? {};
    if (!isUuid(gateId) || !isUuid(deviceId)) {
      throw new AppError(400, "VALIDATION_ERROR", "gateId and deviceId are required.");
    }
    const canonicalUid = canonicalizeUidHex(uidHex);
    if (!canonicalUid) {
      throw new AppError(400, "VALIDATION_ERROR", "Invalid RFID UID hex format.");
    }
    const uidDigest = digestUid(canonicalUid);

    const pool = getPool();
    const gateCheck = await assertGateAndDevice(pool, {
      campusId: req.auth.campusId,
      accountId: req.auth.accountId,
      gateId,
      deviceId,
    });
    if (!gateCheck.ok) {
      throw new AppError(403, gateCheck.reasonCode, "Gate assignment or device is not active.");
    }

    const cardRes = await pool.query(
      `SELECT c.id AS card_id, c.status AS card_status,
              s.id AS student_id, s.student_number, s.full_name, s.status AS student_status
       FROM rfid_cards c
       JOIN students s ON s.id = c.student_id
       WHERE c.campus_id = $1 AND c.uid_digest = $2
       ORDER BY (c.status = 'ACTIVE') DESC, c.linked_at DESC
       LIMIT 1`,
      [req.auth.campusId, uidDigest]
    );
    const card = cardRes.rows[0];
    if (!card) {
      return sendData(res, { resolved: false, reasonCode: "CARD_UNKNOWN" });
    }
    if (card.card_status !== "ACTIVE") {
      return sendData(res, { resolved: false, reasonCode: "CARD_REVOKED" });
    }
    if (card.student_status !== "ACTIVE") {
      return sendData(res, { resolved: false, reasonCode: "STUDENT_NOT_ACTIVE" });
    }

    const vehRes = await pool.query(
      `SELECT v.id, v.plate_display, v.plate_normalized, v.type, v.status,
              v.exit_locked, v.lock_version,
              CASE WHEN v.owner_student_id = $2 THEN 'OWNER' ELSE 'SHARED' END AS access_type,
              (SELECT vi.id FROM visits vi WHERE vi.vehicle_id = v.id AND vi.state = 'OPEN' LIMIT 1) AS open_visit_id
       FROM vehicles v
       WHERE v.campus_id = $1
         AND v.status = 'ACTIVE'
         AND (
           v.owner_student_id = $2
           OR EXISTS (
             SELECT 1 FROM vehicle_shares sh
             WHERE sh.vehicle_id = v.id
               AND sh.recipient_student_id = $2
               AND sh.revoked_at IS NULL
               AND sh.starts_at <= now()
               AND (sh.ends_at IS NULL OR sh.ends_at > now())
           )
         )
       ORDER BY v.plate_display ASC`,
      [req.auth.campusId, card.student_id]
    );

    const cardRef = createScopedCardRef({
      cardId: card.card_id,
      campusId: req.auth.campusId,
      actorAccountId: req.auth.accountId,
      gateId,
      deviceId,
    });

    return sendData(res, {
      resolved: true,
      cardRef,
      student: {
        id: card.student_id,
        studentNumber: card.student_number,
        fullName: card.full_name,
      },
      eligibleVehicles: vehRes.rows.map((v) => ({
        id: v.id,
        plateDisplay: v.plate_display,
        plateNormalized: v.plate_normalized,
        type: v.type,
        accessType: v.access_type,
        exitLocked: v.exit_locked,
        lockVersion: Number(v.lock_version),
        hasOpenVisit: v.open_visit_id !== null,
        openVisitId: v.open_visit_id,
      })),
    });
  })
);

router.post(
  "/decisions",
  asyncHandler(async (req, res) => {
    const {
      eventId,
      direction,
      cardRef,
      vehicleId,
      gateId,
      deviceId,
      physicalPlateConfirmed,
      clientTime,
    } = req.body ?? {};

    const idempHeader = req.headers["idempotency-key"];
    if (typeof idempHeader === "string" && idempHeader !== eventId) {
      throw new AppError(400, "VALIDATION_ERROR", "Idempotency-Key header must match eventId.");
    }

    if (
      !isUuid(eventId) ||
      (direction !== "ENTRY" && direction !== "EXIT") ||
      !isUuid(vehicleId) ||
      !isUuid(gateId) ||
      !isUuid(deviceId) ||
      typeof cardRef !== "string" ||
      physicalPlateConfirmed !== true
    ) {
      throw new AppError(400, "VALIDATION_ERROR", "Invalid gate decision payload.");
    }

    const parsedClientTime = parseIsoDate(clientTime) ?? new Date();
    const reqHash = computeRequestHash({
      eventId,
      direction,
      vehicleId,
      gateId,
      deviceId,
      physicalPlateConfirmed,
    });

    const pool = getPool();
    const client = await pool.connect();
    try {
      await client.query("BEGIN");

      // 1. Check idempotency FIRST inside transaction.
      const existingEventRes = await client.query(
        `SELECT event_key, actor_account_id, request_hash, outcome, reason_code, visit_id, received_at, vehicle_id
         FROM gate_events
         WHERE campus_id = $1 AND event_key = $2`,
        [req.auth.campusId, eventId]
      );
      if (existingEventRes.rowCount > 0) {
        const ev = existingEventRes.rows[0];
        if (ev.actor_account_id !== req.auth.accountId || ev.request_hash !== reqHash) {
          await client.query("ROLLBACK");
          throw new AppError(409, "IDEMPOTENCY_CONFLICT", "eventId already used with a different payload or actor.");
        }
        const vVerRes = await client.query("SELECT lock_version FROM vehicles WHERE id = $1", [ev.vehicle_id]);
        await client.query("COMMIT");
        return sendData(res, {
          eventId: ev.event_key,
          decision: ev.outcome,
          reasonCode: ev.reason_code,
          visitId: ev.visit_id,
          serverTime: ev.received_at,
          lockVersion: vVerRes.rows[0] ? Number(vVerRes.rows[0].lock_version) : 0,
          idempotentReplay: true,
        });
      }

      // 2. Authenticate gate assignment & device.
      const gateCheck = await assertGateAndDevice(client, {
        campusId: req.auth.campusId,
        accountId: req.auth.accountId,
        gateId,
        deviceId,
      });

      const cardClaim = verifyScopedCardRef(cardRef, {
        actorAccountId: req.auth.accountId,
        gateId,
        deviceId,
        campusId: req.auth.campusId,
      });

      // Helper to persist decision + audit atomically.
      const finalize = async ({ cardId = null, visitId = null, outcome, reasonCode, lockVersion = 0 }) => {
        const evInsert = await client.query(
          `INSERT INTO gate_events
             (campus_id, event_key, actor_account_id, gate_id, device_id, card_id, vehicle_id, visit_id,
              type, source, client_time, outcome, reason_code, request_hash)
           VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, 'ONLINE', $10, $11, $12, $13)
           RETURNING received_at`,
          [
            req.auth.campusId,
            eventId,
            req.auth.accountId,
            gateId,
            deviceId,
            cardId,
            vehicleId,
            visitId,
            direction,
            parsedClientTime.toISOString(),
            outcome,
            reasonCode,
            reqHash,
          ]
        );
        await writeAudit(client, {
          campusId: req.auth.campusId,
          actorAccountId: req.auth.accountId,
          action: `GATE_${direction}_${outcome}`,
          entityType: "gate_event",
          entityId: eventId,
          requestId: req.requestId,
          safeMetadata: { vehicleId, gateId, deviceId, reasonCode, visitId },
        });
        await client.query("COMMIT");
        return sendData(res, {
          eventId,
          decision: outcome,
          reasonCode,
          visitId,
          serverTime: evInsert.rows[0].received_at,
          lockVersion,
        });
      };

      if (!gateCheck.ok) {
        return await finalize({ outcome: "DENIED", reasonCode: gateCheck.reasonCode });
      }
      if (!cardClaim) {
        return await finalize({ outcome: "DENIED", reasonCode: "CARD_UNKNOWN" });
      }

      // 3. Acquire vehicle row lock BEFORE re-reading lock/access/visit state.
      const vRes = await client.query(
        `SELECT id, owner_student_id, status, exit_locked, lock_version
         FROM vehicles
         WHERE id = $1 AND campus_id = $2
         FOR UPDATE`,
        [vehicleId, req.auth.campusId]
      );
      const vehicle = vRes.rows[0];
      if (!vehicle) {
        return await finalize({ cardId: cardClaim.cardId, outcome: "DENIED", reasonCode: "VEHICLE_NOT_ACTIVE" });
      }
      const lockVersion = Number(vehicle.lock_version);

      // 4. Re-read card & student state in the same transaction.
      const csRes = await client.query(
        `SELECT c.id AS card_id, c.status AS card_status, s.id AS student_id, s.status AS student_status
         FROM rfid_cards c
         JOIN students s ON s.id = c.student_id
         WHERE c.id = $1 AND c.campus_id = $2`,
        [cardClaim.cardId, req.auth.campusId]
      );
      const cs = csRes.rows[0];
      if (!cs) {
        return await finalize({ outcome: "DENIED", reasonCode: "CARD_UNKNOWN", lockVersion });
      }
      if (cs.card_status !== "ACTIVE") {
        return await finalize({ cardId: cs.card_id, outcome: "DENIED", reasonCode: "CARD_REVOKED", lockVersion });
      }
      if (cs.student_status !== "ACTIVE") {
        return await finalize({ cardId: cs.card_id, outcome: "DENIED", reasonCode: "STUDENT_NOT_ACTIVE", lockVersion });
      }

      if (vehicle.status !== "ACTIVE") {
        return await finalize({ cardId: cs.card_id, outcome: "DENIED", reasonCode: "VEHICLE_NOT_ACTIVE", lockVersion });
      }

      // Check exit lock BEFORE authorizing any exit — no override for locks!
      if (direction === "EXIT" && vehicle.exit_locked) {
        return await finalize({ cardId: cs.card_id, outcome: "DENIED", reasonCode: "VEHICLE_LOCKED", lockVersion });
      }

      // 5. Check ownership or active share window.
      let hasAccess = vehicle.owner_student_id === cs.student_id;
      let shareExpired = false;
      if (!hasAccess) {
        const shRes = await client.query(
          `SELECT starts_at, ends_at, revoked_at
           FROM vehicle_shares
           WHERE vehicle_id = $1 AND recipient_student_id = $2 AND campus_id = $3`,
          [vehicleId, cs.student_id, req.auth.campusId]
        );
        const sh = shRes.rows[0];
        if (sh) {
          const now = Date.now();
          const active =
            sh.revoked_at === null &&
            new Date(sh.starts_at).getTime() <= now &&
            (sh.ends_at === null || new Date(sh.ends_at).getTime() > now);
          if (active) {
            hasAccess = true;
          } else {
            shareExpired = true;
          }
        }
      }
      if (!hasAccess) {
        return await finalize({
          cardId: cs.card_id,
          outcome: "DENIED",
          reasonCode: shareExpired ? "SHARE_EXPIRED" : "NO_ACCESS",
          lockVersion,
        });
      }

      // 6. Check open visit and commit atomically.
      const openVisitRes = await client.query(
        `SELECT id, entered_at FROM visits
         WHERE vehicle_id = $1 AND state = 'OPEN'
         FOR UPDATE`,
        [vehicleId]
      );
      const openVisit = openVisitRes.rows[0];

      if (direction === "ENTRY") {
        if (openVisit) {
          return await finalize({
            cardId: cs.card_id,
            visitId: openVisit.id,
            outcome: "DENIED",
            reasonCode: "ALREADY_INSIDE",
            lockVersion,
          });
        }
        // Insert gate_event first (no visit_id yet), then visit, then link cyclic FK.
        const evInsert = await client.query(
          `INSERT INTO gate_events
             (campus_id, event_key, actor_account_id, gate_id, device_id, card_id, vehicle_id,
              type, source, client_time, outcome, reason_code, request_hash)
           VALUES ($1, $2, $3, $4, $5, $6, $7, 'ENTRY', 'ONLINE', $8, 'AUTHORIZED', 'OK', $9)
           RETURNING id, received_at`,
          [
            req.auth.campusId,
            eventId,
            req.auth.accountId,
            gateId,
            deviceId,
            cs.card_id,
            vehicleId,
            parsedClientTime.toISOString(),
            reqHash,
          ]
        );
        const evRow = evInsert.rows[0];
        const visitInsert = await client.query(
          `INSERT INTO visits
             (campus_id, vehicle_id, entry_student_id, entry_gate_id, entry_event_id, state)
           VALUES ($1, $2, $3, $4, $5, 'OPEN')
           RETURNING id`,
          [req.auth.campusId, vehicleId, cs.student_id, gateId, evRow.id]
        );
        const visitId = visitInsert.rows[0].id;
        await client.query("UPDATE gate_events SET visit_id = $1 WHERE id = $2", [visitId, evRow.id]);

        await writeAudit(client, {
          campusId: req.auth.campusId,
          actorAccountId: req.auth.accountId,
          action: "GATE_ENTRY_AUTHORIZED",
          entityType: "visit",
          entityId: visitId,
          requestId: req.requestId,
          safeMetadata: { eventId, vehicleId, gateId, deviceId, studentId: cs.student_id },
        });
        await client.query("COMMIT");
        syncHub.notifyCampus(req.auth.campusId, "VISIT_CHANGED");
        return sendData(res, {
          eventId,
          decision: "AUTHORIZED",
          reasonCode: "OK",
          visitId,
          serverTime: evRow.received_at,
          lockVersion,
        });
      }

      // EXIT branch
      if (!openVisit) {
        return await finalize({
          cardId: cs.card_id,
          outcome: "DENIED",
          reasonCode: "NO_ACTIVE_VISIT",
          lockVersion,
        });
      }

      const evInsert = await client.query(
        `INSERT INTO gate_events
           (campus_id, event_key, actor_account_id, gate_id, device_id, card_id, vehicle_id, visit_id,
            type, source, client_time, outcome, reason_code, request_hash)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, 'EXIT', 'ONLINE', $9, 'AUTHORIZED', 'OK', $10)
         RETURNING id, received_at`,
        [
          req.auth.campusId,
          eventId,
          req.auth.accountId,
          gateId,
          deviceId,
          cs.card_id,
          vehicleId,
          openVisit.id,
          parsedClientTime.toISOString(),
          reqHash,
        ]
      );
      const evRow = evInsert.rows[0];
      await client.query(
        `UPDATE visits
         SET state = 'CLOSED', exit_student_id = $1, exit_gate_id = $2, exit_event_id = $3,
             exited_at = GREATEST(now(), entered_at)
         WHERE id = $4`,
        [cs.student_id, gateId, evRow.id, openVisit.id]
      );
      await writeAudit(client, {
        campusId: req.auth.campusId,
        actorAccountId: req.auth.accountId,
        action: "GATE_EXIT_AUTHORIZED",
        entityType: "visit",
        entityId: openVisit.id,
        requestId: req.requestId,
        safeMetadata: { eventId, vehicleId, gateId, deviceId, studentId: cs.student_id, lockVersion },
      });
      await client.query("COMMIT");
      syncHub.notifyCampus(req.auth.campusId, "VISIT_CHANGED");
      return sendData(res, {
        eventId,
        decision: "AUTHORIZED",
        reasonCode: "OK",
        visitId: openVisit.id,
        serverTime: evRow.received_at,
        lockVersion,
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
  "/cache",
  asyncHandler(async (req, res) => {
    const { gateId, deviceId } = req.query;
    if (!isUuid(gateId) || !isUuid(deviceId)) {
      throw new AppError(400, "VALIDATION_ERROR", "gateId and deviceId query params are required.");
    }
    const pool = getPool();
    const gateCheck = await assertGateAndDevice(pool, {
      campusId: req.auth.campusId,
      accountId: req.auth.accountId,
      gateId,
      deviceId,
    });
    if (!gateCheck.ok) {
      throw new AppError(403, gateCheck.reasonCode, "Gate assignment or device is not active.");
    }

    const generatedAt = new Date();
    const expiresAt = new Date(generatedAt.getTime() + env.offlineCacheTtlSeconds * 1000);
    const cacheRevision = crypto
      .createHash("sha256")
      .update(`${req.auth.campusId}:${gateId}:${generatedAt.toISOString()}`)
      .digest("hex")
      .slice(0, 16);

    const vehiclesRes = await pool.query(
      `SELECT v.id, v.plate_display, v.owner_student_id, v.status, v.exit_locked, v.lock_version,
              EXISTS (SELECT 1 FROM visits vi WHERE vi.vehicle_id = v.id AND vi.state = 'OPEN') AS has_open_visit
       FROM vehicles v
       WHERE v.campus_id = $1 AND v.status = 'ACTIVE'`,
      [req.auth.campusId]
    );

    return sendData(res, {
      cacheRevision,
      generatedAt: generatedAt.toISOString(),
      expiresAt: expiresAt.toISOString(),
      ttlSeconds: env.offlineCacheTtlSeconds,
      offlineExceptionsEnabled: env.offlineExceptionsEnabled,
      vehicles: vehiclesRes.rows.map((v) => ({
        id: v.id,
        plateDisplay: v.plate_display,
        ownerStudentId: v.owner_student_id,
        exitLocked: v.exit_locked,
        lockVersion: Number(v.lock_version),
        hasOpenVisit: v.has_open_visit,
      })),
    });
  })
);

router.post(
  "/sync",
  asyncHandler(async (req, res) => {
    const events = req.body?.events;
    if (!Array.isArray(events) || events.length > 50) {
      throw new AppError(400, "VALIDATION_ERROR", "events must be an array (max 50).");
    }

    const pool = getPool();
    const results = [];

    for (const item of events) {
      if (
        !isUuid(item?.eventId) ||
        (item?.type !== "ENTRY" && item?.type !== "EXIT") ||
        !isUuid(item?.gateId) ||
        !isUuid(item?.deviceId) ||
        !isUuid(item?.vehicleId) ||
        !isValidNonEmptyString(item?.cacheRevision, 1, 80)
      ) {
        results.push({
          eventId: item?.eventId ?? null,
          status: "REJECTED",
          reasonCode: "VALIDATION_ERROR",
        });
        continue;
      }

      const client = await pool.connect();
      try {
        await client.query("BEGIN");
        const existing = await client.query(
          "SELECT reconciliation_status, reason FROM offline_events WHERE campus_id = $1 AND event_key = $2",
          [req.auth.campusId, item.eventId]
        );
        if (existing.rowCount > 0) {
          await client.query("COMMIT");
          results.push({
            eventId: item.eventId,
            status: existing.rows[0].reconciliation_status,
            reasonCode: existing.rows[0].reason,
            idempotentReplay: true,
          });
          continue;
        }

        const gateCheck = await assertGateAndDevice(client, {
          campusId: req.auth.campusId,
          accountId: req.auth.accountId,
          gateId: item.gateId,
          deviceId: item.deviceId,
        });
        if (!gateCheck.ok) {
          await client.query("ROLLBACK");
          results.push({
            eventId: item.eventId,
            status: "REJECTED",
            reasonCode: gateCheck.reasonCode,
          });
          continue;
        }

        const occurredAt = parseIsoDate(item.occurredAt) ?? new Date();
        const cacheGenAt = parseIsoDate(item.cacheGeneratedAt) ?? occurredAt;
        const localOutcome = ["PROVISIONAL_ENTRY", "MANUAL_EXCEPTION", "DENIED"].includes(
          item.localOutcome
        )
          ? item.localOutcome
          : "DENIED";

        let status = "CONFLICT";
        let reason = "SYNC_CONFLICT";

        if (localOutcome === "MANUAL_EXCEPTION" && !env.offlineExceptionsEnabled) {
          status = "REJECTED";
          reason = "OFFLINE_APPROVAL_REQUIRED";
        } else if (localOutcome === "DENIED") {
          status = "ACCEPTED";
          reason = "OK";
        } else if (localOutcome === "PROVISIONAL_ENTRY" && item.type === "ENTRY") {
          const openCheck = await client.query(
            "SELECT id FROM visits WHERE vehicle_id = $1 AND state = 'OPEN'",
            [item.vehicleId]
          );
          status = openCheck.rowCount > 0 ? "CONFLICT" : "PENDING";
          reason = openCheck.rowCount > 0 ? "ALREADY_INSIDE" : "SYNC_CONFLICT";
        }

        await client.query(
          `INSERT INTO offline_events
             (campus_id, event_key, gate_id, device_id, actor_id, vehicle_id, direction,
              occurred_at, cache_revision, cache_generated_at, local_outcome,
              reconciliation_status, reason)
           VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13)`,
          [
            req.auth.campusId,
            item.eventId,
            item.gateId,
            item.deviceId,
            req.auth.accountId,
            item.vehicleId,
            item.type,
            occurredAt.toISOString(),
            item.cacheRevision,
            cacheGenAt.toISOString(),
            localOutcome,
            status,
            reason,
          ]
        );
        await client.query("COMMIT");
        results.push({ eventId: item.eventId, status, reasonCode: reason });
      } catch (err) {
        await client.query("ROLLBACK").catch(() => {});
        results.push({ eventId: item.eventId, status: "REJECTED", reasonCode: "VALIDATION_ERROR" });
      } finally {
        client.release();
      }
    }

    return sendData(res, { results });
  })
);

// Mirrors the Admin Entry / Exit Log for authorized gatekeepers (all campus vehicles + owner names, no raw UIDs).
router.get(
  "/history",
  asyncHandler(async (req, res) => {
    const { direction, outcome, gateId, limit } = req.query;
    const items = await fetchGateEventHistory(getPool(), {
      campusId: req.auth.campusId,
      limit,
      direction,
      outcome,
      gateId,
    });
    return sendData(res, { items });
  })
);

router.post(
  "/exceptions/request",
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

export { router as gateRouter };
