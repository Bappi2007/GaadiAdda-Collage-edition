import express from "express";
import { getPool } from "../config/db.js";
import { requireAuth, requireRole } from "../middleware/auth.js";
import { writeAudit } from "../utils/audit.js";
import { AppError, asyncHandler, sendData } from "../utils/errors.js";
import { isUuid, isValidNonEmptyString, normalizePlate, parseIsoDate } from "../utils/normalize.js";

const router = express.Router();

router.use(requireAuth, requireRole("GATEKEEPER"));

async function assertGateAndDevice(db, { campusId, accountId, gateId, deviceId }) {
  const assignRes = await db.query(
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

  const devRes = await db.query(
    `SELECT id, gate_id, status FROM devices WHERE id = $1 AND campus_id = $2`,
    [deviceId, campusId]
  );
  const dev = devRes.rows[0];
  if (!dev || dev.status !== "ACTIVE" || dev.gate_id !== gateId) {
    return { ok: false, reasonCode: "DEVICE_REVOKED" };
  }
  return { ok: true };
}

function mapVisitor(r) {
  return {
    id: r.id,
    entryEventId: r.entry_event_key,
    exitEventId: r.exit_event_key,
    plateDisplay: r.plate_display,
    plateNormalized: r.plate_normalized,
    visitorName: r.visitor_name,
    state: r.state,
    entryGateId: r.entry_gate_id,
    enteredAt: r.entered_at,
    exitGateId: r.exit_gate_id,
    exitedAt: r.exited_at,
    source: r.source,
    updatedAt: r.updated_at,
  };
}

/**
 * List currently OPEN visitor entries for cross-gate synchronization.
 */
router.get(
  "/sync",
  asyncHandler(async (req, res) => {
    const pool = getPool();
    const result = await pool.query(
      `SELECT id, entry_event_key, exit_event_key, plate_display, plate_normalized,
              visitor_name, state, entry_gate_id, entered_at, exit_gate_id, exited_at,
              source, updated_at
       FROM visitor_entries
       WHERE campus_id = $1 AND state = 'OPEN'
       ORDER BY entered_at DESC
       LIMIT 500`,
      [req.auth.campusId]
    );
    return sendData(res, { items: result.rows.map(mapVisitor) });
  })
);

/**
 * Look up an OPEN visitor entry by plate number for manual exit confirmation.
 */
router.get(
  "/open",
  asyncHandler(async (req, res) => {
    const norm = normalizePlate(String(req.query.plate ?? ""));
    if (!norm) {
      throw new AppError(400, "VALIDATION_ERROR", "Valid plate query parameter is required.");
    }
    const pool = getPool();
    const found = await pool.query(
      `SELECT id, entry_event_key, exit_event_key, plate_display, plate_normalized,
              visitor_name, state, entry_gate_id, entered_at, exit_gate_id, exited_at,
              source, updated_at
       FROM visitor_entries
       WHERE campus_id = $1 AND plate_normalized = $2 AND state = 'OPEN'
       LIMIT 1`,
      [req.auth.campusId, norm.plateNormalized]
    );
    if (found.rowCount === 0) {
      return sendData(res, { found: false, entry: null });
    }
    return sendData(res, { found: true, entry: mapVisitor(found.rows[0]) });
  })
);

/**
 * Record a manual non-student / visitor entry after OCR plate scan + gatekeeper name entry.
 * Rejects registered student/faculty plates so RFID and exit locks can never be bypassed.
 */
router.post(
  "/entry",
  asyncHandler(async (req, res) => {
    const {
      eventId,
      plate,
      visitorName,
      gateId,
      deviceId,
      occurredAt,
      source = "ONLINE",
    } = req.body ?? {};

    if (!isUuid(eventId) || !isUuid(gateId) || !isUuid(deviceId)) {
      throw new AppError(400, "VALIDATION_ERROR", "eventId, gateId, and deviceId are required.");
    }
    const norm = normalizePlate(plate);
    if (!norm) {
      throw new AppError(400, "VALIDATION_ERROR", "Valid vehicle plate is required.");
    }
    if (!isValidNonEmptyString(visitorName, 2, 120)) {
      throw new AppError(400, "VALIDATION_ERROR", "Visitor name (2-120 chars) is required.");
    }
    const cleanSource = source === "OFFLINE" ? "OFFLINE" : "ONLINE";
    const enteredAt = parseIsoDate(occurredAt) ?? new Date();

    const pool = getPool();
    const client = await pool.connect();
    try {
      await client.query("BEGIN");

      // Idempotency check FIRST
      const existing = await client.query(
        `SELECT id, entry_event_key, exit_event_key, plate_display, plate_normalized,
                visitor_name, state, entry_gate_id, entered_at, exit_gate_id, exited_at,
                source, updated_at
         FROM visitor_entries
         WHERE campus_id = $1 AND entry_event_key = $2`,
        [req.auth.campusId, eventId]
      );
      if (existing.rowCount > 0) {
        await client.query("COMMIT");
        return sendData(res, { ...mapVisitor(existing.rows[0]), idempotentReplay: true });
      }

      const gateCheck = await assertGateAndDevice(client, {
        campusId: req.auth.campusId,
        accountId: req.auth.accountId,
        gateId,
        deviceId,
      });
      if (!gateCheck.ok) {
        throw new AppError(403, gateCheck.reasonCode, "Gate assignment or device is not active.");
      }

      // Never allow registered student/faculty vehicles to bypass RFID or exit locks via Visitor mode.
      const regVeh = await client.query(
        `SELECT id FROM vehicles WHERE campus_id = $1 AND plate_normalized = $2 AND status = 'ACTIVE' LIMIT 1`,
        [req.auth.campusId, norm.plateNormalized]
      );
      if (regVeh.rowCount > 0) {
        throw new AppError(
          409,
          "REGISTERED_VEHICLE_USE_RFID",
          "This plate is registered to a student or faculty member. Use RFID Entry instead."
        );
      }

      const ins = await client.query(
        `INSERT INTO visitor_entries
           (campus_id, entry_event_key, plate_display, plate_normalized, visitor_name,
            state, entry_gate_id, entry_device_id, entry_actor_id, entered_at, source)
         VALUES ($1, $2, $3, $4, $5, 'OPEN', $6, $7, $8, $9, $10)
         RETURNING id, entry_event_key, exit_event_key, plate_display, plate_normalized,
                   visitor_name, state, entry_gate_id, entered_at, exit_gate_id, exited_at,
                   source, updated_at`,
        [
          req.auth.campusId,
          eventId,
          norm.plateDisplay,
          norm.plateNormalized,
          visitorName.trim(),
          gateId,
          deviceId,
          req.auth.accountId,
          enteredAt.toISOString(),
          cleanSource,
        ]
      );

      await writeAudit(client, {
        campusId: req.auth.campusId,
        actorAccountId: req.auth.accountId,
        action: "VISITOR_ENTRY_RECORDED",
        entityType: "visitor_entry",
        entityId: ins.rows[0].id,
        requestId: req.requestId,
        safeMetadata: { eventId, gateId, deviceId, plateNormalized: norm.plateNormalized, source: cleanSource },
      });

      await client.query("COMMIT");
      return sendData(res, mapVisitor(ins.rows[0]), 201);
    } catch (err) {
      await client.query("ROLLBACK").catch(() => {});
      if (err.code === "23505") {
        throw new AppError(
          409,
          "ALREADY_INSIDE",
          "This visitor vehicle already has an open entry inside campus."
        );
      }
      throw err;
    } finally {
      client.release();
    }
  })
);

/**
 * Confirm exit for an OPEN visitor entry (matched by plate or entryId).
 */
router.post(
  "/exit",
  asyncHandler(async (req, res) => {
    const { eventId, entryId, plate, gateId, deviceId, occurredAt } = req.body ?? {};
    if (!isUuid(eventId) || !isUuid(gateId) || !isUuid(deviceId)) {
      throw new AppError(400, "VALIDATION_ERROR", "eventId, gateId, and deviceId are required.");
    }
    const norm = plate ? normalizePlate(plate) : null;
    if (!isUuid(entryId) && !norm) {
      throw new AppError(400, "VALIDATION_ERROR", "Either entryId or valid plate is required.");
    }
    const exitedAt = parseIsoDate(occurredAt) ?? new Date();

    const pool = getPool();
    const client = await pool.connect();
    try {
      await client.query("BEGIN");

      // Idempotency check FIRST
      const existing = await client.query(
        `SELECT id, entry_event_key, exit_event_key, plate_display, plate_normalized,
                visitor_name, state, entry_gate_id, entered_at, exit_gate_id, exited_at,
                source, updated_at
         FROM visitor_entries
         WHERE campus_id = $1 AND exit_event_key = $2`,
        [req.auth.campusId, eventId]
      );
      if (existing.rowCount > 0) {
        await client.query("COMMIT");
        return sendData(res, { ...mapVisitor(existing.rows[0]), idempotentReplay: true });
      }

      const gateCheck = await assertGateAndDevice(client, {
        campusId: req.auth.campusId,
        accountId: req.auth.accountId,
        gateId,
        deviceId,
      });
      if (!gateCheck.ok) {
        throw new AppError(403, gateCheck.reasonCode, "Gate assignment or device is not active.");
      }

      const openRes = isUuid(entryId)
        ? await client.query(
            `SELECT id, plate_normalized, entered_at FROM visitor_entries
             WHERE campus_id = $1 AND id = $2 AND state = 'OPEN' FOR UPDATE`,
            [req.auth.campusId, entryId]
          )
        : await client.query(
            `SELECT id, plate_normalized, entered_at FROM visitor_entries
             WHERE campus_id = $1 AND plate_normalized = $2 AND state = 'OPEN' FOR UPDATE`,
            [req.auth.campusId, norm.plateNormalized]
          );

      if (openRes.rowCount === 0) {
        throw new AppError(404, "NO_ACTIVE_VISIT", "No open visitor entry found for this plate.");
      }
      const openRow = openRes.rows[0];

      const upd = await client.query(
        `UPDATE visitor_entries
         SET state = 'CLOSED',
             exit_event_key = $1,
             exit_gate_id = $2,
             exit_device_id = $3,
             exit_actor_id = $4,
             exited_at = GREATEST($5::timestamptz, entered_at),
             updated_at = now()
         WHERE id = $6
         RETURNING id, entry_event_key, exit_event_key, plate_display, plate_normalized,
                   visitor_name, state, entry_gate_id, entered_at, exit_gate_id, exited_at,
                   source, updated_at`,
        [eventId, gateId, deviceId, req.auth.accountId, exitedAt.toISOString(), openRow.id]
      );

      await writeAudit(client, {
        campusId: req.auth.campusId,
        actorAccountId: req.auth.accountId,
        action: "VISITOR_EXIT_RECORDED",
        entityType: "visitor_entry",
        entityId: openRow.id,
        requestId: req.requestId,
        safeMetadata: { eventId, gateId, deviceId, plateNormalized: openRow.plate_normalized },
      });

      await client.query("COMMIT");
      return sendData(res, mapVisitor(upd.rows[0]));
    } catch (err) {
      await client.query("ROLLBACK").catch(() => {});
      throw err;
    } finally {
      client.release();
    }
  })
);

export { router as visitorRouter };
