import { env } from "../config/env.js";

export async function getCampusSyncPolicy(db, campusId) {
  const res = await db.query(
    `SELECT sync_interval_seconds,
            offline_entry_enabled,
            offline_entry_max_age_seconds,
            offline_exit_enabled,
            offline_exit_max_age_seconds,
            updated_at
     FROM campus_sync_policy
     WHERE campus_id = $1`,
    [campusId]
  );
  const row = res.rows[0];
  if (!row) {
    return {
      syncIntervalSeconds: env.syncIntervalSeconds,
      offlineEntryEnabled: env.offlineEntryEnabled,
      offlineEntryMaxAgeSeconds: env.offlineEntryMaxAgeSeconds,
      offlineExitEnabled: env.offlineExitEnabled,
      offlineExitMaxAgeSeconds: env.offlineExitMaxAgeSeconds,
      offlineExceptionsEnabled: env.offlineExceptionsEnabled,
      updatedAt: new Date().toISOString(),
    };
  }
  return {
    syncIntervalSeconds: Number(row.sync_interval_seconds),
    offlineEntryEnabled: Boolean(row.offline_entry_enabled),
    offlineEntryMaxAgeSeconds: Number(row.offline_entry_max_age_seconds),
    offlineExitEnabled: Boolean(row.offline_exit_enabled),
    offlineExitMaxAgeSeconds: Number(row.offline_exit_max_age_seconds),
    offlineExceptionsEnabled: env.offlineExceptionsEnabled,
    updatedAt: row.updated_at instanceof Date ? row.updated_at.toISOString() : String(row.updated_at),
  };
}
