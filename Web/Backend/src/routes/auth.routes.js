import crypto from "node:crypto";
import express from "express";
import { getPool } from "../config/db.js";
import { env } from "../config/env.js";
import { requireAuth } from "../middleware/auth.js";
import { writeAudit } from "../utils/audit.js";
import {
  generateOpaqueToken,
  hashOpaqueToken,
  hashPassword,
  signAccessToken,
  verifyPassword,
} from "../utils/crypto.js";
import { AppError, asyncHandler, sendData } from "../utils/errors.js";
import {
  isValidNonEmptyString,
  normalizeMobileNumber,
  normalizePlate,
  normalizeStudentNumber,
} from "../utils/normalize.js";

const router = express.Router();

function setWebSessionCookies(res, accessToken, refreshToken) {
  const secure = env.isProd ? "; Secure" : "";
  const csrf = crypto.randomBytes(16).toString("hex");
  const refreshMaxAge = env.refreshTokenTtlDays * 86400;
  res.setHeader("Set-Cookie", [
    `ga_access=${encodeURIComponent(accessToken)}; Path=/; HttpOnly; SameSite=Lax; Max-Age=${env.accessTokenTtlSeconds}${secure}`,
    `ga_refresh=${encodeURIComponent(refreshToken)}; Path=/api/v1/auth; HttpOnly; SameSite=Lax; Max-Age=${refreshMaxAge}${secure}`,
    `ga_csrf=${encodeURIComponent(csrf)}; Path=/; SameSite=Lax; Max-Age=${refreshMaxAge}${secure}`,
  ]);
  return csrf;
}

function clearWebSessionCookies(res) {
  res.setHeader("Set-Cookie", [
    "ga_access=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0",
    "ga_refresh=; Path=/api/v1/auth; HttpOnly; SameSite=Lax; Max-Age=0",
    "ga_csrf=; Path=/; SameSite=Lax; Max-Age=0",
  ]);
}

function extractRefreshToken(req) {
  if (typeof req.body?.refreshToken === "string" && req.body.refreshToken.length > 0) {
    return req.body.refreshToken;
  }
  const cookieHeader = req.headers.cookie;
  if (typeof cookieHeader === "string") {
    for (const part of cookieHeader.split(";")) {
      const idx = part.indexOf("=");
      if (idx <= 0) continue;
      if (part.slice(0, idx).trim() === "ga_refresh") {
        return decodeURIComponent(part.slice(idx + 1).trim());
      }
    }
  }
  return null;
}

router.post(
  "/register",
  asyncHandler(async (req, res) => {
    const {
      memberType = "STUDENT",
      name,
      studentNumber,
      mobileNumber,
      department,
      branch,
      academicYear,
      semester,
      login,
      password,
      vehicles = [],
    } = req.body ?? {};

    const normMemberType = String(memberType ?? "STUDENT").trim().toUpperCase();
    if (normMemberType !== "STUDENT" && normMemberType !== "FACULTY") {
      throw new AppError(400, "VALIDATION_ERROR", "memberType must be STUDENT or FACULTY.");
    }
    const isFaculty = normMemberType === "FACULTY";

    if (
      !isValidNonEmptyString(name, 2, 120) ||
      !isValidNonEmptyString(department, 2, 100) ||
      !isValidNonEmptyString(login, 3, 80) ||
      !isValidNonEmptyString(password, 8, 128) ||
      (!isFaculty && !isValidNonEmptyString(branch, 2, 100))
    ) {
      throw new AppError(400, "VALIDATION_ERROR", "Missing or invalid registration fields.");
    }

    const normMobile = normalizeMobileNumber(mobileNumber);
    if (!normMobile) {
      throw new AppError(400, "VALIDATION_ERROR", "Valid mobileNumber (10-15 digits) is required.");
    }

    const normStudentNumber = isFaculty ? normMobile : normalizeStudentNumber(studentNumber);
    if (!normStudentNumber) {
      throw new AppError(400, "VALIDATION_ERROR", "Invalid studentNumber format.");
    }

    let finalBranch;
    let yearNum;
    let semNum;
    if (isFaculty) {
      finalBranch = "FACULTY";
      yearNum = 1;
      semNum = 1;
    } else {
      finalBranch = branch.trim();
      yearNum = Number.parseInt(String(academicYear), 10);
      semNum = Number.parseInt(String(semester), 10);
      if (Number.isNaN(yearNum) || yearNum < 1 || yearNum > 8 || Number.isNaN(semNum) || semNum < 1 || semNum > 16) {
        throw new AppError(400, "VALIDATION_ERROR", "Invalid academicYear or semester.");
      }
    }

    if (!Array.isArray(vehicles) || vehicles.length > 10) {
      throw new AppError(400, "VALIDATION_ERROR", "vehicles must be an array (max 10).");
    }

    const normalizedVehicles = [];
    const seenPlates = new Set();
    for (const v of vehicles) {
      const plateInput = typeof v === "string" ? v : v?.plate;
      const norm = normalizePlate(plateInput);
      if (!norm) {
        throw new AppError(400, "VALIDATION_ERROR", "Invalid vehicle plate format.");
      }
      if (seenPlates.has(norm.plateNormalized)) {
        throw new AppError(409, "DUPLICATE_PLATE", "Duplicate plate in registration request.");
      }
      seenPlates.add(norm.plateNormalized);
      normalizedVehicles.push({
        ...norm,
        type: typeof v === "object" && typeof v?.type === "string" ? v.type.trim().slice(0, 40) : null,
      });
    }

    const pool = getPool();
    const client = await pool.connect();
    try {
      await client.query("BEGIN");
      const accountRes = await client.query(
        `INSERT INTO accounts (campus_id, login, password_hash, role, status)
         VALUES ($1, $2, $3, 'STUDENT', 'PENDING_VERIFICATION')
         RETURNING id, campus_id, login, role, status, created_at`,
        [env.defaultCampusId, login.trim().toLowerCase(), hashPassword(password)]
      );
      const account = accountRes.rows[0];

      const studentRes = await client.query(
        `INSERT INTO students
           (campus_id, account_id, student_number, mobile_number, full_name, department, branch, academic_year, semester, status)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, 'PENDING_VERIFICATION')
         RETURNING id, student_number, mobile_number, full_name, department, branch, academic_year, semester, status`,
        [
          env.defaultCampusId,
          account.id,
          normStudentNumber,
          normMobile,
          name.trim(),
          department.trim(),
          finalBranch,
          yearNum,
          semNum,
        ]
      );
      const student = studentRes.rows[0];

      const createdVehicles = [];
      for (const v of normalizedVehicles) {
        const vRes = await client.query(
          `INSERT INTO vehicles (campus_id, owner_student_id, plate_display, plate_normalized, type, status)
           VALUES ($1, $2, $3, $4, $5, 'ACTIVE')
           RETURNING id, plate_display, plate_normalized, type, status, exit_locked, lock_version`,
          [env.defaultCampusId, student.id, v.plateDisplay, v.plateNormalized, v.type]
        );
        createdVehicles.push(vRes.rows[0]);
      }

      await writeAudit(client, {
        campusId: env.defaultCampusId,
        actorAccountId: account.id,
        action: isFaculty ? "FACULTY_REGISTERED" : "STUDENT_REGISTERED",
        entityType: "student",
        entityId: student.id,
        requestId: req.requestId,
        safeMetadata: { vehicleCount: createdVehicles.length, memberType: normMemberType },
      });

      await client.query("COMMIT");
      return sendData(
        res,
        {
          accountId: account.id,
          studentId: student.id,
          studentNumber: student.student_number,
          mobileNumber: student.mobile_number,
          memberType: normMemberType,
          branch: student.branch,
          status: student.status,
          vehicles: createdVehicles.map((v) => ({
            id: v.id,
            plateDisplay: v.plate_display,
            plateNormalized: v.plate_normalized,
            type: v.type,
            status: v.status,
            exitLocked: v.exit_locked,
            lockVersion: Number(v.lock_version),
          })),
        },
        201
      );
    } catch (err) {
      await client.query("ROLLBACK");
      if (err.code === "23505") {
        const detail = String(err.constraint ?? "");
        if (detail.includes("plate")) {
          throw new AppError(409, "DUPLICATE_PLATE", "A vehicle with this plate is already registered.");
        }
        throw new AppError(
          409,
          "VALIDATION_ERROR",
          isFaculty
            ? "Account login or mobile number is already registered."
            : "Account login or studentNumber already exists."
        );
      }
      throw err;
    } finally {
      client.release();
    }
  })
);

router.post(
  "/login",
  asyncHandler(async (req, res) => {
    const { login, password, clientType = "web" } = req.body ?? {};
    if (!isValidNonEmptyString(login, 1, 80) || !isValidNonEmptyString(password, 1, 128)) {
      throw new AppError(400, "VALIDATION_ERROR", "login and password are required.");
    }

    const pool = getPool();
    const accRes = await pool.query(
      `SELECT id, campus_id, login, password_hash, role, status
       FROM accounts
       WHERE campus_id = $1 AND login = $2`,
      [env.defaultCampusId, login.trim().toLowerCase()]
    );

    const account = accRes.rows[0];
    if (!account || !verifyPassword(password, account.password_hash)) {
      throw new AppError(401, "AUTH_REQUIRED", "Invalid login credentials.");
    }
    if (account.status === "SUSPENDED") {
      throw new AppError(403, "FORBIDDEN", "Account is suspended.");
    }

    const rawRefresh = generateOpaqueToken();
    const refreshDigest = hashOpaqueToken(rawRefresh);
    const expiresAt = new Date(Date.now() + env.refreshTokenTtlDays * 86400_000);

    const sessionRes = await pool.query(
      `INSERT INTO refresh_sessions (account_id, token_digest, expires_at)
       VALUES ($1, $2, $3)
       RETURNING id`,
      [account.id, refreshDigest, expiresAt.toISOString()]
    );

    const accessToken = signAccessToken({
      sub: account.id,
      campusId: account.campus_id,
      role: account.role,
      login: account.login,
      sid: sessionRes.rows[0].id,
    });

    await writeAudit(pool, {
      campusId: account.campus_id,
      actorAccountId: account.id,
      action: "AUTH_LOGIN",
      entityType: "account",
      entityId: account.id,
      requestId: req.requestId,
      safeMetadata: { role: account.role, clientType: clientType === "android" ? "android" : "web" },
    });

    const data = {
      accessToken,
      expiresIn: env.accessTokenTtlSeconds,
      user: {
        accountId: account.id,
        campusId: account.campus_id,
        login: account.login,
        role: account.role,
        status: account.status,
      },
    };

    if (clientType === "android") {
      data.refreshToken = rawRefresh;
    } else {
      data.csrfToken = setWebSessionCookies(res, accessToken, rawRefresh);
    }

    return sendData(res, data);
  })
);

router.post(
  "/refresh",
  asyncHandler(async (req, res) => {
    const rawRefresh = extractRefreshToken(req);
    if (!rawRefresh) {
      throw new AppError(401, "AUTH_REQUIRED", "Refresh token required.");
    }

    const digest = hashOpaqueToken(rawRefresh);
    const pool = getPool();
    const client = await pool.connect();
    try {
      await client.query("BEGIN");
      const sessRes = await client.query(
        `SELECT rs.id, rs.account_id, rs.expires_at, rs.revoked_at,
                a.campus_id, a.login, a.role, a.status
         FROM refresh_sessions rs
         JOIN accounts a ON a.id = rs.account_id
         WHERE rs.token_digest = $1
         FOR UPDATE`,
        [digest]
      );
      const sess = sessRes.rows[0];
      if (!sess || sess.revoked_at || new Date(sess.expires_at).getTime() <= Date.now()) {
        await client.query("ROLLBACK");
        throw new AppError(401, "AUTH_REQUIRED", "Refresh session expired or revoked.");
      }
      if (sess.status === "SUSPENDED") {
        await client.query("ROLLBACK");
        throw new AppError(403, "FORBIDDEN", "Account is suspended.");
      }

      // Rotate refresh token atomically.
      await client.query(
        "UPDATE refresh_sessions SET revoked_at = now() WHERE id = $1",
        [sess.id]
      );
      const newRefresh = generateOpaqueToken();
      const newExpiresAt = new Date(Date.now() + env.refreshTokenTtlDays * 86400_000);
      const newSessRes = await client.query(
        `INSERT INTO refresh_sessions (account_id, token_digest, expires_at)
         VALUES ($1, $2, $3)
         RETURNING id`,
        [sess.account_id, hashOpaqueToken(newRefresh), newExpiresAt.toISOString()]
      );

      const accessToken = signAccessToken({
        sub: sess.account_id,
        campusId: sess.campus_id,
        role: sess.role,
        login: sess.login,
        sid: newSessRes.rows[0].id,
      });

      await client.query("COMMIT");

      const data = { accessToken, expiresIn: env.accessTokenTtlSeconds };
      if (req.body?.refreshToken) {
        data.refreshToken = newRefresh;
      } else {
        data.csrfToken = setWebSessionCookies(res, accessToken, newRefresh);
      }
      return sendData(res, data);
    } catch (err) {
      await client.query("ROLLBACK").catch(() => {});
      throw err;
    } finally {
      client.release();
    }
  })
);

router.post(
  "/logout",
  asyncHandler(async (req, res) => {
    const rawRefresh = extractRefreshToken(req);
    const pool = getPool();
    if (rawRefresh) {
      await pool.query(
        "UPDATE refresh_sessions SET revoked_at = now() WHERE token_digest = $1 AND revoked_at IS NULL",
        [hashOpaqueToken(rawRefresh)]
      );
    }
    clearWebSessionCookies(res);
    return sendData(res, { loggedOut: true });
  })
);

export const meHandler = asyncHandler(async (req, res) => {
  const pool = getPool();
  const accRes = await pool.query(
    `SELECT id, campus_id, login, role, status, created_at
     FROM accounts
     WHERE id = $1 AND campus_id = $2`,
    [req.auth.accountId, req.auth.campusId]
  );
  const acc = accRes.rows[0];
  if (!acc) throw new AppError(404, "NOT_FOUND", "Account not found.");

  let student = null;
  if (acc.role === "STUDENT") {
    const sRes = await pool.query(
      `SELECT id, student_number, mobile_number, full_name, department, branch, academic_year, semester, status
       FROM students WHERE account_id = $1`,
      [acc.id]
    );
    student = sRes.rows[0] ?? null;
  }

  return sendData(res, {
    accountId: acc.id,
    campusId: acc.campus_id,
    login: acc.login,
    role: acc.role,
    status: acc.status,
    student: student
      ? {
          id: student.id,
          studentNumber: student.student_number,
          mobileNumber: student.mobile_number ?? null,
          fullName: student.full_name,
          department: student.department,
          branch: student.branch,
          memberType: student.branch === "FACULTY" ? "FACULTY" : "STUDENT",
          academicYear: student.academic_year,
          semester: student.semester,
          status: student.status,
        }
      : null,
  });
});

export { router as authRouter };
