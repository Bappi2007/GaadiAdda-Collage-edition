import { useCallback, useEffect, useMemo, useState } from "react";
import {
  IconAlert,
  IconAudit,
  IconCheck,
  IconClose,
  IconDownload,
  IconEntry,
  IconExit,
  IconGate,
  IconGateLog,
  IconLogout,
  IconOffline,
  IconOverview,
  IconRefresh,
  IconSearch,
  IconStaff,
  IconUsers,
  IconVehicle,
  IconVisit,
} from "./components/Icons.jsx";
import { StatusBadge } from "./components/StatusBadge.jsx";
import { apiFetch, formatIst } from "./services/api.js";

const NAV_ITEMS = [
  { key: "overview", label: "Overview", sub: "Campus activity snapshot and latest entries & exits", Icon: IconOverview },
  { key: "gate-log", label: "Entry / Exit Log", sub: "Every gate entry & exit attempt with full details", Icon: IconGateLog },
  { key: "students", label: "Students & Faculty", sub: "Registered student and faculty accounts and verification status", Icon: IconUsers },
  { key: "vehicles", label: "Vehicles", sub: "Registered plates and read-only owner exit locks", Icon: IconVehicle },
  { key: "visits", label: "Visits", sub: "Committed campus visits (OPEN and CLOSED)", Icon: IconVisit },
  { key: "gates", label: "Gates", sub: "Manage campus gates", Icon: IconGate },
  { key: "staff", label: "Staff", sub: "Provision staff and assign gatekeepers to gates", Icon: IconStaff },
  { key: "offline", label: "Offline / Exceptions", sub: "Reconcile queued offline events (Option D safe)", Icon: IconOffline },
  { key: "audit", label: "Audit Log", sub: "Append-only operational audit trail", Icon: IconAudit },
];

const REASON_LABELS = {
  OK: "Authorized",
  VEHICLE_LOCKED: "Vehicle exit locked",
  ALREADY_INSIDE: "Vehicle already inside",
  NO_ACTIVE_VISIT: "No active visit",
  SHARE_EXPIRED: "Share expired / revoked",
  NO_ACCESS: "No active access",
  CARD_UNKNOWN: "Card not registered",
  CARD_REVOKED: "Card revoked",
  STUDENT_NOT_ACTIVE: "Student not active",
  VEHICLE_NOT_ACTIVE: "Vehicle inactive",
  GATE_NOT_ASSIGNED: "Gate not assigned",
  DEVICE_REVOKED: "Device revoked",
  VISITOR_MANUAL: "Visitor manual OCR entry/exit",
};

function exportGateEventsCsv(rows) {
  const headers = [
    "Time (IST)",
    "Direction",
    "Outcome",
    "Reason Code",
    "Plate",
    "Vehicle Type",
    "Owner ID",
    "Driver ID",
    "Driver Name",
    "Department",
    "Gate",
    "Operator",
    "Source",
    "Visit State",
    "Event Key",
  ];
  const esc = (v) => `"${String(v ?? "").replaceAll('"', '""')}"`;
  const lines = [
    headers.map(esc).join(","),
    ...rows.map((r) =>
      [
        formatIst(r.receivedAt),
        r.direction,
        r.outcome,
        r.reasonCode,
        r.plateDisplay,
        r.vehicleType,
        r.ownerStudentNumber,
        r.driverStudentNumber,
        r.driverFullName,
        r.driverDepartment,
        r.gateName,
        r.operatorLogin,
        r.source,
        r.visitState,
        r.eventKey,
      ]
        .map(esc)
        .join(",")
    ),
  ];
  const blob = new Blob([lines.join("\n")], { type: "text/csv;charset=utf-8;" });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = `gaadiadda-entry-exit-log-${new Date().toISOString().slice(0, 10)}.csv`;
  a.click();
  URL.revokeObjectURL(url);
}

function EntryExitTable({ rows, onSelect, showFilters = false, gates = [] }) {
  const [query, setQuery] = useState("");
  const [dirFilter, setDirFilter] = useState("ALL");
  const [outcomeFilter, setOutcomeFilter] = useState("ALL");
  const [gateFilter, setGateFilter] = useState("ALL");

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return rows.filter((r) => {
      if (dirFilter !== "ALL" && r.direction !== dirFilter) return false;
      if (outcomeFilter !== "ALL" && r.outcome !== outcomeFilter) return false;
      if (gateFilter !== "ALL" && r.gateId !== gateFilter) return false;
      if (!q) return true;
      return [
        r.plateDisplay,
        r.driverStudentNumber,
        r.driverFullName,
        r.ownerStudentNumber,
        r.gateName,
        r.operatorLogin,
        r.reasonCode,
        r.eventKey,
      ]
        .filter(Boolean)
        .some((val) => String(val).toLowerCase().includes(q));
    });
  }, [rows, query, dirFilter, outcomeFilter, gateFilter]);

  return (
    <>
      {showFilters && (
        <div className="filter-bar">
          <div className="search-wrap">
            <span className="search-icon"><IconSearch size={16} /></span>
            <input
              aria-label="Search entry and exit log"
              placeholder="Search plate, student ID, name, gate, operator, event ID"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
          </div>
          <div className="chip-list" role="group" aria-label="Filter by direction">
            {["ALL", "ENTRY", "EXIT"].map((d) => (
              <button
                key={d}
                type="button"
                className={`chip ${dirFilter === d ? "active" : ""}`}
                onClick={() => setDirFilter(d)}
              >
                {d === "ALL" ? "All Directions" : d}
              </button>
            ))}
          </div>
          <div className="chip-list" role="group" aria-label="Filter by outcome">
            {["ALL", "AUTHORIZED", "DENIED"].map((o) => (
              <button
                key={o}
                type="button"
                className={`chip ${outcomeFilter === o ? "active" : ""}`}
                onClick={() => setOutcomeFilter(o)}
              >
                {o === "ALL" ? "All Outcomes" : o}
              </button>
            ))}
          </div>
          <select
            aria-label="Filter by gate"
            value={gateFilter}
            onChange={(e) => setGateFilter(e.target.value)}
            style={{ width: "auto", minWidth: 160 }}
          >
            <option value="ALL">All Gates</option>
            {gates.map((g) => (
              <option key={g.id} value={g.id}>{g.name}</option>
            ))}
          </select>
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            disabled={filtered.length === 0}
            onClick={() => exportGateEventsCsv(filtered)}
          >
            <IconDownload size={15} />
            Export CSV ({filtered.length})
          </button>
        </div>
      )}

      <div className="table-wrap">
        <table>
          <thead>
            <tr>
              <th>Time (IST)</th>
              <th>Direction</th>
              <th>Vehicle</th>
              <th>Driver (Student)</th>
              <th>Gate &amp; Operator</th>
              <th>Outcome &amp; Reason</th>
              <th>Visit</th>
              <th>Details</th>
            </tr>
          </thead>
          <tbody>
            {filtered.length === 0 ? (
              <tr>
                <td colSpan={8} className="empty-state">
                  No entry/exit records match the current filters.
                </td>
              </tr>
            ) : (
              filtered.map((ev) => (
                <tr key={ev.id}>
                  <td>
                    <div className="cell-primary">{formatIst(ev.receivedAt)}</div>
                    <div className="cell-sub">{ev.source}</div>
                  </td>
                  <td><StatusBadge status={ev.direction} /></td>
                  <td>
                    <div className="cell-primary">{ev.plateDisplay || "—"}</div>
                    <div className="cell-sub">
                      {ev.vehicleType || "Vehicle"}
                      {ev.ownerStudentNumber ? ` • Owner: ${ev.ownerStudentNumber}` : ""}
                      {ev.exitLocked ? " • Locked" : ""}
                    </div>
                  </td>
                  <td>
                    <div className="cell-primary">{ev.driverFullName || "Unknown"}</div>
                    <div className="cell-sub">
                      {ev.driverStudentNumber || "—"}
                      {ev.driverDepartment ? ` • ${ev.driverDepartment}` : ""}
                    </div>
                  </td>
                  <td>
                    <div className="cell-primary">{ev.gateName}</div>
                    <div className="cell-sub">By: {ev.operatorLogin}</div>
                  </td>
                  <td>
                    <StatusBadge status={ev.outcome} />
                    <div className="cell-sub">
                      {REASON_LABELS[ev.reasonCode] || ev.reasonCode}
                    </div>
                  </td>
                  <td>
                    {ev.visitState ? <StatusBadge status={ev.visitState} /> : <span className="cell-sub">—</span>}
                  </td>
                  <td>
                    <button
                      type="button"
                      className="btn btn-secondary btn-sm"
                      onClick={() => onSelect(ev)}
                    >
                      View
                    </button>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>
    </>
  );
}

export function App() {
  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [csrfToken, setCsrfToken] = useState("");
  const [tab, setTab] = useState("overview");
  const [loginForm, setLoginForm] = useState({ login: "", password: "" });
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const [students, setStudents] = useState([]);
  const [vehicles, setVehicles] = useState([]);
  const [visits, setVisits] = useState([]);
  const [gateEvents, setGateEvents] = useState([]);
  const [gateEventsAvailable, setGateEventsAvailable] = useState(true);
  const [gates, setGates] = useState([]);
  const [staff, setStaff] = useState([]);
  const [offlineEvents, setOfflineEvents] = useState([]);
  const [exceptionsInfo, setExceptionsInfo] = useState({ offlineExceptionsEnabled: false, items: [] });
  const [audit, setAudit] = useState([]);

  const [newGateName, setNewGateName] = useState("");
  const [newStaff, setNewStaff] = useState({ login: "", password: "", role: "GATEKEEPER" });
  const [assignForm, setAssignForm] = useState({ gateId: "", accountId: "", active: true });
  const [studentSearch, setStudentSearch] = useState("");
  const [selectedEvent, setSelectedEvent] = useState(null);
  const [actionModal, setActionModal] = useState(null);
  const [actionReason, setActionReason] = useState("");

  const loadAll = useCallback(async () => {
    setRefreshing(true);
    try {
      const [st, ve, vi, ga, sf, oe, ex, au] = await Promise.all([
        apiFetch("/api/v1/admin/students"),
        apiFetch("/api/v1/admin/vehicles"),
        apiFetch("/api/v1/admin/visits"),
        apiFetch("/api/v1/admin/gates"),
        apiFetch("/api/v1/admin/staff"),
        apiFetch("/api/v1/admin/offline-events"),
        apiFetch("/api/v1/admin/exceptions"),
        apiFetch("/api/v1/admin/audit"),
      ]);
      setStudents(st.items);
      setVehicles(ve.items);
      setVisits(vi.items);
      setGates(ga.items);
      setStaff(sf.items);
      setOfflineEvents(oe.items);
      setExceptionsInfo(ex);
      setAudit(au.items);

      // Load full-detail entry/exit events (graceful fallback if backend hasn't redeployed yet).
      try {
        const ge = await apiFetch("/api/v1/admin/gate-events?limit=100");
        setGateEvents(ge.items);
        setGateEventsAvailable(true);
      } catch (err) {
        if (err.status === 404) {
          setGateEventsAvailable(false);
          const fallback = vi.items.flatMap((v) => {
            const entries = [
              {
                id: `${v.id}-entry`,
                eventKey: v.id,
                direction: "ENTRY",
                source: "ONLINE",
                receivedAt: v.enteredAt,
                outcome: "AUTHORIZED",
                reasonCode: "OK",
                gateId: "",
                gateName: v.entryGateName,
                operatorLogin: "—",
                plateDisplay: v.plateDisplay,
                vehicleType: "Vehicle",
                ownerStudentNumber: null,
                driverStudentNumber: v.entryStudentNumber,
                driverFullName: v.entryStudentNumber,
                driverDepartment: null,
                visitState: v.state,
                visitEnteredAt: v.enteredAt,
                visitExitedAt: v.exitedAt,
              },
            ];
            if (v.exitedAt) {
              entries.push({
                id: `${v.id}-exit`,
                eventKey: v.id,
                direction: "EXIT",
                source: "ONLINE",
                receivedAt: v.exitedAt,
                outcome: "AUTHORIZED",
                reasonCode: "OK",
                gateId: "",
                gateName: v.exitGateName || "—",
                operatorLogin: "—",
                plateDisplay: v.plateDisplay,
                vehicleType: "Vehicle",
                ownerStudentNumber: null,
                driverStudentNumber: v.exitStudentNumber,
                driverFullName: v.exitStudentNumber,
                driverDepartment: null,
                visitState: v.state,
                visitEnteredAt: v.enteredAt,
                visitExitedAt: v.exitedAt,
              });
            }
            return entries;
          });
          fallback.sort((a, b) => new Date(b.receivedAt) - new Date(a.receivedAt));
          setGateEvents(fallback);
        } else {
          throw err;
        }
      }

      if (ga.items.length > 0) {
        setAssignForm((a) => (a.gateId ? a : { ...a, gateId: ga.items[0].id }));
      }
      const gks = sf.items.filter((x) => x.role === "GATEKEEPER");
      if (gks.length > 0) {
        setAssignForm((a) => (a.accountId ? a : { ...a, accountId: gks[0].id }));
      }
    } finally {
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    apiFetch("/api/v1/me")
      .then((me) => {
        if (me.role !== "ADMIN") {
          setError("Admin role required.");
          return;
        }
        setUser(me);
        return loadAll();
      })
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [loadAll]);

  useEffect(() => {
    const onKeyDown = (e) => {
      if (e.key === "Escape") {
        setSelectedEvent(null);
        setActionModal(null);
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, []);

  const handleLogin = async (e) => {
    e.preventDefault();
    setError("");
    try {
      const data = await apiFetch("/api/v1/auth/login", {
        method: "POST",
        body: { login: loginForm.login, password: loginForm.password, clientType: "web" },
      });
      if (data.user.role !== "ADMIN") {
        setError("This dashboard is restricted to College Admins.");
        return;
      }
      setCsrfToken(data.csrfToken || "");
      setUser(data.user);
      await loadAll();
    } catch (err) {
      setError(err.code ? `${err.code}: ${err.message}` : err.message);
    }
  };

  const handleLogout = async () => {
    await apiFetch("/api/v1/auth/logout", { method: "POST", csrfToken }).catch(() => {});
    setUser(null);
    setCsrfToken("");
  };

  const createGate = async (e) => {
    e.preventDefault();
    setError("");
    try {
      await apiFetch("/api/v1/admin/gates", { method: "POST", csrfToken, body: { name: newGateName } });
      setNewGateName("");
      setNotice("Gate created.");
      await loadAll();
    } catch (err) {
      setError(err.code ? `${err.code}: ${err.message}` : err.message);
    }
  };

  const provisionStaff = async (e) => {
    e.preventDefault();
    setError("");
    try {
      await apiFetch("/api/v1/admin/staff", { method: "POST", csrfToken, body: newStaff });
      setNewStaff({ login: "", password: "", role: "GATEKEEPER" });
      setNotice("Staff account provisioned.");
      await loadAll();
    } catch (err) {
      setError(err.code ? `${err.code}: ${err.message}` : err.message);
    }
  };

  const updateAssignment = async (e) => {
    e.preventDefault();
    setError("");
    try {
      await apiFetch(`/api/v1/admin/gates/${assignForm.gateId}/assignments/${assignForm.accountId}`, {
        method: "PUT",
        csrfToken,
        body: { active: assignForm.active },
      });
      setNotice("Gatekeeper gate assignment updated.");
      await loadAll();
    } catch (err) {
      setError(err.code ? `${err.code}: ${err.message}` : err.message);
    }
  };

  const submitReasonAction = async (e) => {
    e.preventDefault();
    if (!actionModal || actionReason.trim().length < 3) return;
    setError("");
    try {
      await apiFetch(actionModal.path, {
        method: actionModal.method,
        csrfToken,
        body: { ...actionModal.body, reason: actionReason.trim() },
      });
      setNotice(actionModal.successMessage);
      setActionModal(null);
      setActionReason("");
      await loadAll();
    } catch (err) {
      setError(err.code ? `${err.code}: ${err.message}` : err.message);
    }
  };

  if (loading) {
    return (
      <div className="auth-wrap">
        <div className="card" role="status">Loading Admin Dashboard…</div>
      </div>
    );
  }

  if (!user) {
    return (
      <div className="auth-wrap">
        <form className="auth-card" onSubmit={handleLogin}>
          <div className="auth-brand">
            <img src="/logo.webp" alt="GaadiAdda" />
            <div className="edition">College Edition • Admin Dashboard</div>
          </div>
          {error && (
            <div className="banner banner-error" role="alert">
              <IconAlert size={16} />
              <span>{error}</span>
            </div>
          )}
          <div className="field">
            <label htmlFor="admin-login">Admin Username</label>
            <input
              id="admin-login"
              autoComplete="username"
              required
              value={loginForm.login}
              onChange={(e) => setLoginForm((f) => ({ ...f, login: e.target.value }))}
            />
          </div>
          <div className="field">
            <label htmlFor="admin-pass">Password</label>
            <input
              id="admin-pass"
              type="password"
              autoComplete="current-password"
              required
              value={loginForm.password}
              onChange={(e) => setLoginForm((f) => ({ ...f, password: e.target.value }))}
            />
          </div>
          <button type="submit" className="btn btn-primary" style={{ width: "100%", minHeight: 46 }}>
            Sign In
          </button>
        </form>
      </div>
    );
  }

  const activeNav = NAV_ITEMS.find((item) => item.key === tab) || NAV_ITEMS[0];
  const openVisitsCount = visits.filter((v) => v.state === "OPEN").length;
  const entryCount = gateEvents.filter((g) => g.direction === "ENTRY").length;
  const exitCount = gateEvents.filter((g) => g.direction === "EXIT").length;
  const deniedCount = gateEvents.filter((g) => g.outcome === "DENIED").length;
  const conflictsCount = offlineEvents.filter(
    (o) => o.reconciliation_status === "CONFLICT" || o.reconciliation_status === "PENDING"
  ).length;

  const badgeCount = (key) => {
    if (key === "gate-log") return gateEvents.length;
    if (key === "visits" && openVisitsCount > 0) return openVisitsCount;
    if (key === "offline" && conflictsCount > 0) return conflictsCount;
    return null;
  };

  return (
    <div className="layout">
      <aside className="sidebar" aria-label="Admin navigation">
        <div className="brand-box">
          <img src="/logo.webp" alt="GaadiAdda" />
          <small>College Edition Admin</small>
        </div>
        <div className="nav-group">
          {NAV_ITEMS.map(({ key, label, Icon }) => {
            const count = badgeCount(key);
            return (
              <button
                key={key}
                type="button"
                aria-current={tab === key ? "page" : undefined}
                className={`side-btn ${tab === key ? "active" : ""}`}
                onClick={() => setTab(key)}
              >
                <Icon size={17} />
                <span>{label}</span>
                {count !== null && <span className="nav-count">{count}</span>}
              </button>
            );
          })}
        </div>
        <hr className="side-divider" />
        <button type="button" className="side-btn" style={{ marginTop: "auto" }} onClick={handleLogout}>
          <IconLogout size={17} />
          <span>Sign Out</span>
        </button>
      </aside>

      <div className="main-col">
        <header className="topbar">
          <div className="topbar-title">
            <h1>{activeNav.label}</h1>
            <div className="topbar-sub">{activeNav.sub}</div>
          </div>
          <div className="row">
            <span className="badge badge-neutral">{user.login}</span>
            <button type="button" className="btn btn-secondary" disabled={refreshing} onClick={loadAll}>
              <IconRefresh size={16} />
              {refreshing ? "Refreshing…" : "Refresh"}
            </button>
          </div>
        </header>

        <main className="content">
          {notice && (
            <div className="banner banner-success" role="status">
              <IconCheck size={16} />
              <span>{notice}</span>
              <button
                type="button"
                className="btn btn-sm btn-secondary"
                style={{ marginLeft: "auto" }}
                onClick={() => setNotice("")}
              >
                Dismiss
              </button>
            </div>
          )}
          {error && (
            <div className="banner banner-error" role="alert">
              <IconAlert size={16} />
              <span>{error}</span>
            </div>
          )}
          {!exceptionsInfo.offlineExceptionsEnabled && (
            <div className="banner banner-warning">
              <IconAlert size={16} />
              <span>
                Option D Safety Gate: Manual offline exit exceptions are DISABLED until approved college SOP is signed off.
              </span>
            </div>
          )}

          {tab === "overview" && (
            <>
              <div className="kpi-grid">
                <div className="kpi-card">
                  <div className="kpi-top">
                    <span className="kpi-label">Active (OPEN) Visits</span>
                    <span className="kpi-icon"><IconVisit size={18} /></span>
                  </div>
                  <div className="kpi-value">{openVisitsCount}</div>
                  <div className="kpi-note">Currently inside campus</div>
                </div>
                <div className="kpi-card">
                  <div className="kpi-top">
                    <span className="kpi-label">Entries</span>
                    <span className="kpi-icon"><IconEntry size={18} /></span>
                  </div>
                  <div className="kpi-value">{entryCount}</div>
                  <div className="kpi-note">Loaded gate events</div>
                </div>
                <div className="kpi-card">
                  <div className="kpi-top">
                    <span className="kpi-label">Exits</span>
                    <span className="kpi-icon"><IconExit size={18} /></span>
                  </div>
                  <div className="kpi-value">{exitCount}</div>
                  <div className="kpi-note">Loaded gate events</div>
                </div>
                <div className="kpi-card">
                  <div className="kpi-top">
                    <span className="kpi-label">Denied Attempts</span>
                    <span className="kpi-icon"><IconClose size={18} /></span>
                  </div>
                  <div className="kpi-value">{deniedCount}</div>
                  <div className="kpi-note">Locked, expired, or invalid</div>
                </div>
                <div className="kpi-card">
                  <div className="kpi-top">
                    <span className="kpi-label">Students &amp; Faculty</span>
                    <span className="kpi-icon"><IconUsers size={18} /></span>
                  </div>
                  <div className="kpi-value">{students.length}</div>
                  <div className="kpi-note">{vehicles.length} vehicles registered</div>
                </div>
                <div className="kpi-card">
                  <div className="kpi-top">
                    <span className="kpi-label">Offline Pending</span>
                    <span className="kpi-icon"><IconOffline size={18} /></span>
                  </div>
                  <div className="kpi-value">{conflictsCount}</div>
                  <div className="kpi-note">Awaiting reconciliation</div>
                </div>
              </div>

              <section className="card">
                <div className="card-header">
                  <h2>Recent Entry &amp; Exit Activity (Full Details)</h2>
                  <button type="button" className="btn btn-accent btn-sm" onClick={() => setTab("gate-log")}>
                    Open Full Log ({gateEvents.length})
                  </button>
                </div>
                {!gateEventsAvailable && (
                  <div className="banner banner-warning">
                    <IconAlert size={16} />
                    <span>Showing committed visits. Deploy latest backend to include denied gate attempts too.</span>
                  </div>
                )}
                <EntryExitTable
                  rows={gateEvents.slice(0, 15)}
                  gates={gates}
                  onSelect={setSelectedEvent}
                  showFilters={false}
                />
              </section>
            </>
          )}

          {tab === "gate-log" && (
            <section className="card">
              <div className="card-header">
                <h2>Every Entry &amp; Exit ({gateEvents.length})</h2>
                <span className="topbar-sub">Click View on any row for full metadata</span>
              </div>
              {!gateEventsAvailable && (
                <div className="banner banner-warning">
                  <IconAlert size={16} />
                  <span>Backend `/api/v1/admin/gate-events` is not deployed yet — showing committed visit entries/exits only.</span>
                </div>
              )}
              <EntryExitTable
                rows={gateEvents}
                gates={gates}
                onSelect={setSelectedEvent}
                showFilters={true}
              />
            </section>
          )}

          {tab === "students" && (
            <section className="card">
              <div className="filter-bar">
                <div className="search-wrap">
                  <span className="search-icon"><IconSearch size={16} /></span>
                  <input
                    id="st-search"
                    aria-label="Filter by ID, Mobile, or Name"
                    placeholder="Filter by Student ID, Mobile, or Name"
                    value={studentSearch}
                    onChange={(e) => setStudentSearch(e.target.value)}
                  />
                </div>
              </div>
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>ID</th>
                      <th>Type</th>
                      <th>Name</th>
                      <th>Mobile</th>
                      <th>Dept / Branch</th>
                      <th>RFID</th>
                      <th>Status</th>
                      <th>Action</th>
                    </tr>
                  </thead>
                  <tbody>
                    {students
                      .filter((s) => {
                        const q = studentSearch.trim().toLowerCase();
                        return (
                          !q ||
                          s.studentNumber.toLowerCase().includes(q) ||
                          (s.mobileNumber || "").toLowerCase().includes(q) ||
                          s.fullName.toLowerCase().includes(q)
                        );
                      })
                      .map((s) => {
                        const isFac = s.memberType === "FACULTY" || s.branch === "FACULTY";
                        return (
                        <tr key={s.id}>
                          <td className="cell-primary">{s.studentNumber}</td>
                          <td><StatusBadge status={isFac ? "FACULTY" : "STUDENT"} /></td>
                          <td>{s.fullName}</td>
                          <td>{s.mobileNumber || "—"}</td>
                          <td>{isFac ? s.department : `${s.department} / ${s.branch}`}</td>
                          <td>{s.cardLinked ? "Linked" : "Unlinked"}</td>
                          <td><StatusBadge status={s.status} /></td>
                          <td>
                            {s.status === "ACTIVE" ? (
                              <button
                                type="button"
                                className="btn btn-danger btn-sm"
                                onClick={() =>
                                  setActionModal({
                                    title: `Suspend ${s.studentNumber}?`,
                                    path: `/api/v1/admin/students/${s.id}/status`,
                                    method: "PATCH",
                                    body: { status: "SUSPENDED" },
                                    successMessage: `${isFac ? "Faculty" : "Student"} ${s.studentNumber} suspended.`,
                                  })
                                }
                              >
                                Suspend
                              </button>
                            ) : s.status === "SUSPENDED" ? (
                              <button
                                type="button"
                                className="btn btn-primary btn-sm"
                                onClick={() =>
                                  setActionModal({
                                    title: `Reactivate ${s.studentNumber}?`,
                                    path: `/api/v1/admin/students/${s.id}/status`,
                                    method: "PATCH",
                                    body: { status: "ACTIVE" },
                                    successMessage: `${isFac ? "Faculty" : "Student"} ${s.studentNumber} reactivated.`,
                                  })
                                }
                              >
                                Reactivate
                              </button>
                            ) : (
                              <span className="cell-sub">Needs gate link</span>
                            )}
                          </td>
                        </tr>
                        );
                      })}
                  </tbody>
                </table>
              </div>
            </section>
          )}

          {tab === "vehicles" && (
            <section className="card">
              <div className="card-header">
                <h2>Registered Vehicles</h2>
                <span className="topbar-sub">Read-only lock status — admins cannot override owner exit locks</span>
              </div>
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Plate</th>
                      <th>Owner</th>
                      <th>Type</th>
                      <th>Exit Lock</th>
                      <th>On Campus</th>
                      <th>Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    {vehicles.length === 0 ? (
                      <tr><td colSpan={6} className="empty-state">No vehicles registered yet.</td></tr>
                    ) : (
                      vehicles.map((v) => (
                        <tr key={v.id}>
                          <td className="cell-primary">{v.plateDisplay}</td>
                          <td>
                            <div className="cell-primary">{v.ownerStudentNumber}</div>
                            <div className="cell-sub">{v.ownerFullName}</div>
                          </td>
                          <td>{v.type || "—"}</td>
                          <td><StatusBadge status={v.exitLocked ? "LOCKED" : "UNLOCKED"} /></td>
                          <td><StatusBadge status={v.hasOpenVisit ? "OPEN" : "CLOSED"} /></td>
                          <td><StatusBadge status={v.status} /></td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
            </section>
          )}

          {tab === "visits" && (
            <section className="card">
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Plate</th>
                      <th>State</th>
                      <th>Entry Student</th>
                      <th>Entry Gate</th>
                      <th>Entered (IST)</th>
                      <th>Exit Student</th>
                      <th>Exited (IST)</th>
                    </tr>
                  </thead>
                  <tbody>
                    {visits.length === 0 ? (
                      <tr><td colSpan={7} className="empty-state">No visits yet.</td></tr>
                    ) : (
                      visits.map((v) => (
                        <tr key={v.id}>
                          <td className="cell-primary">{v.plateDisplay}</td>
                          <td><StatusBadge status={v.state} /></td>
                          <td>{v.entryStudentNumber}</td>
                          <td>{v.entryGateName}</td>
                          <td>{formatIst(v.enteredAt)}</td>
                          <td>{v.exitStudentNumber || "—"}</td>
                          <td>{formatIst(v.exitedAt)}</td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
            </section>
          )}

          {tab === "gates" && (
            <>
              <form className="card" onSubmit={createGate}>
                <div className="card-header">
                  <h2>Add Campus Gate</h2>
                </div>
                <div className="form-grid">
                  <div className="field" style={{ marginBottom: 0 }}>
                    <label htmlFor="gate-name">New Gate Name</label>
                    <input
                      id="gate-name"
                      required
                      placeholder="e.g. East Gate"
                      value={newGateName}
                      onChange={(e) => setNewGateName(e.target.value)}
                    />
                  </div>
                  <button type="submit" className="btn btn-primary">Add Gate</button>
                </div>
              </form>

              <section className="card">
                <div className="card-header">
                  <h2>Campus Gates ({gates.length})</h2>
                </div>
                <div className="table-wrap">
                  <table>
                    <thead>
                      <tr>
                        <th>Gate Name</th>
                        <th>Gate ID</th>
                        <th>Status</th>
                        <th>Created (IST)</th>
                      </tr>
                    </thead>
                    <tbody>
                      {gates.length === 0 ? (
                        <tr><td colSpan={4} className="empty-state">No gates configured yet.</td></tr>
                      ) : (
                        gates.map((g) => (
                          <tr key={g.id}>
                            <td className="cell-primary">{g.name}</td>
                            <td className="mono">{g.id}</td>
                            <td><StatusBadge status={g.active ? "ACTIVE" : "SUSPENDED"} /></td>
                            <td>{formatIst(g.created_at)}</td>
                          </tr>
                        ))
                      )}
                    </tbody>
                  </table>
                </div>
              </section>
            </>
          )}

          {tab === "staff" && (
            <>
              <form className="card" onSubmit={provisionStaff}>
                <div className="card-header"><h2>Provision Staff Account</h2></div>
                <div className="form-grid">
                  <div className="field" style={{ marginBottom: 0 }}>
                    <label htmlFor="sf-login">Login</label>
                    <input id="sf-login" required value={newStaff.login} onChange={(e) => setNewStaff((s) => ({ ...s, login: e.target.value }))} />
                  </div>
                  <div className="field" style={{ marginBottom: 0 }}>
                    <label htmlFor="sf-pass">Password (min 8)</label>
                    <input id="sf-pass" type="password" minLength={8} required value={newStaff.password} onChange={(e) => setNewStaff((s) => ({ ...s, password: e.target.value }))} />
                  </div>
                  <div className="field" style={{ marginBottom: 0 }}>
                    <label htmlFor="sf-role">Role</label>
                    <select id="sf-role" value={newStaff.role} onChange={(e) => setNewStaff((s) => ({ ...s, role: e.target.value }))}>
                      <option value="GATEKEEPER">GATEKEEPER</option>
                      <option value="ADMIN">ADMIN</option>
                    </select>
                  </div>
                  <button type="submit" className="btn btn-primary">Create Staff</button>
                </div>
              </form>

              <form className="card" onSubmit={updateAssignment}>
                <div className="card-header"><h2>Assign Gatekeeper to Gate</h2></div>
                <div className="form-grid">
                  <div className="field" style={{ marginBottom: 0 }}>
                    <label htmlFor="as-acc">Gatekeeper</label>
                    <select id="as-acc" value={assignForm.accountId} onChange={(e) => setAssignForm((a) => ({ ...a, accountId: e.target.value }))}>
                      {staff.filter((x) => x.role === "GATEKEEPER").map((x) => (
                        <option key={x.id} value={x.id}>{x.login}</option>
                      ))}
                    </select>
                  </div>
                  <div className="field" style={{ marginBottom: 0 }}>
                    <label htmlFor="as-gate">Gate</label>
                    <select id="as-gate" value={assignForm.gateId} onChange={(e) => setAssignForm((a) => ({ ...a, gateId: e.target.value }))}>
                      {gates.map((g) => <option key={g.id} value={g.id}>{g.name}</option>)}
                    </select>
                  </div>
                  <div className="field" style={{ marginBottom: 0 }}>
                    <label htmlFor="as-active">State</label>
                    <select id="as-active" value={String(assignForm.active)} onChange={(e) => setAssignForm((a) => ({ ...a, active: e.target.value === "true" }))}>
                      <option value="true">Active</option>
                      <option value="false">Inactive</option>
                    </select>
                  </div>
                  <button type="submit" className="btn btn-accent">Save Assignment</button>
                </div>
              </form>

              <section className="card">
                <div className="table-wrap">
                  <table>
                    <thead>
                      <tr><th>Login</th><th>Role</th><th>Status</th><th>Created (IST)</th><th>Action</th></tr>
                    </thead>
                    <tbody>
                      {staff.map((st) => (
                        <tr key={st.id}>
                          <td className="cell-primary">{st.login}</td>
                          <td>{st.role}</td>
                          <td><StatusBadge status={st.status} /></td>
                          <td>{formatIst(st.created_at)}</td>
                          <td>
                            <button
                              type="button"
                              className={`btn btn-sm ${st.status === "ACTIVE" ? "btn-danger" : "btn-primary"}`}
                              onClick={() =>
                                setActionModal({
                                  title: `${st.status === "ACTIVE" ? "Suspend" : "Activate"} ${st.login}?`,
                                  path: `/api/v1/admin/staff/${st.id}/status`,
                                  method: "PATCH",
                                  body: { status: st.status === "ACTIVE" ? "SUSPENDED" : "ACTIVE" },
                                  successMessage: `Staff ${st.login} updated.`,
                                })
                              }
                            >
                              {st.status === "ACTIVE" ? "Suspend" : "Activate"}
                            </button>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </section>
            </>
          )}

          {tab === "offline" && (
            <section className="card">
              <div className="card-header"><h2>Offline Queue Events</h2></div>
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr><th>Direction</th><th>Local Outcome</th><th>Status</th><th>Reason</th><th>Occurred (IST)</th><th>Reconcile</th></tr>
                  </thead>
                  <tbody>
                    {offlineEvents.length === 0 ? (
                      <tr><td colSpan={6} className="empty-state">No offline events reported.</td></tr>
                    ) : (
                      offlineEvents.map((oe) => (
                        <tr key={oe.id}>
                          <td><StatusBadge status={oe.direction} /></td>
                          <td>{oe.local_outcome}</td>
                          <td><StatusBadge status={oe.reconciliation_status} /></td>
                          <td>{oe.reason}</td>
                          <td>{formatIst(oe.occurred_at)}</td>
                          <td>
                            <div className="row">
                              <button
                                type="button"
                                className="btn btn-primary btn-sm"
                                onClick={() =>
                                  setActionModal({
                                    title: "Mark offline event ACCEPTED?",
                                    path: `/api/v1/admin/offline-events/${oe.id}/reconcile`,
                                    method: "POST",
                                    body: { resolution: "ACCEPTED" },
                                    successMessage: "Offline event marked ACCEPTED.",
                                  })
                                }
                              >
                                Accept
                              </button>
                              <button
                                type="button"
                                className="btn btn-danger btn-sm"
                                onClick={() =>
                                  setActionModal({
                                    title: "Mark offline event REJECTED?",
                                    path: `/api/v1/admin/offline-events/${oe.id}/reconcile`,
                                    method: "POST",
                                    body: { resolution: "REJECTED" },
                                    successMessage: "Offline event marked REJECTED.",
                                  })
                                }
                              >
                                Reject
                              </button>
                            </div>
                          </td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
            </section>
          )}

          {tab === "audit" && (
            <section className="card">
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr><th>Time (IST)</th><th>Action</th><th>Entity</th><th>Request ID</th></tr>
                  </thead>
                  <tbody>
                    {audit.length === 0 ? (
                      <tr><td colSpan={4} className="empty-state">No audit records yet.</td></tr>
                    ) : (
                      audit.map((a) => (
                        <tr key={a.id}>
                          <td>{formatIst(a.occurred_at)}</td>
                          <td className="cell-primary">{a.action}</td>
                          <td>{a.entity_type}</td>
                          <td className="mono">{a.request_id}</td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
            </section>
          )}
        </main>
      </div>

      {selectedEvent && (
        <div
          className="drawer-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Entry / Exit Event Details"
          onClick={(e) => { if (e.target === e.currentTarget) setSelectedEvent(null); }}
        >
          <div className="drawer">
            <div className="card-header" style={{ marginBottom: 0 }}>
              <h2>Gate Event Details</h2>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setSelectedEvent(null)}>
                <IconClose size={16} />
                Close
              </button>
            </div>
            <div className="row">
              <StatusBadge status={selectedEvent.direction} />
              <StatusBadge status={selectedEvent.outcome} />
              {selectedEvent.visitState && <StatusBadge status={selectedEvent.visitState} />}
            </div>
            <div className="detail-grid">
              <div className="detail-item">
                <div className="detail-label">Server Time (IST)</div>
                <div className="detail-value">{formatIst(selectedEvent.receivedAt)}</div>
              </div>
              <div className="detail-item">
                <div className="detail-label">Source</div>
                <div className="detail-value">{selectedEvent.source}</div>
              </div>
              <div className="detail-item">
                <div className="detail-label">Vehicle Plate</div>
                <div className="detail-value">{selectedEvent.plateDisplay || "—"}</div>
              </div>
              <div className="detail-item">
                <div className="detail-label">Vehicle Type</div>
                <div className="detail-value">{selectedEvent.vehicleType || "—"}</div>
              </div>
              <div className="detail-item">
                <div className="detail-label">Exit Lock</div>
                <div className="detail-value">
                  {selectedEvent.exitLocked === true
                    ? `LOCKED (v${selectedEvent.lockVersion ?? 0})`
                    : selectedEvent.exitLocked === false
                      ? `UNLOCKED (v${selectedEvent.lockVersion ?? 0})`
                      : "—"}
                </div>
              </div>
              <div className="detail-item">
                <div className="detail-label">Owner Student ID</div>
                <div className="detail-value">{selectedEvent.ownerStudentNumber || "—"}</div>
              </div>
              <div className="detail-item">
                <div className="detail-label">Driver Name</div>
                <div className="detail-value">{selectedEvent.driverFullName || "Unknown"}</div>
              </div>
              <div className="detail-item">
                <div className="detail-label">Driver Student ID</div>
                <div className="detail-value">{selectedEvent.driverStudentNumber || "—"}</div>
              </div>
              <div className="detail-item">
                <div className="detail-label">Department / Branch</div>
                <div className="detail-value">
                  {selectedEvent.driverDepartment
                    ? `${selectedEvent.driverDepartment} / ${selectedEvent.driverBranch || "—"}`
                    : "—"}
                </div>
              </div>
              <div className="detail-item">
                <div className="detail-label">Gate</div>
                <div className="detail-value">{selectedEvent.gateName}</div>
              </div>
              <div className="detail-item">
                <div className="detail-label">Operator</div>
                <div className="detail-value">{selectedEvent.operatorLogin}</div>
              </div>
              <div className="detail-item">
                <div className="detail-label">Reason</div>
                <div className="detail-value">{REASON_LABELS[selectedEvent.reasonCode] || selectedEvent.reasonCode} ({selectedEvent.reasonCode})</div>
              </div>
              <div className="detail-item">
                <div className="detail-label">Visit Entered</div>
                <div className="detail-value">{formatIst(selectedEvent.visitEnteredAt)}</div>
              </div>
              <div className="detail-item">
                <div className="detail-label">Visit Exited</div>
                <div className="detail-value">{formatIst(selectedEvent.visitExitedAt)}</div>
              </div>
            </div>
            <div className="detail-item">
              <div className="detail-label">Event Key (No raw UID stored)</div>
              <div className="detail-value mono">{selectedEvent.eventKey}</div>
            </div>
          </div>
        </div>
      )}

      {actionModal && (
        <div
          className="modal-backdrop"
          role="dialog"
          aria-modal="true"
          onClick={(e) => { if (e.target === e.currentTarget) setActionModal(null); }}
        >
          <form className="modal" onSubmit={submitReasonAction}>
            <h2>{actionModal.title}</h2>
            <div className="field" style={{ marginTop: 12 }}>
              <label htmlFor="reason-input">Audit Reason (required)</label>
              <input
                id="reason-input"
                autoFocus
                required
                minLength={3}
                value={actionReason}
                onChange={(e) => setActionReason(e.target.value)}
              />
            </div>
            <div className="row" style={{ justifyContent: "flex-end" }}>
              <button type="button" className="btn btn-secondary" onClick={() => setActionModal(null)}>Cancel</button>
              <button type="submit" className="btn btn-danger">Confirm</button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
