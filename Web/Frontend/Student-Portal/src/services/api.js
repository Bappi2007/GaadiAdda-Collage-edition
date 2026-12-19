const API_BASE = import.meta.env.VITE_API_BASE_URL ?? "";

function readCsrfCookie() {
  const match = document.cookie.split(";").map((s) => s.trim()).find((s) => s.startsWith("ga_csrf="));
  return match ? decodeURIComponent(match.slice(8)) : "";
}

export async function apiFetch(path, { method = "GET", body, csrfToken } = {}) {
  const headers = {};
  if (body !== undefined) {
    headers["Content-Type"] = "application/json";
  }
  if (!["GET", "HEAD", "OPTIONS"].includes(method)) {
    const token = csrfToken || readCsrfCookie();
    if (token) headers["X-CSRF-Token"] = token;
  }

  let res;
  try {
    res = await fetch(`${API_BASE}${path}`, {
      method,
      headers,
      credentials: "include",
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
  } catch {
    const err = new Error("Cannot reach backend API. Check server status, API URL, or CORS settings.");
    err.code = "NETWORK_ERROR";
    err.status = 0;
    throw err;
  }
  const payload = await res.json().catch(() => ({}));
  if (!res.ok) {
    const err = new Error(payload?.error?.message || `Request failed (${res.status})`);
    err.code = payload?.error?.code || "ERROR";
    err.status = res.status;
    throw err;
  }
  return payload.data;
}

export function formatIst(iso) {
  if (!iso) return "—";
  return new Date(iso).toLocaleString("en-IN", { timeZone: "Asia/Kolkata" });
}
