import { createApp } from "./app.js";
import { closePool } from "./config/db.js";
import { env } from "./config/env.js";
import { syncHub } from "./ws/syncHub.js";

const app = createApp();
const server = app.listen(env.port, () => {
  console.log(`GaadiAdda backend listening on http://127.0.0.1:${env.port}`);
});
syncHub.attach(server);

async function shutdown() {
  syncHub.closeAll();
  server.close(async () => {
    await closePool();
    process.exit(0);
  });
}

process.on("SIGINT", shutdown);
process.on("SIGTERM", shutdown);
