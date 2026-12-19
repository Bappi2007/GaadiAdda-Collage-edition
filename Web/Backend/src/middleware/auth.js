import { verifyAccessToken } from "../utils/crypto.js";
import { sendError } from "../utils/errors.js";

function parseCookies(header) {
  const out = {};
  if (typeof header !== "string") return out;
  for (const part of header.split(";")) {
    const idx = part.indexOf("=");
    if (idx <= 0) continue;
    const k = part.slice(0, idx).trim();
    const v = part.slice(idx + 1).trim();
    out[k] = decodeURIComponent(v);
  }
  return out;
}

const SAFE_METHODS = new Set(["GET", "HEAD", "OPTIONS"]);

export function requireAuth(req, res, next) {
  let token = null;
  let viaCookie = false;

  const authHeader = req.headers.authorization;
  if (typeof authHeader === "string" && authHeader.startsWith("Bearer ")) {
    token = authHeader.slice(7).trim();
  } else {
    const cookies = parseCookies(req.headers.cookie);
    if (cookies.ga_access) {
      token = cookies.ga_access;
      viaCookie = true;
    }
  }

  if (!token) {
    return sendError(res, 401, "AUTH_REQUIRED", "Authentication required.", req.requestId);
  }

  const payload = verifyAccessToken(token);
  if (!payload) {
    return sendError(res, 401, "AUTH_REQUIRED", "Invalid or expired session token.", req.requestId);
  }

  // Enforce CSRF double-submit header for cookie-authenticated state changes.
  if (viaCookie && !SAFE_METHODS.has(req.method)) {
    const cookies = parseCookies(req.headers.cookie);
    const csrfHeader = req.headers["x-csrf-token"];
    if (!cookies.ga_csrf || typeof csrfHeader !== "string" || csrfHeader !== cookies.ga_csrf) {
      return sendError(res, 403, "FORBIDDEN", "Invalid CSRF token.", req.requestId);
    }
  }

  req.auth = {
    accountId: payload.sub,
    campusId: payload.campusId,
    role: payload.role,
    login: payload.login,
    sessionId: payload.sid ?? null,
    viaCookie,
  };
  return next();
}

export function requireRole(...roles) {
  return (req, res, next) => {
    if (!req.auth || !roles.includes(req.auth.role)) {
      return sendError(res, 403, "FORBIDDEN", "Insufficient permissions.", req.requestId);
    }
    return next();
  };
}
