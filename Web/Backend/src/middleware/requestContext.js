import crypto from "node:crypto";

export function requestContext(req, res, next) {
  const incomingId = req.headers["x-request-id"];
  const requestId =
    typeof incomingId === "string" && /^[0-9a-f-]{36}$/i.test(incomingId)
      ? incomingId
      : crypto.randomUUID();
  req.requestId = requestId;
  res.locals.requestId = requestId;
  res.setHeader("x-request-id", requestId);

  const startedAt = Date.now();
  res.on("finish", () => {
    if (process.env.LOG_REQUESTS !== "false") {
      // Log only safe operational metadata — never headers, bodies, UIDs, or tokens.
      console.log(
        JSON.stringify({
          requestId,
          method: req.method,
          path: req.path,
          status: res.statusCode,
          ms: Date.now() - startedAt,
        })
      );
    }
  });

  next();
}
