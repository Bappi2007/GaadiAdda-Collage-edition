import { isUuid, parseLimit } from "./normalize.js";

/**
 * Fetches the unified campus Entry / Exit Log (student/faculty RFID gate_events
 * including AUTHORIZED & DENIED attempts + manual OCR visitor_entries ENTRY/EXIT).
 * Never exposes raw RFID UIDs, tokens, or secrets.
 */
export async function fetchGateEventHistory(pool, { campusId, limit, direction, outcome, gateId }) {
  const safeLimit = parseLimit(limit, 100);
  const params = [campusId, safeLimit];
  const clauses = ["ge.campus_id = $1"];

  if (direction === "ENTRY" || direction === "EXIT") {
    params.push(direction);
    clauses.push(`ge.type = $${params.length}`);
  }
  if (["AUTHORIZED", "DENIED", "PROVISIONAL_ENTRY", "MANUAL_EXCEPTION"].includes(outcome)) {
    params.push(outcome);
    clauses.push(`ge.outcome = $${params.length}`);
  }
  const hasGateFilter = typeof gateId === "string" && isUuid(gateId);
  if (hasGateFilter) {
    params.push(gateId);
    clauses.push(`ge.gate_id = $${params.length}`);
  }

  const visParams = [campusId, safeLimit];
  const visGateIdx = hasGateFilter ? (visParams.push(gateId), visParams.length) : null;
  const includeVisitors = !outcome || outcome === "AUTHORIZED";

  const [result, visitorRes] = await Promise.all([
    pool.query(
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
    ),
    includeVisitors
      ? pool.query(
          `SELECT ve.id, ve.entry_event_key, ve.exit_event_key,
                  ve.plate_display, ve.visitor_name, ve.state, ve.source,
                  ve.entered_at, ve.exited_at,
                  eg.id AS entry_gate_id, eg.name AS entry_gate_name,
                  ea.login AS entry_operator_login,
                  xg.id AS exit_gate_id, xg.name AS exit_gate_name,
                  xa.login AS exit_operator_login
           FROM visitor_entries ve
           JOIN gates eg ON eg.id = ve.entry_gate_id
           JOIN accounts ea ON ea.id = ve.entry_actor_id
           LEFT JOIN gates xg ON xg.id = ve.exit_gate_id
           LEFT JOIN accounts xa ON xa.id = ve.exit_actor_id
           WHERE ve.campus_id = $1
             ${visGateIdx ? `AND (ve.entry_gate_id = $${visGateIdx} OR ve.exit_gate_id = $${visGateIdx})` : ""}
           ORDER BY COALESCE(ve.exited_at, ve.entered_at) DESC
           LIMIT $2`,
          visParams
        )
      : Promise.resolve({ rows: [] }),
  ]);

  const rfidItems = result.rows.map((r) => ({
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
  }));

  const visitorItems = [];
  const gateFilterId = visGateIdx ? gateId : null;
  for (const v of visitorRes.rows) {
    if ((!direction || direction === "ENTRY") && (!gateFilterId || v.entry_gate_id === gateFilterId)) {
      visitorItems.push({
        id: `${v.id}-entry`,
        eventKey: v.entry_event_key,
        direction: "ENTRY",
        source: v.source === "OFFLINE" ? "OFFLINE_VISITOR" : "VISITOR_OCR",
        clientTime: v.entered_at,
        receivedAt: v.entered_at,
        outcome: "AUTHORIZED",
        reasonCode: "VISITOR_MANUAL",
        gateId: v.entry_gate_id,
        gateName: v.entry_gate_name,
        operatorLogin: v.entry_operator_login,
        vehicleId: null,
        plateDisplay: v.plate_display,
        vehicleType: "VISITOR",
        exitLocked: false,
        lockVersion: null,
        ownerStudentNumber: "VISITOR",
        ownerFullName: v.visitor_name,
        driverStudentNumber: "VISITOR",
        driverFullName: v.visitor_name,
        driverDepartment: "Visitor / Non-Student",
        driverBranch: "VISITOR",
        visitId: v.id,
        visitState: v.state,
        visitEnteredAt: v.entered_at,
        visitExitedAt: v.exited_at,
      });
    }
    if (v.exited_at && (!direction || direction === "EXIT") && (!gateFilterId || v.exit_gate_id === gateFilterId)) {
      visitorItems.push({
        id: `${v.id}-exit`,
        eventKey: v.exit_event_key,
        direction: "EXIT",
        source: v.source === "OFFLINE" ? "OFFLINE_VISITOR" : "VISITOR_OCR",
        clientTime: v.exited_at,
        receivedAt: v.exited_at,
        outcome: "AUTHORIZED",
        reasonCode: "VISITOR_MANUAL",
        gateId: v.exit_gate_id,
        gateName: v.exit_gate_name,
        operatorLogin: v.exit_operator_login,
        vehicleId: null,
        plateDisplay: v.plate_display,
        vehicleType: "VISITOR",
        exitLocked: false,
        lockVersion: null,
        ownerStudentNumber: "VISITOR",
        ownerFullName: v.visitor_name,
        driverStudentNumber: "VISITOR",
        driverFullName: v.visitor_name,
        driverDepartment: "Visitor / Non-Student",
        driverBranch: "VISITOR",
        visitId: v.id,
        visitState: v.state,
        visitEnteredAt: v.entered_at,
        visitExitedAt: v.exited_at,
      });
    }
  }

  return [...rfidItems, ...visitorItems]
    .sort((a, b) => new Date(b.receivedAt).getTime() - new Date(a.receivedAt).getTime())
    .slice(0, safeLimit);
}
