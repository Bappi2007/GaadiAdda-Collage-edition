const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

export function isUuid(value) {
  return typeof value === "string" && UUID_RE.test(value);
}

export function normalizePlate(raw) {
  if (typeof raw !== "string") return null;
  const display = raw.trim().replace(/\s+/g, " ").toUpperCase();
  const normalized = display.replace(/[\s-]/g, "");
  if (normalized.length < 4 || normalized.length > 15) return null;
  if (!/^[A-Z0-9]+$/.test(normalized)) return null;
  return { plateDisplay: display, plateNormalized: normalized };
}

export function normalizeStudentNumber(raw) {
  if (typeof raw !== "string") return null;
  const cleaned = raw.trim().toUpperCase();
  if (cleaned.length < 3 || cleaned.length > 32) return null;
  if (!/^[A-Z0-9/_-]+$/.test(cleaned)) return null;
  return cleaned;
}

export function normalizeMobileNumber(raw) {
  if (typeof raw !== "string") return null;
  let cleaned = raw.trim().replace(/[\s\-()]/g, "");
  if (cleaned.startsWith("+")) cleaned = cleaned.slice(1);
  if (!/^[0-9]{10,15}$/.test(cleaned)) return null;
  return cleaned;
}

export function parseLimit(raw, fallback = 25) {
  const num = Number.parseInt(String(raw ?? fallback), 10);
  if (Number.isNaN(num) || num < 1) return fallback;
  return Math.min(num, 100);
}

export function parseIsoDate(raw) {
  if (typeof raw !== "string") return null;
  const d = new Date(raw);
  if (Number.isNaN(d.getTime())) return null;
  return d;
}

export function isValidNonEmptyString(val, min = 1, max = 200) {
  return typeof val === "string" && val.trim().length >= min && val.trim().length <= max;
}
