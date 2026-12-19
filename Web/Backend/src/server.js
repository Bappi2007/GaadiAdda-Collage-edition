import express from "express";
import { closePool, getPool } from "./config/db.js";

const app = express();
const port = Number.parseInt(process.env.PORT ?? "3000", 10);

app.use(express.json());

// Public health check outside /api/v1 — returns minimal status with no internals.
app.get("/health", async (_req, res) => {
  try {
    await getPool().query("SELECT 1");
    res.status(200).json({ status: "ok", database: "ok" });
  } catch {
    res.status(503).json({ status: "error", database: "unavailable" });
  }
});

const server = app.listen(port, () => {
  console.log(`GaadiAdda backend listening on http://127.0.0.1:${port}`);
});

async function shutdown() {
  server.close(async () => {
    await closePool();
    process.exit(0);
  });
}

process.on("SIGINT", shutdown);
process.on("SIGTERM", shutdown);
