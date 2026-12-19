const SENSITIVE_KEYS = new Set([
  "uid",
  "uidhex",
  "uid_hex",
  "uiddigest",
  "uid_digest",
  "password",
  "passwordhash",
  "password_hash",
  "token",
  "accesstoken",
  "refreshtoken",
  "authorization",
  "cookie",
  "csrf",
]);

export function sanitizeMetadata(meta) {
  if (!meta || typeof meta !== "object" || Array.isArray(meta)) return {};
  const clean = {};
  for (const [k, v] of Object.entries(meta)) {
    if (SENSITIVE_KEYS.has(k.toLowerCase())) continue;
    clean[k] = v;
  }
  return clean;
}

export async function writeAudit(
  db,
  { campusId, actorAccountId = null, action, entityType, entityId = null, requestId, safeMetadata = {} }
) {
  await db.query(
    `INSERT INTO audit_log
       (campus_id, actor_account_id, action, entity_type, entity_id, request_id, safe_metadata)
     VALUES ($1, $2, $3, $4, $5, $6, $7::jsonb)`,
    [
      campusId,
      actorAccountId,
      action,
      entityType,
      entityId,
      requestId,
      JSON.stringify(sanitizeMetadata(safeMetadata)),
    ]
  );
}
