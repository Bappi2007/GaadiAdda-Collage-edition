import crypto from "node:crypto";
import { fileURLToPath } from "node:url";
import { createDirectClient } from "../../Backend/src/config/db.js";

// Deterministic synthetic UUIDs for reproducible dev/test environments only.
export const SYNTHETIC_IDS = {
  campus: "10000000-0000-4000-8000-000000000001",
  gateMain: "20000000-0000-4000-8000-000000000001",
  gateNorth: "20000000-0000-4000-8000-000000000002",
  deviceAndroidMain: "30000000-0000-4000-8000-000000000001",
  deviceReaderMain: "30000000-0000-4000-8000-000000000002",
  adminAccount: "40000000-0000-4000-8000-000000000001",
  gatekeeperAccount: "40000000-0000-4000-8000-000000000002",
};

function hashPasswordScrypt(password) {
  const salt = crypto.randomBytes(16).toString("hex");
  const derived = crypto.scryptSync(password, salt, 64).toString("hex");
  return `scrypt$${salt}$${derived}`;
}

export async function seedSynthetic() {
  const client = await createDirectClient();
  const adminPassword = process.env.SEED_ADMIN_PASSWORD || "AdminSynth!2026";
  const gkPassword = process.env.SEED_GATEKEEPER_PASSWORD || "GateSynth!2026";

  try {
    await client.query("BEGIN");

    await client.query(
      `INSERT INTO campuses (id, name, timezone, active)
       VALUES ($1, $2, 'Asia/Kolkata', true)
       ON CONFLICT (id) DO NOTHING`,
      [SYNTHETIC_IDS.campus, "GaadiAdda Synthetic Pilot Campus"]
    );

    await client.query(
      `INSERT INTO gates (id, campus_id, name, active)
       VALUES ($1, $3, 'Main Gate (Synthetic)', true),
              ($2, $3, 'North Gate (Synthetic)', true)
       ON CONFLICT (id) DO NOTHING`,
      [SYNTHETIC_IDS.gateMain, SYNTHETIC_IDS.gateNorth, SYNTHETIC_IDS.campus]
    );

    await client.query(
      `INSERT INTO devices (id, campus_id, gate_id, device_identifier, type, status)
       VALUES ($1, $3, $4, 'SYNTH-ANDROID-01', 'ANDROID', 'ACTIVE'),
              ($2, $3, $4, 'SYNTH-READER-01', 'READER', 'ACTIVE')
       ON CONFLICT (id) DO NOTHING`,
      [
        SYNTHETIC_IDS.deviceAndroidMain,
        SYNTHETIC_IDS.deviceReaderMain,
        SYNTHETIC_IDS.campus,
        SYNTHETIC_IDS.gateMain,
      ]
    );

    await client.query(
      `INSERT INTO accounts (id, campus_id, login, password_hash, role, status)
       VALUES ($1, $3, 'admin.synth', $4, 'ADMIN', 'ACTIVE'),
              ($2, $3, 'gatekeeper.synth', $5, 'GATEKEEPER', 'ACTIVE')
       ON CONFLICT (id) DO NOTHING`,
      [
        SYNTHETIC_IDS.adminAccount,
        SYNTHETIC_IDS.gatekeeperAccount,
        SYNTHETIC_IDS.campus,
        hashPasswordScrypt(adminPassword),
        hashPasswordScrypt(gkPassword),
      ]
    );

    await client.query(
      `INSERT INTO gate_assignments (account_id, gate_id, active)
       VALUES ($1, $2, true)
       ON CONFLICT (account_id, gate_id) DO NOTHING`,
      [SYNTHETIC_IDS.gatekeeperAccount, SYNTHETIC_IDS.gateMain]
    );

    await client.query("COMMIT");
    return { status: "ok", campusId: SYNTHETIC_IDS.campus };
  } catch (err) {
    await client.query("ROLLBACK");
    throw err;
  } finally {
    await client.end();
  }
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const result = await seedSynthetic();
  console.log(JSON.stringify(result));
}
