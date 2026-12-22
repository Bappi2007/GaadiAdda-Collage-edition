import express from "express";
import { getPool } from "../config/db.js";
import { env } from "../config/env.js";
import { requireAuth, requireRole } from "../middleware/auth.js";
import { writeAudit } from "../utils/audit.js";
import { computeRequestHash } from "../utils/crypto.js";
import { AppError, asyncHandler, sendData } from "../utils/errors.js";
import { isUuid, parseIsoDate } from "../utils/normalize.js";
import { getCampusSyncPolicy } from "../utils/syncPolicy.js";
import { syncHub } from "../ws/syncHub.js";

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

function mapStudent(r) {
  return {
    id: r.id,
    studentNumber: r.student_number,
    mobileNumber: r.mobile_number ?? null,
    memberType: r.branch === "FACULTY" ? "FACULTY" : "STUDENT",
    fullName: r.full_name,
    department: r.department,
    branch: r.branch,
    academicYear: Number(r.academic_year),
    semester: Number(r.semester),
    status: r.status,
    deletedAt: r.deleted_at,
    syncVersion: Number(r.sync_version),
  };
}

function mapCard(r) {
  return {
    id: r.id,
    studentId: r.student_id,
    // Keyed HMAC-SHA256 digest only — raw RFID UID is NEVER stored or sent.
    lookupDigest: r.uid_digest,
    status: r.status,
    linkedAt: r.linked_at,
    revokedAt: r.revoked_at,
    digestKeyVersion: Number(r.digest_key_version),
    deletedAt: r.deleted_at,
    syncVersion: Number(r.sync_version),
  };
}

function mapVehicle(r) {
  return {
    id: r.id,
    ownerStudentId: r.owner_student_id,
    plateDisplay: r.plate_display,
    plateNormalized: r.plate_normalized,
    type: r.type,
    status: r.status,
    exitLocked: Boolean(r.exit_locked),
    lockVersion: Number(r.lock_version),
    deletedAt: r.deleted_at,
    syncVersion: Number(r.sync_version),
  };
}

function mapShare(r) {
  return {
    id: r.id,
    vehicleId: r.vehicle_id,
    recipientStudentId: r.recipient_student_id,
    grantorStudentId: r.grantor_student_id,
    startsAt: r.starts_at,
    endsAt: r.ends_at,
    revokedAt: r.revoked_at,
    deletedAt: r.deleted_at,
    syncVersion: Number(r.sync_version),
  };
}

function mapVisit(r) {
  return {
    id: r.id,
    vehicleId: r.vehicle_id,
    entryStudentId: r.entry_student_id,
    entryGateId: r.entry_gate_id,
    enteredAt: r.entered_at,
    state: r.state,
    exitStudentId: r.exit_student_id,
    exitGateId: r.exit_gate_id,
    exitedAt: r.exited_at,
    deletedAt: r.deleted_at,
    syncVersion: Number(r.sync_version),
  };
}

async function currentSeqCursor(db) {
  const r = await db.query(
    `SELECT COALESCE((SELECT last_value FROM sync_seq), 0)::bigint AS seq`
  );
  return Number(r.rows[0].seq);
}

/**
 * Paginated initial full sync (bootstrap) ordered by entity & sync_version.
 * Never returns raw RFID UIDs; returns keyed HMAC digests + dedicated lookup key
 * only to active, assigned, enrolled gatekeeper devices over HTTPS.
 */
router.get(
  "/bootstrap",
  asyncHandler(async (req, res) => {
    const { gateId, deviceId } = req.query;
    const entity = String(req.query.entity ?? "students").toLowerCase();
    const afterVersion = Math.max(0, Number.parseInt(String(req.query.afterVersion ?? "0"), 10) || 0);
    const limit = Math.min(1000, Math.max(1, Number.parseInt(String(req.query.limit ?? "500"), 10) || 500));

    if (!isUuid(gateId) || !isUuid(deviceId)) {
      throw new AppError(400, "VALIDATION_ERROR", "gateId and deviceId query params are required.");
    }
    const entityOrder = ["students", "cards", "vehicles", "shares", "visits"];
    if (!entityOrder.includes(entity)) {
      throw new AppError(400, "VALIDATION_ERROR", `entity must be one of: ${entityOrder.join(", ")}`);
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

    const policy = await getCampusSyncPolicy(pool, req.auth.campusId);
    const serverCursor = await currentSeqCursor(pool);
    const fetchLimit = limit + 1;

    let rows;
    let mapper;
    if (entity === "students") {
      rows = (
        await pool.query(
          `SELECT id, student_number, mobile_number, full_name, department, branch,
                  academic_year, semester, status, deleted_at, sync_version
           FROM students
           WHERE campus_id = $1 AND sync_version > $2
           ORDER BY sync_version ASC
           LIMIT $3`,
          [req.auth.campusId, afterVersion, fetchLimit]
        )
      ).rows;
      mapper = mapStudent;
    } else if (entity === "cards") {
      rows = (
        await pool.query(
          `SELECT id, student_id, uid_digest, status, linked_at, revoked_at,
                  digest_key_version, deleted_at, sync_version
           FROM rfid_cards
           WHERE campus_id = $1 AND sync_version > $2
           ORDER BY sync_version ASC
           LIMIT $3`,
          [req.auth.campusId, afterVersion, fetchLimit]
        )
      ).rows;
      mapper = mapCard;
    } else if (entity === "vehicles") {
      rows = (
        await pool.query(
          `SELECT id, owner_student_id, plate_display, plate_normalized, type, status,
                  exit_locked, lock_version, deleted_at, sync_version
           FROM vehicles
           WHERE campus_id = $1 AND sync_version > $2
           ORDER BY sync_version ASC
           LIMIT $3`,
          [req.auth.campusId, afterVersion, fetchLimit]
        )
      ).rows;
      mapper = mapVehicle;
    } else if (entity === "shares") {
      rows = (
        await pool.query(
          `SELECT id, vehicle_id, recipient_student_id, grantor_student_id,
                  starts_at, ends_at, revoked_at, deleted_at, sync_version
           FROM vehicle_shares
           WHERE campus_id = $1 AND sync_version > $2
           ORDER BY sync_version ASC
           LIMIT $3`,
          [req.auth.campusId, afterVersion, fetchLimit]
        )
      ).rows;
      mapper = mapShare;
    } else {
      // Initial sync loads all OPEN visits plus recent closed visits for history
      rows = (
        await pool.query(
          `SELECT id, vehicle_id, entry_student_id, entry_gate_id, entered_at, state,
                  exit_student_id, exit_gate_id, exited_at, deleted_at, sync_version
           FROM visits
           WHERE campus_id = $1 AND sync_version > $2
             AND (state = 'OPEN' OR entered_at >= now() - interval '30 days')
           ORDER BY sync_version ASC
           LIMIT $3`,
          [req.auth.campusId, afterVersion, fetchLimit]
        )
      ).rows;
      mapper = mapVisit;
    }

    const hasMore = rows.length > limit;
    const pageRows = hasMore ? rows.slice(0, limit) : rows;
    const nextAfterVersion =
      pageRows.length > 0 ? Number(pageRows[pageRows.length - 1].sync_version) : afterVersion;

    const currentIdx = entityOrder.indexOf(entity);
    const nextEntity = !hasMore && currentIdx < entityOrder.length - 1 ? entityOrder[currentIdx + 1] : null;
    const completed = !hasMore && nextEntity === null;

    const includeLookupKey = entity === "students" && afterVersion === 0;

    return sendData(res, {
      entity,
      items: pageRows.map(mapper),
      hasMore,
      nextAfterVersion,
      nextEntity,
      completed,
      serverCursor,
      serverTime: new Date().toISOString(),
      policy,
      // Keyed HMAC-SHA256 secret delivered strictly to active enrolled gatekeeper devices over HTTPS.
      lookupKey: includeLookupKey ? env.uidHmacSecret : undefined,
      lookupKeyVersion: includeLookupKey ? env.uidKeyVersion : undefined,
    });
  })
);

/**
 * Incremental delta sync: returns ONLY records with sync_version > sinceVersion
 * across students, rfid_cards, vehicles, vehicle_shares, and visits.
 */
router.get(
  "/delta",
  asyncHandler(async (req, res) => {
    const { gateId, deviceId } = req.query;
    const sinceVersion = Math.max(0, Number.parseInt(String(req.query.sinceVersion ?? "0"), 10) || 0);
    const limit = Math.min(500, Math.max(1, Number.parseInt(String(req.query.limit ?? "200"), 10) || 200));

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

    const fetchLimit = limit + 1;
    const [policy, serverCursor, stRes, cardRes, vehRes, shRes, viRes] = await Promise.all([
      getCampusSyncPolicy(pool, req.auth.campusId),
      currentSeqCursor(pool),
      pool.query(
        `SELECT id, student_number, mobile_number, full_name, department, branch,
                academic_year, semester, status, deleted_at, sync_version
         FROM students WHERE campus_id = $1 AND sync_version > $2
         ORDER BY sync_version ASC LIMIT $3`,
        [req.auth.campusId, sinceVersion, fetchLimit]
      ),
      pool.query(
        `SELECT id, student_id, uid_digest, status, linked_at, revoked_at,
                digest_key_version, deleted_at, sync_version
         FROM rfid_cards WHERE campus_id = $1 AND sync_version > $2
         ORDER BY sync_version ASC LIMIT $3`,
        [req.auth.campusId, sinceVersion, fetchLimit]
      ),
      pool.query(
        `SELECT id, owner_student_id, plate_display, plate_normalized, type, status,
                exit_locked, lock_version, deleted_at, sync_version
         FROM vehicles WHERE campus_id = $1 AND sync_version > $2
         ORDER BY sync_version ASC LIMIT $3`,
        [req.auth.campusId, sinceVersion, fetchLimit]
      ),
      pool.query(
        `SELECT id, vehicle_id, recipient_student_id, grantor_student_id,
                starts_at, ends_at, revoked_at, deleted_at, sync_version
         FROM vehicle_shares WHERE campus_id = $1 AND sync_version > $2
         ORDER BY sync_version ASC LIMIT $3`,
        [req.auth.campusId, sinceVersion, fetchLimit]
      ),
      pool.query(
        `SELECT id, vehicle_id, entry_student_id, entry_gate_id, entered_at, state,
                exit_student_id, exit_gate_id, exited_at, deleted_at, sync_version
         FROM visits WHERE campus_id = $1 AND sync_version > $2
         ORDER BY sync_version ASC LIMIT $3`,
        [req.auth.campusId, sinceVersion, fetchLimit]
      ),
    ]);

    const hasMore =
      stRes.rows.length > limit ||
      cardRes.rows.length > limit ||
      vehRes.rows.length > limit ||
      shRes.rows.length > limit ||
      viRes.rows.length > limit;

    const students = stRes.rows.slice(0, limit).map(mapStudent);
    const cards = cardRes.rows.slice(0, limit).map(mapCard);
    const vehicles = vehRes.rows.slice(0, limit).map(mapVehicle);
    const shares = shRes.rows.slice(0, limit).map(mapShare);
    const visits = viRes.rows.slice(0, limit).map(mapVisit);

    // Advance cursor safely: if any entity truncated at `limit`, use the MIN of their page-end cursors
    // so zero records are ever skipped on the next incremental pull!
    const allMaxVersions = [];
    const truncatedEnds = [];
    const check = (rawRows, mapped) => {
      if (rawRows.length > limit) {
        truncatedEnds.push(mapped[mapped.length - 1].syncVersion);
      }
      if (mapped.length > 0) {
        allMaxVersions.push(mapped[mapped.length - 1].syncVersion);
      }
    };
    check(stRes.rows, students);
    check(cardRes.rows, cards);
    check(vehRes.rows, vehicles);
    check(shRes.rows, shares);
    check(viRes.rows, visits);

    const nextCursor = hasMore
      ? Math.min(...truncatedEnds)
      : Math.max(sinceVersion, serverCursor, ...allMaxVersions);

    return sendData(res, {
      sinceVersion,
      nextCursor,
      hasMore,
      totalChanges: students.length + cards.length + vehicles.length + shares.length + visits.length,
      serverTime: new Date().toISOString(),
      policy,
      students,
      cards,
      vehicles,
      shares,
      visits,
    });
  })
);

/**
 * Batch upload of locally recorded ONLINE/OFFLINE entry & exit events (max 50).
 * - Ordered per vehicle by occurredAt ascending.
 * - Idempotent via eventId (same UUID returns cached server decision with idempotentReplay: true).
 * - Re-validates lock, card, student, share, and visit state against authoritative PostgreSQL.
 * - Commits valid events to gate_events + visits atomically.
 * - Never silently discards conflicting events; preserves them in offline_events for admin review.
 */
router.post(
  "/events",
  asyncHandler(async (req, res) => {
    const rawEvents = req.body?.events;
    if (!Array.isArray(rawEvents) || rawEvents.length > 50) {
      throw new AppError(400, "VALIDATION_ERROR", "events must be an array (max 50).");
    }

    // Preserve per-vehicle chronological ordering.
    const events = [...rawEvents].sort((a, b) => {
      const va = String(a?.vehicleId ?? "");
      const vb = String(b?.vehicleId ?? "");
      if (va !== vb) return va.localeCompare(vb);
      const ta = new Date(a?.occurredAt ?? 0).getTime() || 0;
      const tb = new Date(b?.occurredAt ?? 0).getTime() || 0;
      return ta - tb;
    });

    const pool = getPool();
    const policy = await getCampusSyncPolicy(pool, req.auth.campusId);
    const results = [];
    let anyCommitted = false;

    for (const item of events) {
      const eventId = item?.eventId;
      const direction = item?.direction ?? item?.type;
      const {
        gateId,
        deviceId,
        vehicleId,
        studentId,
        cardId,
        mode = "OFFLINE",
        authDataVersion = 0,
        occurredAt,
      } = item ?? {};

      if (
        !isUuid(eventId) ||
        (direction !== "ENTRY" && direction !== "EXIT") ||
        !isUuid(gateId) ||
        !isUuid(deviceId) ||
        !isUuid(vehicleId) ||
        (studentId && !isUuid(studentId)) ||
        (cardId && !isUuid(cardId))
      ) {
        results.push({
          eventId: eventId ?? null,
          status: "FAILED",
          reasonCode: "VALIDATION_ERROR",
        });
        continue;
      }

      const eventMode = mode === "ONLINE" ? "ONLINE" : "OFFLINE";
      const occurredDate = parseIsoDate(occurredAt) ?? new Date();
      const reqHash = computeRequestHash({
        eventId,
        direction,
        vehicleId,
        gateId,
        deviceId,
        mode: eventMode,
      });

      const client = await pool.connect();
      try {
        await client.query("BEGIN");

        // 1. Idempotency check across BOTH gate_events and offline_events.
        const existingGate = await client.query(
          `SELECT outcome, reason_code, visit_id FROM gate_events WHERE campus_id = $1 AND event_key = $2`,
          [req.auth.campusId, eventId]
        );
        if (existingGate.rowCount > 0) {
          await client.query("COMMIT");
          results.push({
            eventId,
            status: "SYNCED",
            serverDecision: existingGate.rows[0].outcome,
            reasonCode: existingGate.rows[0].reason_code,
            visitId: existingGate.rows[0].visit_id,
            idempotentReplay: true,
          });
          continue;
        }
        const existingOffline = await client.query(
          `SELECT reconciliation_status, reason FROM offline_events WHERE campus_id = $1 AND event_key = $2`,
          [req.auth.campusId, eventId]
        );
        if (existingOffline.rowCount > 0) {
          const rs = existingOffline.rows[0].reconciliation_status;
          await client.query("COMMIT");
          results.push({
            eventId,
            status: rs === "ACCEPTED" ? "SYNCED" : "CONFLICT",
            reasonCode: existingOffline.rows[0].reason,
            idempotentReplay: true,
          });
          continue;
        }

        // 2. Authenticate gatekeeper assignment & device.
        const gateCheck = await assertGateAndDevice(client, {
          campusId: req.auth.campusId,
          accountId: req.auth.accountId,
          gateId,
          deviceId,
        });
        if (!gateCheck.ok) {
          await client.query("ROLLBACK");
          results.push({ eventId, status: "FAILED", reasonCode: gateCheck.reasonCode });
          continue;
        }

        // Helper to preserve conflicting activity in offline_events for admin review (never discard!)
        const recordConflict = async (reasonCode, localOutcome = "PROVISIONAL_ENTRY") => {
          await client.query(
            `INSERT INTO offline_events
               (campus_id, event_key, gate_id, device_id, actor_id, card_id, vehicle_id,
                student_id, direction, occurred_at, cache_revision, cache_generated_at,
                local_outcome, reconciliation_status, reason, mode, auth_data_version)
             VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, 'CONFLICT', $14, $15, $16)`,
            [
              req.auth.campusId,
              eventId,
              gateId,
              deviceId,
              req.auth.accountId,
              cardId ?? null,
              vehicleId,
              studentId ?? null,
              direction,
              occurredDate.toISOString(),
              `v${Number(authDataVersion) || 0}`,
              occurredDate.toISOString(),
              localOutcome,
              reasonCode,
              eventMode,
              Number(authDataVersion) || 0,
            ]
          );
          await writeAudit(client, {
            campusId: req.auth.campusId,
            actorAccountId: req.auth.accountId,
            action: `SYNC_${direction}_CONFLICT`,
            entityType: "offline_event",
            entityId: eventId,
            requestId: req.requestId,
            safeMetadata: { vehicleId, gateId, deviceId, reasonCode, mode: eventMode },
          });
          await client.query("COMMIT");
          results.push({ eventId, status: "CONFLICT", reasonCode });
        };

        // 3. Policy gate for offline exit (safe default: admin must explicitly enable).
        if (eventMode === "OFFLINE" && direction === "EXIT" && !policy.offlineExitEnabled) {
          await recordConflict("OFFLINE_APPROVAL_REQUIRED", "MANUAL_EXCEPTION");
          continue;
        }
        if (eventMode === "OFFLINE" && direction === "ENTRY" && !policy.offlineEntryEnabled) {
          await recordConflict("OFFLINE_ENTRY_DISABLED", "PROVISIONAL_ENTRY");
          continue;
        }

        // 4. Lock vehicle row and re-verify authoritative state.
        const vRes = await client.query(
          `SELECT id, owner_student_id, status, exit_locked, lock_version
           FROM vehicles WHERE id = $1 AND campus_id = $2 FOR UPDATE`,
          [vehicleId, req.auth.campusId]
        );
        const vehicle = vRes.rows[0];
        if (!vehicle || vehicle.status !== "ACTIVE") {
          await recordConflict("VEHICLE_NOT_ACTIVE");
          continue;
        }

        if (direction === "EXIT" && vehicle.exit_locked) {
          await recordConflict("VEHICLE_LOCKED");
          continue;
        }

        // 5. Re-verify card, student, and ownership/share eligibility.
        let resolvedStudentId = studentId ?? null;
        if (cardId) {
          const cRes = await client.query(
            `SELECT c.id, c.status AS card_status, s.id AS student_id, s.status AS student_status
             FROM rfid_cards c
             JOIN students s ON s.id = c.student_id
             WHERE c.id = $1 AND c.campus_id = $2`,
            [cardId, req.auth.campusId]
          );
          const cs = cRes.rows[0];
          if (!cs) {
            await recordConflict("CARD_UNKNOWN");
            continue;
          }
          if (cs.card_status !== "ACTIVE") {
            await recordConflict("CARD_REVOKED");
            continue;
          }
          if (cs.student_status !== "ACTIVE") {
            await recordConflict("STUDENT_NOT_ACTIVE");
            continue;
          }
          resolvedStudentId = cs.student_id;
        } else {
          await recordConflict("CARD_UNKNOWN");
          continue;
        }

        let hasAccess = vehicle.owner_student_id === resolvedStudentId;
        if (!hasAccess) {
          const shRes = await client.query(
            `SELECT starts_at, ends_at, revoked_at FROM vehicle_shares
             WHERE vehicle_id = $1 AND recipient_student_id = $2 AND campus_id = $3`,
            [vehicleId, resolvedStudentId, req.auth.campusId]
          );
          const sh = shRes.rows[0];
          const refTime = occurredDate.getTime();
          if (
            sh &&
            sh.revoked_at === null &&
            new Date(sh.starts_at).getTime() <= refTime &&
            (sh.ends_at === null || new Date(sh.ends_at).getTime() > refTime)
          ) {
            hasAccess = true;
          } else {
            await recordConflict(sh ? "SHARE_EXPIRED" : "NO_ACCESS");
            continue;
          }
        }

        // 6. Commit visit atomically.
        const openRes = await client.query(
          `SELECT id FROM visits WHERE vehicle_id = $1 AND state = 'OPEN' FOR UPDATE`,
          [vehicleId]
        );
        const openVisit = openRes.rows[0];

        if (direction === "ENTRY") {
          if (openVisit) {
            await recordConflict("ALREADY_INSIDE");
            continue;
          }
          const evIns = await client.query(
            `INSERT INTO gate_events
               (campus_id, event_key, actor_account_id, gate_id, device_id, card_id, vehicle_id,
                type, source, client_time, outcome, reason_code, request_hash)
             VALUES ($1, $2, $3, $4, $5, $6, $7, 'ENTRY', $8, $9, 'AUTHORIZED', 'OK', $10)
             RETURNING id`,
            [
              req.auth.campusId,
              eventId,
              req.auth.accountId,
              gateId,
              deviceId,
              cardId,
              vehicleId,
              eventMode,
              occurredDate.toISOString(),
              reqHash,
            ]
          );
          const viIns = await client.query(
            `INSERT INTO visits
               (campus_id, vehicle_id, entry_student_id, entry_gate_id, entry_event_id, entered_at, state)
             VALUES ($1, $2, $3, $4, $5, $6, 'OPEN')
             RETURNING id`,
            [req.auth.campusId, vehicleId, resolvedStudentId, gateId, evIns.rows[0].id, occurredDate.toISOString()]
          );
          const visitId = viIns.rows[0].id;
          await client.query(`UPDATE gate_events SET visit_id = $1 WHERE id = $2`, [visitId, evIns.rows[0].id]);
          await writeAudit(client, {
            campusId: req.auth.campusId,
            actorAccountId: req.auth.accountId,
            action: `SYNC_ENTRY_AUTHORIZED`,
            entityType: "visit",
            entityId: visitId,
            requestId: req.requestId,
            safeMetadata: { eventId, vehicleId, gateId, deviceId, mode: eventMode },
          });
          await client.query("COMMIT");
          anyCommitted = true;
          results.push({ eventId, status: "SYNCED", serverDecision: "AUTHORIZED", reasonCode: "OK", visitId });
        } else {
          if (!openVisit) {
            await recordConflict("NO_ACTIVE_VISIT");
            continue;
          }
          const evIns = await client.query(
            `INSERT INTO gate_events
               (campus_id, event_key, actor_account_id, gate_id, device_id, card_id, vehicle_id, visit_id,
                type, source, client_time, outcome, reason_code, request_hash)
             VALUES ($1, $2, $3, $4, $5, $6, $7, $8, 'EXIT', $9, $10, 'AUTHORIZED', 'OK', $11)
             RETURNING id`,
            [
              req.auth.campusId,
              eventId,
              req.auth.accountId,
              gateId,
              deviceId,
              cardId,
              vehicleId,
              openVisit.id,
              eventMode,
              occurredDate.toISOString(),
              reqHash,
            ]
          );
          await client.query(
            `UPDATE visits
             SET state = 'CLOSED', exit_student_id = $1, exit_gate_id = $2, exit_event_id = $3,
                 exited_at = GREATEST($4::timestamptz, entered_at)
             WHERE id = $5`,
            [resolvedStudentId, gateId, evIns.rows[0].id, occurredDate.toISOString(), openVisit.id]
          );
          await writeAudit(client, {
            campusId: req.auth.campusId,
            actorAccountId: req.auth.accountId,
            action: `SYNC_EXIT_AUTHORIZED`,
            entityType: "visit",
            entityId: openVisit.id,
            requestId: req.requestId,
            safeMetadata: { eventId, vehicleId, gateId, deviceId, mode: eventMode },
          });
          await client.query("COMMIT");
          anyCommitted = true;
          results.push({ eventId, status: "SYNCED", serverDecision: "AUTHORIZED", reasonCode: "OK", visitId: openVisit.id });
        }
      } catch (err) {
        await client.query("ROLLBACK").catch(() => {});
        results.push({ eventId, status: "FAILED", reasonCode: "SERVICE_UNAVAILABLE" });
      } finally {
        client.release();
      }
    }

    const updatedCursor = await currentSeqCursor(pool);
    if (anyCommitted) {
      syncHub.notifyCampus(req.auth.campusId, "VISIT_CHANGED", updatedCursor);
    }

    return sendData(res, {
      results,
      updatedCursor,
      serverTime: new Date().toISOString(),
    });
  })
);

export { router as syncRouter };
