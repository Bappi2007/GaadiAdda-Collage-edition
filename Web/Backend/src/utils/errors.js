export class AppError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

export function sendData(res, data, status = 200) {
  return res.status(status).json({ data });
}

export function sendError(res, status, code, message, requestId) {
  return res.status(status).json({
    error: {
      code,
      message,
      requestId: requestId ?? res.locals.requestId ?? "unknown",
    },
  });
}

export function asyncHandler(fn) {
  return (req, res, next) => {
    Promise.resolve(fn(req, res, next)).catch(next);
  };
}
