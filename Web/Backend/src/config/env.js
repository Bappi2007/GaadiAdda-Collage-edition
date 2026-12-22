import crypto from "node:crypto";

const isProd = process.env.NODE_ENV === "production";

function secretOrDevDefault(name, devFallback) {
  const val = process.env[name];
  if (val && val.length >= 16) return val;
  if (isProd) {
    throw new Error(`Missing or weak required secret env var: ${name}`);
  }
  return devFallback;
}

export const env = {
  isProd,
  port: Number.parseInt(process.env.PORT ?? "3000", 10),
  accessTokenSecret: secretOrDevDefault(
    "JWT_ACCESS_SECRET",
    crypto.createHash("sha256").update("gaadiadda-dev-access-secret-v1").digest("hex")
  ),
  uidHmacSecret: secretOrDevDefault(
    "UID_HMAC_SECRET",
    crypto.createHash("sha256").update("gaadiadda-dev-uid-hmac-secret-v1").digest("hex")
  ),
  uidKeyVersion: Number.parseInt(process.env.UID_KEY_VERSION ?? "1", 10),
  cardRefSecret: secretOrDevDefault(
    "CARD_REF_SECRET",
    crypto.createHash("sha256").update("gaadiadda-dev-card-ref-secret-v1").digest("hex")
  ),
  accessTokenTtlSeconds: Number.parseInt(process.env.ACCESS_TOKEN_TTL_SECONDS ?? "900", 10),
  refreshTokenTtlDays: Number.parseInt(process.env.REFRESH_TOKEN_TTL_DAYS ?? "14", 10),
  cardRefTtlSeconds: Number.parseInt(process.env.CARD_REF_TTL_SECONDS ?? "120", 10),
  offlineCacheTtlSeconds: Number.parseInt(process.env.OFFLINE_CACHE_TTL_SECONDS ?? "900", 10),
  syncIntervalSeconds: Number.parseInt(process.env.SYNC_INTERVAL_SECONDS ?? "15", 10),
  offlineEntryEnabled: process.env.OFFLINE_ENTRY_ENABLED !== "false",
  offlineEntryMaxAgeSeconds: Number.parseInt(process.env.OFFLINE_ENTRY_MAX_AGE_SECONDS ?? "900", 10),
  // Safe Option D default: disabled until campus administrator enables it explicitly.
  offlineExitEnabled: process.env.OFFLINE_EXIT_ENABLED === "true",
  offlineExitMaxAgeSeconds: Number.parseInt(process.env.OFFLINE_EXIT_MAX_AGE_SECONDS ?? "300", 10),
  // Option D safety gate: disabled by default until college approves procedure.
  offlineExceptionsEnabled: process.env.OFFLINE_EXCEPTIONS_ENABLED === "true",
  allowedOrigins: (process.env.CORS_ORIGINS ?? "http://localhost:5173,http://localhost:5174")
    .split(",")
    .map((o) => o.trim())
    .filter(Boolean),
  defaultCampusId: process.env.DEFAULT_CAMPUS_ID ?? "10000000-0000-4000-8000-000000000001",
};
