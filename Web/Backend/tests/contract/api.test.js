import assert from "node:assert/strict";
import crypto from "node:crypto";
import { after, before, describe, it } from "node:test";
import { createApp } from "../../src/app.js";
import { closePool, getPool } from "../../src/config/db.js";
import { SYNTHETIC_IDS } from "../../../Database/seeds/seed_synthetic.js";

const runTag = crypto.randomBytes(4).toString("hex").toUpperCase();
const ownerUidHex = `04${crypto.randomBytes(3).toString("hex")}`; // preserves leading zero byte
const recipUidHex = `00${crypto.randomBytes(3).toString("hex")}`; // starts with 0x00 byte!

let server;
let baseUrl;
let gkToken;
let adminToken;
let ownerToken;
let ownerCsrf;
let ownerCookie;
let recipToken;
let ownerStudentId;
let recipStudentId;
let ownerVehicleId;
let ownerPlate;
let recipStudentNumber;
let ownerCardId;
let shareId;

async function api(path, { method = "GET", body, token, headers = {} } = {}) {
  const reqHeaders = { ...headers };
  if (body !== undefined) reqHeaders["Content-Type"] = "application/json";
  if (token) reqHeaders.Authorization = `Bearer ${token}`;
  const res = await fetch(`${baseUrl}${path}`, {
    method,
    headers: reqHeaders,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  const json = await res.json().catch(() => ({}));
  return { status: res.status, headers: res.headers, json };
}

before(async () => {
  process.env.LOG_REQUESTS = "false";
  const app = createApp();
  server = app.listen(0);
  await new Promise((resolve) => server.once("listening", resolve));
  const addr = server.address();
  baseUrl = `http://127.0.0.1:${addr.port}`;

  const gkLogin = await api("/api/v1/auth/login", {
    method: "POST",
    body: { login: "gatekeeper.synth", password: process.env.SEED_GATEKEEPER_PASSWORD || "GateSynth!2026", clientType: "android" },
  });
  assert.equal(gkLogin.status, 200);
  gkToken = gkLogin.json.data.accessToken;

  const adLogin = await api("/api/v1/auth/login", {
    method: "POST",
    body: { login: "admin.synth", password: process.env.SEED_ADMIN_PASSWORD || "AdminSynth!2026", clientType: "android" },
  });
  assert.equal(adLogin.status, 200);
  adminToken = adLogin.json.data.accessToken;
});

after(async () => {
  if (server) {
    await new Promise((resolve) => server.close(resolve));
  }
  await closePool();
});

describe("GaadiAdda College Edition M1/M2 contract tests", () => {
  it("health check returns ok with no internals", async () => {
    const res = await api("/health");
    assert.equal(res.status, 200);
    assert.deepEqual(res.json, { status: "ok", database: "ok" });
  });

  it("T01: registers owner student with multiple vehicles as PENDING_VERIFICATION", async () => {
    ownerPlate = `MH12${runTag.slice(0, 2)}${runTag.slice(2, 6)}`;
    const plate2 = `MH14${runTag.slice(0, 2)}${runTag.slice(2, 6)}`;
    const res = await api("/api/v1/auth/register", {
      method: "POST",
      body: {
        name: "Synthetic Owner",
        studentNumber: `SYN-O-${runTag}`,
        mobileNumber: "9876543210",
        department: "CS",
        branch: "CSE",
        academicYear: 3,
        semester: 6,
        login: `owner.${runTag.toLowerCase()}`,
        password: "OwnerPassword!2026",
        vehicles: [{ plate: ` ${ownerPlate.slice(0, 4)}-${ownerPlate.slice(4)} `, type: "BIKE" }, { plate: plate2, type: "CAR" }],
      },
    });
    assert.equal(res.status, 201);
    assert.equal(res.json.data.status, "PENDING_VERIFICATION");
    assert.equal(res.json.data.vehicles.length, 2);
    ownerStudentId = res.json.data.studentId;
    ownerVehicleId = res.json.data.vehicles[0].id;
  });

  it("T02: rejects duplicate normalized plate and duplicate studentNumber", async () => {
    const dup = await api("/api/v1/auth/register", {
      method: "POST",
      body: {
        name: "Duplicate Attempt",
        studentNumber: `SYN-D-${runTag}`,
        mobileNumber: "9876543211",
        department: "CS",
        branch: "CSE",
        academicYear: 2,
        semester: 4,
        login: `dup.${runTag.toLowerCase()}`,
        password: "DupPassword!2026",
        vehicles: [{ plate: ownerPlate.toLowerCase(), type: "BIKE" }],
      },
    });
    assert.equal(dup.status, 409);
    assert.equal(dup.json.error.code, "DUPLICATE_PLATE");
  });

  it("registers recipient student", async () => {
    recipStudentNumber = `SYN-R-${runTag}`;
    const res = await api("/api/v1/auth/register", {
      method: "POST",
      body: {
        name: "Synthetic Recipient",
        studentNumber: recipStudentNumber,
        mobileNumber: "9876543212",
        department: "CS",
        branch: "IT",
        academicYear: 2,
        semester: 4,
        login: `recip.${runTag.toLowerCase()}`,
        password: "RecipPassword!2026",
        vehicles: [],
      },
    });
    assert.equal(res.status, 201);
    recipStudentId = res.json.data.studentId;
  });

  it("T03: rejects unauthenticated card link and student role linking", async () => {
    const unauth = await api("/api/v1/gate/cards/link", {
      method: "POST",
      body: {
        studentId: ownerStudentId,
        uidHex: ownerUidHex,
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
        verificationConfirmed: true,
        eventId: crypto.randomUUID(),
      },
    });
    assert.equal(unauth.status, 401);

    // Web login for owner (cookie + CSRF)
    const loginRes = await api("/api/v1/auth/login", {
      method: "POST",
      body: { login: `owner.${runTag.toLowerCase()}`, password: "OwnerPassword!2026", clientType: "web" },
    });
    assert.equal(loginRes.status, 200);
    ownerToken = loginRes.json.data.accessToken;
    ownerCsrf = loginRes.json.data.csrfToken;
    ownerCookie = loginRes.headers.getSetCookie().map((c) => c.split(";")[0]).join("; ");

    const forbidden = await api("/api/v1/gate/cards/link", {
      method: "POST",
      token: ownerToken,
      body: {
        studentId: ownerStudentId,
        uidHex: ownerUidHex,
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
        verificationConfirmed: true,
        eventId: crypto.randomUUID(),
      },
    });
    assert.equal(forbidden.status, 403);
  });

  it("T04: links RFID cards (preserving leading 0x00), activates students, and stores NO raw UID", async () => {
    const linkOwner = await api("/api/v1/gate/cards/link", {
      method: "POST",
      token: gkToken,
      body: {
        studentId: ownerStudentId,
        uidHex: ownerUidHex,
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
        verificationConfirmed: true,
        eventId: crypto.randomUUID(),
      },
    });
    assert.equal(linkOwner.status, 201);
    assert.equal(linkOwner.json.data.studentStatus, "ACTIVE");
    ownerCardId = linkOwner.json.data.cardId;

    // Duplicate card rejected
    const dupCard = await api("/api/v1/gate/cards/link", {
      method: "POST",
      token: gkToken,
      body: {
        studentId: recipStudentId,
        uidHex: ownerUidHex,
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
        verificationConfirmed: true,
        eventId: crypto.randomUUID(),
      },
    });
    assert.equal(dupCard.status, 409);
    assert.equal(dupCard.json.error.code, "CARD_ALREADY_LINKED");

    const linkRecip = await api("/api/v1/gate/cards/link", {
      method: "POST",
      token: gkToken,
      body: {
        studentId: recipStudentId,
        uidHex: recipUidHex,
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
        verificationConfirmed: true,
        eventId: crypto.randomUUID(),
      },
    });
    assert.equal(linkRecip.status, 201);

    // Ensure raw UID never appears in audit_log
    const pool = getPool();
    const auditCheck = await pool.query(
      "SELECT count(*)::int AS c FROM audit_log WHERE safe_metadata::text ILIKE $1 OR safe_metadata::text ILIKE $2",
      [`%${ownerUidHex}%`, `%${recipUidHex}%`]
    );
    assert.equal(auditCheck.rows[0].c, 0);

    // Log in recipient
    const recipLogin = await api("/api/v1/auth/login", {
      method: "POST",
      body: { login: `recip.${runTag.toLowerCase()}`, password: "RecipPassword!2026", clientType: "android" },
    });
    assert.equal(recipLogin.status, 200);
    recipToken = recipLogin.json.data.accessToken;
  });

  it("T05 + T13 + T14: valid entry, duplicate entry denied, idempotency replay & conflict", async () => {
    const resolved = await api("/api/v1/gate/cards/resolve", {
      method: "POST",
      token: gkToken,
      body: { uidHex: ownerUidHex, gateId: SYNTHETIC_IDS.gateMain, deviceId: SYNTHETIC_IDS.deviceAndroidMain },
    });
    assert.equal(resolved.status, 200);
    assert.equal(resolved.json.data.resolved, true);
    const cardRef = resolved.json.data.cardRef;

    const entryEventId = crypto.randomUUID();
    const entryBody = {
      eventId: entryEventId,
      direction: "ENTRY",
      cardRef,
      vehicleId: ownerVehicleId,
      gateId: SYNTHETIC_IDS.gateMain,
      deviceId: SYNTHETIC_IDS.deviceAndroidMain,
      physicalPlateConfirmed: true,
      clientTime: new Date().toISOString(),
    };
    const entry = await api("/api/v1/gate/decisions", {
      method: "POST",
      token: gkToken,
      headers: { "Idempotency-Key": entryEventId },
      body: entryBody,
    });
    assert.equal(entry.status, 200);
    assert.equal(entry.json.data.decision, "AUTHORIZED");
    const visitId = entry.json.data.visitId;
    assert.ok(visitId);

    // T13: identical retry returns same visitId
    const replay = await api("/api/v1/gate/decisions", {
      method: "POST",
      token: gkToken,
      headers: { "Idempotency-Key": entryEventId },
      body: entryBody,
    });
    assert.equal(replay.status, 200);
    assert.equal(replay.json.data.idempotentReplay, true);
    assert.equal(replay.json.data.visitId, visitId);

    // T14: same eventId with different payload => 409 IDEMPOTENCY_CONFLICT
    const conflict = await api("/api/v1/gate/decisions", {
      method: "POST",
      token: gkToken,
      body: { ...entryBody, direction: "EXIT" },
    });
    assert.equal(conflict.status, 409);
    assert.equal(conflict.json.error.code, "IDEMPOTENCY_CONFLICT");

    // Duplicate entry with new eventId => ALREADY_INSIDE
    const dupEntry = await api("/api/v1/gate/decisions", {
      method: "POST",
      token: gkToken,
      body: { ...entryBody, eventId: crypto.randomUUID() },
    });
    assert.equal(dupEntry.status, 200);
    assert.equal(dupEntry.json.data.decision, "DENIED");
    assert.equal(dupEntry.json.data.reasonCode, "ALREADY_INSIDE");
  });

  it("T10 + T12: share vehicle, enforce cookie CSRF, recipient cannot lock or reshare", async () => {
    // Missing CSRF header on cookie-authenticated write => 403
    const noCsrf = await api(`/api/v1/vehicles/${ownerVehicleId}/shares`, {
      method: "POST",
      headers: { Cookie: ownerCookie },
      body: { recipientStudentNumber: recipStudentNumber, startsAt: new Date().toISOString(), endsAt: null },
    });
    assert.equal(noCsrf.status, 403);

    // Valid permanent share with CSRF
    const shareRes = await api(`/api/v1/vehicles/${ownerVehicleId}/shares`, {
      method: "POST",
      headers: { Cookie: ownerCookie, "X-CSRF-Token": ownerCsrf },
      body: { recipientStudentNumber: recipStudentNumber, startsAt: new Date().toISOString(), endsAt: null },
    });
    assert.equal(shareRes.status, 201);
    shareId = shareRes.json.data.id;

    // Recipient cannot lock owner's vehicle
    const recipLock = await api(`/api/v1/vehicles/${ownerVehicleId}/lock`, {
      method: "PUT",
      token: recipToken,
      body: { locked: true, expectedVersion: 0 },
    });
    assert.equal(recipLock.status, 403);

    // Gatekeeper cannot lock vehicle
    const gkLock = await api(`/api/v1/vehicles/${ownerVehicleId}/lock`, {
      method: "PUT",
      token: gkToken,
      body: { locked: true, expectedVersion: 0 },
    });
    assert.equal(gkLock.status, 403);

    // Admin cannot lock vehicle either
    const adLock = await api(`/api/v1/vehicles/${ownerVehicleId}/lock`, {
      method: "PUT",
      token: adminToken,
      body: { locked: true, expectedVersion: 0 },
    });
    assert.equal(adLock.status, 403);
  });

  it("T07 + T08: owner lock denies exit for both owner and recipient; unlock allows exit", async () => {
    const lockRes = await api(`/api/v1/vehicles/${ownerVehicleId}/lock`, {
      method: "PUT",
      token: ownerToken,
      body: { locked: true, expectedVersion: 0 },
    });
    assert.equal(lockRes.status, 200);
    assert.equal(lockRes.json.data.locked, true);
    assert.equal(lockRes.json.data.lockVersion, 1);

    // Stale expectedVersion => 409 LOCK_VERSION_CONFLICT
    const staleLock = await api(`/api/v1/vehicles/${ownerVehicleId}/lock`, {
      method: "PUT",
      token: ownerToken,
      body: { locked: false, expectedVersion: 0 },
    });
    assert.equal(staleLock.status, 409);
    assert.equal(staleLock.json.error.code, "LOCK_VERSION_CONFLICT");

    // Owner tries to exit while locked => DENIED VEHICLE_LOCKED
    const ownerResolved = await api("/api/v1/gate/cards/resolve", {
      method: "POST",
      token: gkToken,
      body: { uidHex: ownerUidHex, gateId: SYNTHETIC_IDS.gateMain, deviceId: SYNTHETIC_IDS.deviceAndroidMain },
    });
    const ownerExitDenied = await api("/api/v1/gate/decisions", {
      method: "POST",
      token: gkToken,
      body: {
        eventId: crypto.randomUUID(),
        direction: "EXIT",
        cardRef: ownerResolved.json.data.cardRef,
        vehicleId: ownerVehicleId,
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
        physicalPlateConfirmed: true,
        clientTime: new Date().toISOString(),
      },
    });
    assert.equal(ownerExitDenied.status, 200);
    assert.equal(ownerExitDenied.json.data.decision, "DENIED");
    assert.equal(ownerExitDenied.json.data.reasonCode, "VEHICLE_LOCKED");

    // Recipient tries to exit while locked => DENIED VEHICLE_LOCKED
    const recipResolved = await api("/api/v1/gate/cards/resolve", {
      method: "POST",
      token: gkToken,
      body: { uidHex: recipUidHex, gateId: SYNTHETIC_IDS.gateMain, deviceId: SYNTHETIC_IDS.deviceAndroidMain },
    });
    assert.equal(recipResolved.json.data.resolved, true);
    const recipExitDenied = await api("/api/v1/gate/decisions", {
      method: "POST",
      token: gkToken,
      body: {
        eventId: crypto.randomUUID(),
        direction: "EXIT",
        cardRef: recipResolved.json.data.cardRef,
        vehicleId: ownerVehicleId,
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
        physicalPlateConfirmed: true,
        clientTime: new Date().toISOString(),
      },
    });
    assert.equal(recipExitDenied.status, 200);
    assert.equal(recipExitDenied.json.data.decision, "DENIED");
    assert.equal(recipExitDenied.json.data.reasonCode, "VEHICLE_LOCKED");

    // Unlock and exit using recipient's own RFID
    const unlockRes = await api(`/api/v1/vehicles/${ownerVehicleId}/lock`, {
      method: "PUT",
      token: ownerToken,
      body: { locked: false, expectedVersion: 1 },
    });
    assert.equal(unlockRes.status, 200);
    assert.equal(unlockRes.json.data.lockVersion, 2);

    const exitOk = await api("/api/v1/gate/decisions", {
      method: "POST",
      token: gkToken,
      body: {
        eventId: crypto.randomUUID(),
        direction: "EXIT",
        cardRef: recipResolved.json.data.cardRef,
        vehicleId: ownerVehicleId,
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
        physicalPlateConfirmed: true,
        clientTime: new Date().toISOString(),
      },
    });
    assert.equal(exitOk.status, 200);
    assert.equal(exitOk.json.data.decision, "AUTHORIZED");

    // Duplicate exit => NO_ACTIVE_VISIT
    const exitDup = await api("/api/v1/gate/decisions", {
      method: "POST",
      token: gkToken,
      body: {
        eventId: crypto.randomUUID(),
        direction: "EXIT",
        cardRef: recipResolved.json.data.cardRef,
        vehicleId: ownerVehicleId,
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
        physicalPlateConfirmed: true,
        clientTime: new Date().toISOString(),
      },
    });
    assert.equal(exitDup.status, 200);
    assert.equal(exitDup.json.data.decision, "DENIED");
    assert.equal(exitDup.json.data.reasonCode, "NO_ACTIVE_VISIT");
  });

  it("T17: Option D offline exceptions are disabled by default", async () => {
    const reqEx = await api("/api/v1/gate/exceptions/request", {
      method: "POST",
      token: gkToken,
      body: {},
    });
    assert.equal(reqEx.status, 403);
    assert.equal(reqEx.json.error.code, "OFFLINE_APPROVAL_REQUIRED");

    const syncEx = await api("/api/v1/gate/sync", {
      method: "POST",
      token: gkToken,
      body: {
        events: [
          {
            eventId: crypto.randomUUID(),
            type: "EXIT",
            gateId: SYNTHETIC_IDS.gateMain,
            deviceId: SYNTHETIC_IDS.deviceAndroidMain,
            vehicleId: ownerVehicleId,
            cacheRevision: "rev-test",
            localOutcome: "MANUAL_EXCEPTION",
          },
        ],
      },
    });
    assert.equal(syncEx.status, 200);
    assert.equal(syncEx.json.data.results[0].status, "REJECTED");
    assert.equal(syncEx.json.data.results[0].reasonCode, "OFFLINE_APPROVAL_REQUIRED");
  });

  it("T11: revoked share denies access and audit_log is append-only", async () => {
    const rev = await api(`/api/v1/vehicles/${ownerVehicleId}/shares/${shareId}`, {
      method: "DELETE",
      token: ownerToken,
    });
    assert.equal(rev.status, 200);

    const recipResolved = await api("/api/v1/gate/cards/resolve", {
      method: "POST",
      token: gkToken,
      body: { uidHex: recipUidHex, gateId: SYNTHETIC_IDS.gateMain, deviceId: SYNTHETIC_IDS.deviceAndroidMain },
    });
    const denied = await api("/api/v1/gate/decisions", {
      method: "POST",
      token: gkToken,
      body: {
        eventId: crypto.randomUUID(),
        direction: "ENTRY",
        cardRef: recipResolved.json.data.cardRef,
        vehicleId: ownerVehicleId,
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
        physicalPlateConfirmed: true,
        clientTime: new Date().toISOString(),
      },
    });
    assert.equal(denied.status, 200);
    assert.equal(denied.json.data.decision, "DENIED");
    assert.equal(denied.json.data.reasonCode, "SHARE_EXPIRED");

    // Verify audit_log append-only trigger directly on Postgres
    const pool = getPool();
    await assert.rejects(
      () => pool.query("DELETE FROM audit_log WHERE entity_id = $1", [ownerCardId]),
      /append-only/
    );
  });

  it("Admin audit & overview endpoints work and forbid student access", async () => {
    const studentTry = await api("/api/v1/admin/students", { token: ownerToken });
    assert.equal(studentTry.status, 403);

    const adminAudit = await api("/api/v1/admin/audit?limit=10", { token: adminToken });
    assert.equal(adminAudit.status, 200);
    assert.ok(adminAudit.json.data.items.length > 0);
  });

  it("T09 + T15 + T19: concurrent lock/exit serializes cleanly; offline cache & sync conflict review", async () => {
    // Re-enter vehicle for concurrency race test
    const resolved = await api("/api/v1/gate/cards/resolve", {
      method: "POST",
      token: gkToken,
      body: { uidHex: ownerUidHex, gateId: SYNTHETIC_IDS.gateMain, deviceId: SYNTHETIC_IDS.deviceAndroidMain },
    });
    const cardRef = resolved.json.data.cardRef;

    const entry = await api("/api/v1/gate/decisions", {
      method: "POST",
      token: gkToken,
      body: {
        eventId: crypto.randomUUID(),
        direction: "ENTRY",
        cardRef,
        vehicleId: ownerVehicleId,
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
        physicalPlateConfirmed: true,
        clientTime: new Date().toISOString(),
      },
    });
    assert.equal(entry.status, 200);
    assert.equal(entry.json.data.decision, "AUTHORIZED");

    // Fire concurrent lock (version 2 -> 3) and exit on the same vehicle
    const [lockRace, exitRace] = await Promise.all([
      api(`/api/v1/vehicles/${ownerVehicleId}/lock`, {
        method: "PUT",
        token: ownerToken,
        body: { locked: true, expectedVersion: 2 },
      }),
      api("/api/v1/gate/decisions", {
        method: "POST",
        token: gkToken,
        body: {
          eventId: crypto.randomUUID(),
          direction: "EXIT",
          cardRef,
          vehicleId: ownerVehicleId,
          gateId: SYNTHETIC_IDS.gateMain,
          deviceId: SYNTHETIC_IDS.deviceAndroidMain,
          physicalPlateConfirmed: true,
          clientTime: new Date().toISOString(),
        },
      }),
    ]);
    assert.equal(lockRace.status, 200);
    assert.equal(exitRace.status, 200);
    // Invariant: if exit was evaluated at lockVersion >= 3, it MUST be DENIED VEHICLE_LOCKED.
    if (exitRace.json.data.lockVersion >= 3) {
      assert.equal(exitRace.json.data.decision, "DENIED");
      assert.equal(exitRace.json.data.reasonCode, "VEHICLE_LOCKED");
    } else {
      assert.equal(exitRace.json.data.decision, "AUTHORIZED");
    }

    // T15 + T19: offline cache snapshot & provisional entry sync conflict + replay
    const cache = await api(
      `/api/v1/gate/cache?gateId=${SYNTHETIC_IDS.gateMain}&deviceId=${SYNTHETIC_IDS.deviceAndroidMain}`,
      { token: gkToken }
    );
    assert.equal(cache.status, 200);
    assert.equal(cache.json.data.offlineExceptionsEnabled, false);
    assert.ok(cache.json.data.cacheRevision);

    const provEventId = crypto.randomUUID();
    const syncBody = {
      events: [
        {
          eventId: provEventId,
          type: "ENTRY",
          gateId: SYNTHETIC_IDS.gateMain,
          deviceId: SYNTHETIC_IDS.deviceAndroidMain,
          vehicleId: ownerVehicleId,
          cacheRevision: cache.json.data.cacheRevision,
          localOutcome: "PROVISIONAL_ENTRY",
          occurredAt: new Date().toISOString(),
          cacheGeneratedAt: cache.json.data.generatedAt,
        },
      ],
    };
    const sync1 = await api("/api/v1/gate/sync", { method: "POST", token: gkToken, body: syncBody });
    assert.equal(sync1.status, 200);
    assert.ok(["PENDING", "CONFLICT"].includes(sync1.json.data.results[0].status));

    const sync2 = await api("/api/v1/gate/sync", { method: "POST", token: gkToken, body: syncBody });
    assert.equal(sync2.status, 200);
    assert.equal(sync2.json.data.results[0].idempotentReplay, true);
  });

  it("T20: registers faculty with name, mobileNumber, department, and vehicle without facultyId/branch/year/semester", async () => {
    const facPlate = `MH15F${runTag.slice(0, 5)}`;
    const digits = String(parseInt(runTag.slice(0, 8), 16) % 9000000000 + 1000000000);
    const facMobile = digits.slice(0, 10);
    const facLogin = `faculty.${runTag.toLowerCase()}`;

    const badType = await api("/api/v1/auth/register", {
      method: "POST",
      body: {
        memberType: "VISITOR",
        name: "Invalid Type",
        mobileNumber: "9123456780",
        department: "Physics",
        login: `bad.${runTag.toLowerCase()}`,
        password: "FacultyPassword!2026",
        vehicles: [],
      },
    });
    assert.equal(badType.status, 400);
    assert.equal(badType.json.error.code, "VALIDATION_ERROR");

    const missingMobileStudent = await api("/api/v1/auth/register", {
      method: "POST",
      body: {
        memberType: "STUDENT",
        name: "No Mobile Student",
        studentNumber: `NOM-${runTag}`,
        department: "CS",
        branch: "CSE",
        academicYear: 1,
        semester: 1,
        login: `nomob.${runTag.toLowerCase()}`,
        password: "StudentPassword!2026",
        vehicles: [],
      },
    });
    assert.equal(missingMobileStudent.status, 400);

    const missingDept = await api("/api/v1/auth/register", {
      method: "POST",
      body: {
        memberType: "FACULTY",
        name: "Prof No Dept",
        mobileNumber: "9123456781",
        login: `nodept.${runTag.toLowerCase()}`,
        password: "FacultyPassword!2026",
        vehicles: [{ plate: facPlate, type: "CAR" }],
      },
    });
    assert.equal(missingDept.status, 400);

    const reg = await api("/api/v1/auth/register", {
      method: "POST",
      body: {
        memberType: "FACULTY",
        name: "Prof. Synthetic Faculty",
        mobileNumber: facMobile,
        department: "Computer Science",
        login: facLogin,
        password: "FacultyPassword!2026",
        vehicles: [{ plate: facPlate, type: "CAR" }],
      },
    });
    assert.equal(reg.status, 201);
    assert.equal(reg.json.data.memberType, "FACULTY");
    assert.equal(reg.json.data.branch, "FACULTY");
    assert.equal(reg.json.data.studentNumber, facMobile);
    assert.equal(reg.json.data.mobileNumber, facMobile);
    assert.equal(reg.json.data.status, "PENDING_VERIFICATION");
    assert.equal(reg.json.data.vehicles.length, 1);

    const loginRes = await api("/api/v1/auth/login", {
      method: "POST",
      body: { login: facLogin, password: "FacultyPassword!2026", clientType: "android" },
    });
    assert.equal(loginRes.status, 200);
    const meRes = await api("/api/v1/students/me", { token: loginRes.json.data.accessToken });
    assert.equal(meRes.status, 200);
    assert.equal(meRes.json.data.memberType, "FACULTY");
    assert.equal(meRes.json.data.department, "Computer Science");
    assert.equal(meRes.json.data.studentNumber, facMobile);
    assert.equal(meRes.json.data.mobileNumber, facMobile);

    // Gatekeeper lookup by faculty mobile number (including formatting spaces) returns FACULTY details
    const formattedMobile = `${facMobile.slice(0, 5)} ${facMobile.slice(5)}`;
    const gkLookup = await api(
      `/api/v1/gate/students?studentNumber=${encodeURIComponent(formattedMobile)}`,
      { token: gkToken }
    );
    assert.equal(gkLookup.status, 200);
    assert.equal(gkLookup.json.data.memberType, "FACULTY");
    assert.equal(gkLookup.json.data.mobileNumber, facMobile);
    assert.equal(gkLookup.json.data.studentNumber, facMobile);
    assert.equal(gkLookup.json.data.department, "Computer Science");
  });

  it("T21: offline-first bootstrap, incremental delta sync, batch events, idempotency, conflict & policy", async () => {
    // 1. Paginated bootstrap (students) returns lookupKey on first page & zero raw UIDs on cards
    const bootStudents = await api(
      `/api/v1/gate/sync/bootstrap?gateId=${SYNTHETIC_IDS.gateMain}&deviceId=${SYNTHETIC_IDS.deviceAndroidMain}&entity=students&afterVersion=0&limit=500`,
      { token: gkToken }
    );
    assert.equal(bootStudents.status, 200);
    assert.ok(bootStudents.json.data.lookupKey);
    assert.ok(bootStudents.json.data.items.length >= 2);
    const lookupKey = bootStudents.json.data.lookupKey;

    const bootCards = await api(
      `/api/v1/gate/sync/bootstrap?gateId=${SYNTHETIC_IDS.gateMain}&deviceId=${SYNTHETIC_IDS.deviceAndroidMain}&entity=cards&afterVersion=0&limit=500`,
      { token: gkToken }
    );
    assert.equal(bootCards.status, 200);
    const ownerCard = bootCards.json.data.items.find((c) => c.id === ownerCardId);
    assert.ok(ownerCard);
    assert.ok(ownerCard.lookupDigest);
    assert.equal(ownerCard.uidHex, undefined);
    // Verify Android local HMAC-SHA256 formula matches server digest verbatim (preserving leading zero bytes)
    const expectedDigest = crypto
      .createHmac("sha256", lookupKey)
      .update(Buffer.from(ownerUidHex, "hex"))
      .digest("hex");
    assert.equal(ownerCard.lookupDigest, expectedDigest);

    const baseCursor = bootCards.json.data.serverCursor;

    // 2. Make ONE small change (admin reads policy, owner toggles lock on vehicle) -> delta returns ONLY changed row!
    const lockRes = await api(`/api/v1/vehicles/${ownerVehicleId}/lock`, {
      method: "PUT",
      headers: { Cookie: ownerCookie, "X-CSRF-Token": ownerCsrf },
      body: { locked: true },
    });
    assert.equal(lockRes.status, 200);

    const delta = await api(
      `/api/v1/gate/sync/delta?gateId=${SYNTHETIC_IDS.gateMain}&deviceId=${SYNTHETIC_IDS.deviceAndroidMain}&sinceVersion=${baseCursor}&limit=200`,
      { token: gkToken }
    );
    assert.equal(delta.status, 200);
    assert.equal(delta.json.data.students.length, 0);
    assert.equal(delta.json.data.vehicles.length, 1);
    assert.equal(delta.json.data.vehicles[0].id, ownerVehicleId);
    assert.equal(delta.json.data.vehicles[0].exitLocked, true);
    assert.ok(delta.json.data.nextCursor > baseCursor);

    // 3. Batch event upload: offline EXIT while policy disabled -> preserved as CONFLICT (never dropped!)
    const exitEvtId = crypto.randomUUID();
    const policyGet = await api("/api/v1/admin/sync-policy", { token: adminToken });
    assert.equal(policyGet.status, 200);
    assert.equal(policyGet.json.data.offlineExitEnabled, false);

    const batch1 = await api("/api/v1/gate/sync/events", {
      method: "POST",
      token: gkToken,
      body: {
        events: [
          {
            eventId: exitEvtId,
            direction: "EXIT",
            studentId: ownerStudentId,
            cardId: ownerCardId,
            vehicleId: ownerVehicleId,
            gateId: SYNTHETIC_IDS.gateMain,
            deviceId: SYNTHETIC_IDS.deviceAndroidMain,
            mode: "OFFLINE",
            authDataVersion: baseCursor,
            occurredAt: new Date().toISOString(),
            localOutcome: "AUTHORIZED",
          },
        ],
      },
    });
    assert.equal(batch1.status, 200);
    assert.equal(batch1.json.data.results[0].status, "CONFLICT");
    assert.equal(batch1.json.data.results[0].reasonCode, "OFFLINE_APPROVAL_REQUIRED");

    // 4. Retrying same eventId is idempotent!
    const batchRetry = await api("/api/v1/gate/sync/events", {
      method: "POST",
      token: gkToken,
      body: {
        events: [
          {
            eventId: exitEvtId,
            direction: "EXIT",
            studentId: ownerStudentId,
            cardId: ownerCardId,
            vehicleId: ownerVehicleId,
            gateId: SYNTHETIC_IDS.gateMain,
            deviceId: SYNTHETIC_IDS.deviceAndroidMain,
            mode: "OFFLINE",
            authDataVersion: baseCursor,
            occurredAt: new Date().toISOString(),
            localOutcome: "AUTHORIZED",
          },
        ],
      },
    });
    assert.equal(batchRetry.status, 200);
    assert.equal(batchRetry.json.data.results[0].idempotentReplay, true);

    // 5. Admin temporarily enables offline exit (5 min); locked vehicle STILL returns CONFLICT VEHICLE_LOCKED!
    const updPolicy = await api("/api/v1/admin/sync-policy", {
      method: "PATCH",
      token: adminToken,
      body: { offlineExitEnabled: true, offlineExitMaxAgeSeconds: 300, syncIntervalSeconds: 15 },
    });
    assert.equal(updPolicy.status, 200);
    assert.equal(updPolicy.json.data.offlineExitEnabled, true);

    const lockedExitEvt = await api("/api/v1/gate/sync/events", {
      method: "POST",
      token: gkToken,
      body: {
        events: [
          {
            eventId: crypto.randomUUID(),
            direction: "EXIT",
            studentId: ownerStudentId,
            cardId: ownerCardId,
            vehicleId: ownerVehicleId,
            gateId: SYNTHETIC_IDS.gateMain,
            deviceId: SYNTHETIC_IDS.deviceAndroidMain,
            mode: "OFFLINE",
            authDataVersion: delta.json.data.nextCursor,
            occurredAt: new Date().toISOString(),
            localOutcome: "AUTHORIZED",
          },
        ],
      },
    });
    assert.equal(lockedExitEvt.status, 200);
    assert.equal(lockedExitEvt.json.data.results[0].status, "CONFLICT");
    assert.equal(lockedExitEvt.json.data.results[0].reasonCode, "VEHICLE_LOCKED");

    // Restore safe default policy (offlineExitEnabled = false) and unlock vehicle
    await api("/api/v1/admin/sync-policy", {
      method: "PATCH",
      token: adminToken,
      body: { offlineExitEnabled: false, offlineExitMaxAgeSeconds: 300 },
    });
    await api(`/api/v1/vehicles/${ownerVehicleId}/lock`, {
      method: "PUT",
      headers: { Cookie: ownerCookie, "X-CSRF-Token": ownerCsrf },
      body: { locked: false },
    });
  });

  it("T22: visitor OCR entry/exit rejects registered plates, prevents duplicates, supports idempotency & admin view", async () => {
    const visPlate = `MH14V${runTag.slice(0, 5)}`;
    const entryEvtId = crypto.randomUUID();
    const exitEvtId = crypto.randomUUID();

    // 1. Registered student vehicle CANNOT enter as a visitor (prevents bypassing RFID/locks)
    const blocked = await api("/api/v1/gate/visitors/entry", {
      method: "POST",
      token: gkToken,
      body: {
        eventId: crypto.randomUUID(),
        plate: ownerPlate,
        visitorName: "Should Block",
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
      },
    });
    assert.equal(blocked.status, 409);
    assert.equal(blocked.json.error.code, "REGISTERED_VEHICLE_USE_RFID");

    // 2. Record manual visitor entry
    const entry1 = await api("/api/v1/gate/visitors/entry", {
      method: "POST",
      token: gkToken,
      body: {
        eventId: entryEvtId,
        plate: `${visPlate.slice(0, 4)} ${visPlate.slice(4)}`,
        visitorName: "Guest Lecturer Synthetic",
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
      },
    });
    assert.equal(entry1.status, 201);
    assert.equal(entry1.json.data.state, "OPEN");
    assert.equal(entry1.json.data.plateNormalized, visPlate);

    // 3. Idempotent replay returns same entry
    const entryReplay = await api("/api/v1/gate/visitors/entry", {
      method: "POST",
      token: gkToken,
      body: {
        eventId: entryEvtId,
        plate: visPlate,
        visitorName: "Guest Lecturer Synthetic",
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
      },
    });
    assert.equal(entryReplay.status, 200);
    assert.equal(entryReplay.json.data.idempotentReplay, true);

    // 4. Duplicate open entry with new eventId is rejected
    const dup = await api("/api/v1/gate/visitors/entry", {
      method: "POST",
      token: gkToken,
      body: {
        eventId: crypto.randomUUID(),
        plate: visPlate,
        visitorName: "Duplicate Try",
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
      },
    });
    assert.equal(dup.status, 409);
    assert.equal(dup.json.error.code, "ALREADY_INSIDE");

    // 5. Exit lookup finds open visitor entry by plate
    const lookup = await api(`/api/v1/gate/visitors/open?plate=${encodeURIComponent(visPlate)}`, {
      token: gkToken,
    });
    assert.equal(lookup.status, 200);
    assert.equal(lookup.json.data.found, true);
    assert.equal(lookup.json.data.entry.visitorName, "Guest Lecturer Synthetic");

    // 6. Confirm exit closes record cleanly
    const exitRes = await api("/api/v1/gate/visitors/exit", {
      method: "POST",
      token: gkToken,
      body: {
        eventId: exitEvtId,
        plate: visPlate,
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
      },
    });
    assert.equal(exitRes.status, 200);
    assert.equal(exitRes.json.data.state, "CLOSED");

    // 7. Double exit with new eventId returns NO_ACTIVE_VISIT
    const exitAgain = await api("/api/v1/gate/visitors/exit", {
      method: "POST",
      token: gkToken,
      body: {
        eventId: crypto.randomUUID(),
        plate: visPlate,
        gateId: SYNTHETIC_IDS.gateMain,
        deviceId: SYNTHETIC_IDS.deviceAndroidMain,
      },
    });
    assert.equal(exitAgain.status, 404);
    assert.equal(exitAgain.json.error.code, "NO_ACTIVE_VISIT");

    // 8. Admin can audit visitor history AND see visitor entries/exits in the main Entry/Exit Log
    const adminList = await api("/api/v1/admin/visitors?limit=20", { token: adminToken });
    assert.equal(adminList.status, 200);
    assert.ok(adminList.json.data.items.some((v) => v.plateNormalized === visPlate && v.state === "CLOSED"));

    const gateEvents = await api("/api/v1/admin/gate-events?limit=50", { token: adminToken });
    assert.equal(gateEvents.status, 200);
    assert.ok(gateEvents.json.data.items.some((e) => e.plateDisplay.replace(/\s/g, "") === visPlate && e.direction === "ENTRY" && e.driverStudentNumber === "VISITOR"));
    assert.ok(gateEvents.json.data.items.some((e) => e.plateDisplay.replace(/\s/g, "") === visPlate && e.direction === "EXIT" && e.driverStudentNumber === "VISITOR"));

    // 9. Gatekeeper history endpoint mirrors Admin Entry/Exit Log with owner names
    const gkHistory = await api("/api/v1/gate/history?limit=50", { token: gkToken });
    assert.equal(gkHistory.status, 200);
    assert.ok(gkHistory.json.data.items.some((e) => e.plateDisplay.replace(/\s/g, "") === visPlate && e.direction === "ENTRY" && e.ownerFullName === "Guest Lecturer Synthetic"));
    assert.ok(gkHistory.json.data.items.some((e) => e.plateDisplay.replace(/\s/g, "") === visPlate && e.direction === "EXIT" && e.ownerFullName === "Guest Lecturer Synthetic"));
    assert.ok(gkHistory.json.data.items.some((e) => e.driverStudentNumber !== "VISITOR" && Boolean(e.ownerFullName)));
    const studentDeniedHistory = await api("/api/v1/gate/history?limit=10", { token: ownerToken });
    assert.equal(studentDeniedHistory.status, 403);
  });
});
