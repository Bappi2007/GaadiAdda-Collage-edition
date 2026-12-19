import crypto from "node:crypto";
import { env } from "../config/env.js";

function b64urlEncode(input) {
  return Buffer.from(input)
    .toString("base64")
    .replaceAll("+", "-")
    .replaceAll("/", "_")
    .replaceAll("=", "");
}

function b64urlDecode(input) {
  const padded = input.replaceAll("-", "+").replaceAll("_", "/");
  const padLen = (4 - (padded.length % 4)) % 4;
  return Buffer.from(padded + "=".repeat(padLen), "base64");
}

function timingSafeEqStr(a, b) {
  const bufA = Buffer.from(a);
  const bufB = Buffer.from(b);
  if (bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

export function hashPassword(password) {
  const salt = crypto.randomBytes(16).toString("hex");
  const derived = crypto.scryptSync(password, salt, 64).toString("hex");
  return `scrypt$${salt}$${derived}`;
}

export function verifyPassword(password, storedHash) {
  if (typeof storedHash !== "string") return false;
  const parts = storedHash.split("$");
  if (parts.length !== 3 || parts[0] !== "scrypt") return false;
  const [, salt, expectedHex] = parts;
  const derived = crypto.scryptSync(password, salt, 64);
  const expected = Buffer.from(expectedHex, "hex");
  if (derived.length !== expected.length) return false;
  return crypto.timingSafeEqual(derived, expected);
}

export function signAccessToken(payload) {
  const header = b64urlEncode(JSON.stringify({ alg: "HS256", typ: "JWT" }));
  const now = Math.floor(Date.now() / 1000);
  const body = b64urlEncode(
    JSON.stringify({
      ...payload,
      iss: "gaadiadda-college-api",
      iat: now,
      exp: now + env.accessTokenTtlSeconds,
    })
  );
  const sig = b64urlEncode(
    crypto.createHmac("sha256", env.accessTokenSecret).update(`${header}.${body}`).digest()
  );
  return `${header}.${body}.${sig}`;
}

export function verifyAccessToken(token) {
  if (typeof token !== "string") return null;
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  const [header, body, sig] = parts;
  const expectedSig = b64urlEncode(
    crypto.createHmac("sha256", env.accessTokenSecret).update(`${header}.${body}`).digest()
  );
  if (!timingSafeEqStr(sig, expectedSig)) return null;
  try {
    const parsed = JSON.parse(b64urlDecode(body).toString("utf8"));
    const now = Math.floor(Date.now() / 1000);
    if (parsed.iss !== "gaadiadda-college-api" || typeof parsed.exp !== "number" || parsed.exp <= now) {
      return null;
    }
    return parsed;
  } catch {
    return null;
  }
}

export function generateOpaqueToken() {
  return crypto.randomBytes(32).toString("hex");
}

export function hashOpaqueToken(token) {
  return crypto.createHash("sha256").update(token).digest("hex");
}

/**
 * Canonicalize RFID UID hex preserving exact bytes and leading zero bytes.
 */
export function canonicalizeUidHex(uidHex) {
  if (typeof uidHex !== "string") return null;
  const cleaned = uidHex.trim().replace(/[\s:-]/g, "").toLowerCase();
  if (cleaned.length < 2 || cleaned.length > 20 || cleaned.length % 2 !== 0) return null;
  if (!/^[0-9a-f]+$/.test(cleaned)) return null;
  return cleaned;
}

/**
 * Compute keyed HMAC digest of canonical UID bytes; never persist raw UID.
 */
export function digestUid(canonicalHex) {
  const rawBytes = Buffer.from(canonicalHex, "hex");
  return crypto
    .createHmac("sha256", env.uidHmacSecret)
    .update(rawBytes)
    .digest("hex");
}

/**
 * Create short-lived opaque cardRef scoped to gatekeeper account, gate, and device.
 */
export function createScopedCardRef({ cardId, campusId, actorAccountId, gateId, deviceId }) {
  const exp = Math.floor(Date.now() / 1000) + env.cardRefTtlSeconds;
  const body = b64urlEncode(
    JSON.stringify({ c: cardId, m: campusId, a: actorAccountId, g: gateId, d: deviceId, exp })
  );
  const sig = b64urlEncode(
    crypto.createHmac("sha256", env.cardRefSecret).update(body).digest()
  );
  return `cref_${body}.${sig}`;
}

export function verifyScopedCardRef(cardRef, { actorAccountId, gateId, deviceId, campusId }) {
  if (typeof cardRef !== "string" || !cardRef.startsWith("cref_")) return null;
  const raw = cardRef.slice(5);
  const parts = raw.split(".");
  if (parts.length !== 2) return null;
  const [body, sig] = parts;
  const expectedSig = b64urlEncode(
    crypto.createHmac("sha256", env.cardRefSecret).update(body).digest()
  );
  if (!timingSafeEqStr(sig, expectedSig)) return null;
  try {
    const parsed = JSON.parse(b64urlDecode(body).toString("utf8"));
    const now = Math.floor(Date.now() / 1000);
    if (typeof parsed.exp !== "number" || parsed.exp <= now) return null;
    if (
      parsed.a !== actorAccountId ||
      parsed.g !== gateId ||
      parsed.d !== deviceId ||
      parsed.m !== campusId
    ) {
      return null;
    }
    return { cardId: parsed.c };
  } catch {
    return null;
  }
}

export function computeRequestHash(obj) {
  const canonical = JSON.stringify(obj, Object.keys(obj).sort());
  return crypto.createHash("sha256").update(canonical).digest("hex");
}
