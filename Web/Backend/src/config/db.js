import pg from "pg";

const { Pool, Client } = pg;

function requireEnv(name) {
  const value = process.env[name];
  if (!value) {
    throw new Error(`Missing required environment variable: ${name}`);
  }
  return value;
}

let runtimePool;

/**
 * Pooled connection (DATABASE_URL) for Express runtime queries.
 * Reuses connections across requests via Neon PgBouncer.
 */
export function getPool() {
  if (!runtimePool) {
    runtimePool = new Pool({
      connectionString: requireEnv("DATABASE_URL"),
      max: 10,
      idleTimeoutMillis: 30_000,
      connectionTimeoutMillis: 10_000,
    });
  }
  return runtimePool;
}

/**
 * Direct unpooled connection (DATABASE_URL_UNPOOLED) for schema migrations,
 * pg_dump/pg_restore, and session-level Postgres operations.
 */
export async function createDirectClient() {
  const client = new Client({
    connectionString: requireEnv("DATABASE_URL_UNPOOLED"),
    connectionTimeoutMillis: 10_000,
  });
  await client.connect();
  return client;
}

export async function closePool() {
  if (runtimePool) {
    await runtimePool.end();
    runtimePool = undefined;
  }
}
