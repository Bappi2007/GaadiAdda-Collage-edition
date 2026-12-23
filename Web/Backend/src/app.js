import express from "express";
import { getPool } from "./config/db.js";
import { env } from "./config/env.js";
import { requireAuth } from "./middleware/auth.js";
import { requestContext } from "./middleware/requestContext.js";
import { adminRouter } from "./routes/admin.routes.js";
import { authRouter, meHandler } from "./routes/auth.routes.js";
import { gateRouter } from "./routes/gate.routes.js";
import { studentRouter } from "./routes/student.routes.js";
import { syncRouter } from "./routes/sync.routes.js";
import { visitorRouter } from "./routes/visitor.routes.js";
import { AppError, sendError } from "./utils/errors.js";

export function createApp() {
  const app = express();

  app.disable("x-powered-by");
  app.use(requestContext);

  app.use((req, res, next) => {
    const origin = req.headers.origin;
    if (origin && env.allowedOrigins.includes(origin)) {
      res.setHeader("Access-Control-Allow-Origin", origin);
      res.setHeader("Access-Control-Allow-Credentials", "true");
      res.setHeader(
        "Access-Control-Allow-Headers",
        "Content-Type, Authorization, X-CSRF-Token, Idempotency-Key, X-Request-Id"
      );
      res.setHeader("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE, OPTIONS");
    }
    if (req.method === "OPTIONS") {
      return res.sendStatus(204);
    }
    return next();
  });

  app.use(express.json({ limit: "256kb" }));

  // Minimal public health endpoint outside /api/v1.
  app.get("/health", async (_req, res) => {
    try {
      await getPool().query("SELECT 1");
      res.status(200).json({ status: "ok", database: "ok" });
    } catch {
      res.status(503).json({ status: "error", database: "unavailable" });
    }
  });

  app.use("/api/v1/auth", authRouter);
  app.get("/api/v1/me", requireAuth, meHandler);
  app.use("/api/v1", studentRouter);
  app.use("/api/v1/gate/sync", syncRouter);
  app.use("/api/v1/gate/visitors", visitorRouter);
  app.use("/api/v1/gate", gateRouter);
  app.use("/api/v1/admin", adminRouter);

  app.use((req, res) => {
    return sendError(res, 404, "NOT_FOUND", "Endpoint not found.", req.requestId);
  });

  app.use((err, req, res, _next) => {
    if (err instanceof AppError) {
      return sendError(res, err.status, err.code, err.message, req.requestId);
    }
    if (err?.type === "entity.parse.failed") {
      return sendError(res, 400, "VALIDATION_ERROR", "Malformed JSON request body.", req.requestId);
    }
    console.error(JSON.stringify({ requestId: req.requestId, error: "INTERNAL_ERROR" }));
    return sendError(res, 500, "SERVICE_UNAVAILABLE", "Internal server error.", req.requestId);
  });

  return app;
}
