import { useCallback, useEffect, useState } from "react";
import { StatusBadge } from "./components/StatusBadge.jsx";
import { apiFetch, formatIst } from "./services/api.js";

const NAV_ITEMS = [
  ["overview", "Overview"],
  ["students", "Students"],
  ["vehicles", "Vehicles"],
  ["visits", "Visits"],
  ["gates", "Gates & Devices"],
  ["staff", "Staff"],
  ["offline", "Offline / Exceptions"],
  ["audit", "Audit Log"],
];

export function App() {
  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(true);
  const [csrfToken, setCsrfToken] = useState("");
  const [tab, setTab] = useState("overview");
  const [loginForm, setLoginForm] = useState({ login: "", password: "" });
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const [students, setStudents] = useState([]);
  const [vehicles, setVehicles] = useState([]);
  const [visits, setVisits] = useState([]);
  const [gates, setGates] = useState([]);
  const [devices, setDevices] = useState([]);
  const [staff, setStaff] = useState([]);
  const [offlineEvents, setOfflineEvents] = useState([]);
  const [exceptionsInfo, setExceptionsInfo] = useState({ offlineExceptionsEnabled: false, items: [] });
  const [audit, setAudit] = useState([]);

  const [newGateName, setNewGateName] = useState("");
  const [newDevice, setNewDevice] = useState({ type: "ANDROID", identifier: "", gateId: "" });
  const [newStaff, setNewStaff] = useState({ login: "", password: "", role: "GATEKEEPER" });
  const [assignForm, setAssignForm] = useState({ gateId: "", accountId: "", active: true });
  const [searchQuery, setSearchQuery] = useState("");
  const [actionModal, setActionModal] = useState(null);
  const [actionReason, setActionReason] = useState("");

  const loadAll = useCallback(async () => {
    const [st, ve, vi, ga, de, sf, oe, ex, au] = await Promise.all([
      apiFetch("/api/v1/admin/students"),
      apiFetch("/api/v1/admin/vehicles"),
      apiFetch("/api/v1/admin/visits"),
      apiFetch("/api/v1/admin/gates"),
      apiFetch("/api/v1/admin/devices"),
      apiFetch("/api/v1/admin/staff"),
      apiFetch("/api/v1/admin/offline-events"),
      apiFetch("/api/v1/admin/exceptions"),
      apiFetch("/api/v1/admin/audit"),
    ]);
    setStudents(st.items);
    setVehicles(ve.items);
    setVisits(vi.items);
    setGates(ga.items);
    setDevices(de.items);
    setStaff(sf.items);
    setOfflineEvents(oe.items);
    setExceptionsInfo(ex);
    setAudit(au.items);
    if (ga.items.length > 0) {
      setNewDevice((d) => (d.gateId ? d : { ...d, gateId: ga.items[0].id }));
      setAssignForm((a) => (a.gateId ? a : { ...a, gateId: ga.items[0].id }));
    }
    const gks = sf.items.filter((x) => x.role === "GATEKEEPER");
    if (gks.length > 0) {
      setAssignForm((a) => (a.accountId ? a : { ...a, accountId: gks[0].id }));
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
      setError(`${err.code}: ${err.message}`);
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
      setError(`${err.code}: ${err.message}`);
    }
  };

  const enrollDevice = async (e) => {
    e.preventDefault();
    setError("");
    try {
      await apiFetch("/api/v1/admin/devices", { method: "POST", csrfToken, body: newDevice });
      setNewDevice((d) => ({ ...d, identifier: "" }));
      setNotice("Device enrolled.");
      await loadAll();
    } catch (err) {
      setError(`${err.code}: ${err.message}`);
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
      setError(`${err.code}: ${err.message}`);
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
      setError(`${err.code}: ${err.message}`);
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
      setError(`${err.code}: ${err.message}`);
    }
  };

  if (loading) return <div className="content">Loading Admin Dashboard...</div>;

  if (!user) {
    return (
      <div className="auth-wrap">
        <form className="card" onSubmit={handleLogin}>
          <div style={{ textAlign: "center", marginBottom: 16 }}>
            <img src="/logo.webp" alt="GaadiAdda" style={{ height: 44 }} />
            <div style={{ fontWeight: 700, marginTop: 4 }}>College Edition — Admin Dashboard</div>
          </div>
          {error && <div className="banner banner-error" role="alert">{error}</div>}
          <label htmlFor="admin-login">Admin Username</label>
          <input id="admin-login" required value={loginForm.login} onChange={(e) => setLoginForm((f) => ({ ...f, login: e.target.value }))} />
          <label htmlFor="admin-pass">Password</label>
          <input id="admin-pass" type="password" required value={loginForm.password} onChange={(e) => setLoginForm((f) => ({ ...f, password: e.target.value }))} />
          <button type="submit" className="btn btn-primary" style={{ width: "100%" }}>Sign In</button>
        </form>
      </div>
    );
  }

  const openVisitsCount = visits.filter((v) => v.state === "OPEN").length;
  const conflictsCount = offlineEvents.filter((o) => o.reconciliation_status === "CONFLICT" || o.reconciliation_status === "PENDING").length;

  return (
    <div className="layout">
      <aside className="sidebar">
        <div className="brand-box">
          <img src="/logo.webp" alt="GaadiAdda" />
          <small>College Edition Admin</small>
        </div>
        {NAV_ITEMS.map(([key, label]) => (
          <button
            key={key}
            type="button"
            className={`side-btn ${tab === key ? "active" : ""}`}
            onClick={() => setTab(key)}
          >
            {label}
          </button>
        ))}
        <button type="button" className="side-btn" style={{ marginTop: "auto" }} onClick={handleLogout}>
          Sign Out
        </button>
      </aside>

      <main className="content">
        <div className="row" style={{ justifyContent: "space-between", marginBottom: 16 }}>
          <h1>{NAV_ITEMS.find(([k]) => k === tab)?.[1]}</h1>
          <button type="button" className="btn btn-secondary" onClick={loadAll}>Refresh</button>
        </div>

        {notice && <div className="banner banner-success" role="status">{notice}</div>}
        {error && <div className="banner banner-error" role="alert">{error}</div>}
        {!exceptionsInfo.offlineExceptionsEnabled && (
          <div className="banner banner-warning">
            Option D Safety Gate: Manual offline exit exceptions are DISABLED until approved college SOP is signed off.
          </div>
        )}

        {tab === "overview" && (
          <div className="kpi-grid">
            <div className="card"><div className="kpi-value">{openVisitsCount}</div><div className="kpi-label">Active (OPEN) Visits</div></div>
            <div className="card"><div className="kpi-value">{students.length}</div><div className="kpi-label">Students (loaded)</div></div>
            <div className="card"><div className="kpi-value">{vehicles.length}</div><div className="kpi-label">Vehicles (loaded)</div></div>
            <div className="card"><div className="kpi-value">{conflictsCount}</div><div className="kpi-label">Offline Pending / Conflicts</div></div>
          </div>
        )}

        {tab === "students" && (
          <div className="card table-wrap">
            <label htmlFor="st-search">Filter by Student ID or Name</label>
            <input id="st-search" value={searchQuery} onChange={(e) => setSearchQuery(e.target.value)} />
            <table>
              <thead><tr><th>Student ID</th><th>Name</th><th>Dept / Branch</th><th>RFID</th><th>Status</th><th>Action</th></tr></thead>
              <tbody>
                {students
                  .filter((s) => {
                    const q = searchQuery.trim().toLowerCase();
                    return !q || s.studentNumber.toLowerCase().includes(q) || s.fullName.toLowerCase().includes(q);
                  })
                  .map((s) => (
                  <tr key={s.id}>
                    <td>{s.studentNumber}</td>
                    <td>{s.fullName}</td>
                    <td>{s.department} / {s.branch}</td>
                    <td>{s.cardLinked ? "Linked" : "Unlinked"}</td>
                    <td><StatusBadge status={s.status} /></td>
                    <td>
                      {s.status === "ACTIVE" ? (
                        <button
                          type="button"
                          className="btn btn-danger"
                          onClick={() => setActionModal({
                            title: `Suspend ${s.studentNumber}?`,
                            path: `/api/v1/admin/students/${s.id}/status`,
                            method: "PATCH",
                            body: { status: "SUSPENDED" },
                            successMessage: `Student ${s.studentNumber} suspended.`,
                          })}
                        >
                          Suspend
                        </button>
                      ) : s.status === "SUSPENDED" ? (
                        <button
                          type="button"
                          className="btn btn-primary"
                          onClick={() => setActionModal({
                            title: `Reactivate ${s.studentNumber}?`,
                            path: `/api/v1/admin/students/${s.id}/status`,
                            method: "PATCH",
                            body: { status: "ACTIVE" },
                            successMessage: `Student ${s.studentNumber} reactivated.`,
                          })}
                        >
                          Reactivate
                        </button>
                      ) : "Needs gate link"}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {tab === "vehicles" && (
          <div className="card table-wrap">
            <p>Read-only lock status. Admins cannot override or edit owner exit locks.</p>
            <table>
              <thead><tr><th>Plate</th><th>Owner ID</th><th>Type</th><th>Exit Lock</th><th>On Campus</th><th>Status</th></tr></thead>
              <tbody>
                {vehicles.map((v) => (
                  <tr key={v.id}>
                    <td><strong>{v.plateDisplay}</strong></td>
                    <td>{v.ownerStudentNumber}</td>
                    <td>{v.type || "—"}</td>
                    <td><StatusBadge status={v.exitLocked ? "LOCKED" : "UNLOCKED"} /></td>
                    <td><StatusBadge status={v.hasOpenVisit ? "OPEN" : "CLOSED"} /></td>
                    <td><StatusBadge status={v.status} /></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {tab === "visits" && (
          <div className="card table-wrap">
            <table>
              <thead><tr><th>Plate</th><th>State</th><th>Entry Student</th><th>Entry Gate</th><th>Entered</th><th>Exit Student</th><th>Exited</th></tr></thead>
              <tbody>
                {visits.length === 0 ? (
                  <tr><td colSpan={7}>No visits yet.</td></tr>
                ) : visits.map((v) => (
                  <tr key={v.id}>
                    <td>{v.plateDisplay}</td>
                    <td><StatusBadge status={v.state} /></td>
                    <td>{v.entryStudentNumber}</td>
                    <td>{v.entryGateName}</td>
                    <td>{formatIst(v.enteredAt)}</td>
                    <td>{v.exitStudentNumber || "—"}</td>
                    <td>{formatIst(v.exitedAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {tab === "gates" && (
          <>
            <form className="card row" onSubmit={createGate}>
              <div style={{ flex: 1 }}>
                <label htmlFor="gate-name">New Gate Name</label>
                <input id="gate-name" required value={newGateName} onChange={(e) => setNewGateName(e.target.value)} />
              </div>
              <button type="submit" className="btn btn-primary">Add Gate</button>
            </form>
            <div className="card table-wrap">
              <h3>Gates</h3>
              <table>
                <thead><tr><th>Name</th><th>Status</th></tr></thead>
                <tbody>{gates.map((g) => <tr key={g.id}><td>{g.name}</td><td><StatusBadge status={g.active ? "ACTIVE" : "SUSPENDED"} /></td></tr>)}</tbody>
              </table>
            </div>
            <div className="card table-wrap">
              <h3>Devices</h3>
              <form className="row" onSubmit={enrollDevice} style={{ marginBottom: 12 }}>
                <div style={{ flex: 2 }}>
                  <label htmlFor="dev-id">Device Identifier</label>
                  <input id="dev-id" required value={newDevice.identifier} onChange={(e) => setNewDevice((d) => ({ ...d, identifier: e.target.value }))} />
                </div>
                <div style={{ flex: 1 }}>
                  <label htmlFor="dev-type">Type</label>
                  <select id="dev-type" value={newDevice.type} onChange={(e) => setNewDevice((d) => ({ ...d, type: e.target.value }))}>
                    <option value="ANDROID">ANDROID</option>
                    <option value="READER">READER</option>
                  </select>
                </div>
                <div style={{ flex: 1 }}>
                  <label htmlFor="dev-gate">Gate</label>
                  <select id="dev-gate" value={newDevice.gateId} onChange={(e) => setNewDevice((d) => ({ ...d, gateId: e.target.value }))}>
                    {gates.map((g) => <option key={g.id} value={g.id}>{g.name}</option>)}
                  </select>
                </div>
                <button type="submit" className="btn btn-primary">Enroll Device</button>
              </form>
              <table>
                <thead><tr><th>Identifier</th><th>Type</th><th>Gate</th><th>Status</th><th>Action</th></tr></thead>
                <tbody>
                  {devices.map((d) => (
                    <tr key={d.id}>
                      <td>{d.device_identifier}</td>
                      <td>{d.type}</td>
                      <td>{d.gate_name}</td>
                      <td><StatusBadge status={d.status} /></td>
                      <td>
                        <button
                          type="button"
                          className={`btn ${d.status === "ACTIVE" ? "btn-danger" : "btn-primary"}`}
                          onClick={() => setActionModal({
                            title: `${d.status === "ACTIVE" ? "Revoke" : "Reactivate"} ${d.device_identifier}?`,
                            path: `/api/v1/admin/devices/${d.id}/status`,
                            method: "PATCH",
                            body: { status: d.status === "ACTIVE" ? "REVOKED" : "ACTIVE" },
                            successMessage: `Device ${d.device_identifier} updated.`,
                          })}
                        >
                          {d.status === "ACTIVE" ? "Revoke" : "Activate"}
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </>
        )}

        {tab === "staff" && (
          <>
            <form className="card" onSubmit={provisionStaff}>
              <h3>Provision Staff Account</h3>
              <div className="row" style={{ alignItems: "flex-end" }}>
                <div style={{ flex: 1 }}>
                  <label htmlFor="sf-login">Login</label>
                  <input id="sf-login" required value={newStaff.login} onChange={(e) => setNewStaff((s) => ({ ...s, login: e.target.value }))} />
                </div>
                <div style={{ flex: 1 }}>
                  <label htmlFor="sf-pass">Password (min 8)</label>
                  <input id="sf-pass" type="password" minLength={8} required value={newStaff.password} onChange={(e) => setNewStaff((s) => ({ ...s, password: e.target.value }))} />
                </div>
                <div style={{ flex: 1 }}>
                  <label htmlFor="sf-role">Role</label>
                  <select id="sf-role" value={newStaff.role} onChange={(e) => setNewStaff((s) => ({ ...s, role: e.target.value }))}>
                    <option value="GATEKEEPER">GATEKEEPER</option>
                    <option value="ADMIN">ADMIN</option>
                  </select>
                </div>
                <button type="submit" className="btn btn-primary" style={{ marginBottom: 12 }}>Create Staff</button>
              </div>
            </form>
            <form className="card" onSubmit={updateAssignment}>
              <h3>Assign Gatekeeper to Gate</h3>
              <div className="row" style={{ alignItems: "flex-end" }}>
                <div style={{ flex: 1 }}>
                  <label htmlFor="as-acc">Gatekeeper</label>
                  <select id="as-acc" value={assignForm.accountId} onChange={(e) => setAssignForm((a) => ({ ...a, accountId: e.target.value }))}>
                    {staff.filter((x) => x.role === "GATEKEEPER").map((x) => <option key={x.id} value={x.id}>{x.login}</option>)}
                  </select>
                </div>
                <div style={{ flex: 1 }}>
                  <label htmlFor="as-gate">Gate</label>
                  <select id="as-gate" value={assignForm.gateId} onChange={(e) => setAssignForm((a) => ({ ...a, gateId: e.target.value }))}>
                    {gates.map((g) => <option key={g.id} value={g.id}>{g.name}</option>)}
                  </select>
                </div>
                <div style={{ flex: 1 }}>
                  <label htmlFor="as-active">State</label>
                  <select id="as-active" value={String(assignForm.active)} onChange={(e) => setAssignForm((a) => ({ ...a, active: e.target.value === "true" }))}>
                    <option value="true">Active</option>
                    <option value="false">Inactive</option>
                  </select>
                </div>
                <button type="submit" className="btn btn-accent" style={{ marginBottom: 12 }}>Save Assignment</button>
              </div>
            </form>
            <div className="card table-wrap">
              <table>
                <thead><tr><th>Login</th><th>Role</th><th>Status</th><th>Created</th><th>Action</th></tr></thead>
                <tbody>
                  {staff.map((st) => (
                    <tr key={st.id}>
                      <td>{st.login}</td>
                      <td>{st.role}</td>
                      <td><StatusBadge status={st.status} /></td>
                      <td>{formatIst(st.created_at)}</td>
                      <td>
                        <button
                          type="button"
                          className={`btn ${st.status === "ACTIVE" ? "btn-danger" : "btn-primary"}`}
                          onClick={() => setActionModal({
                            title: `${st.status === "ACTIVE" ? "Suspend" : "Activate"} ${st.login}?`,
                            path: `/api/v1/admin/staff/${st.id}/status`,
                            method: "PATCH",
                            body: { status: st.status === "ACTIVE" ? "SUSPENDED" : "ACTIVE" },
                            successMessage: `Staff ${st.login} updated.`,
                          })}
                        >
                          {st.status === "ACTIVE" ? "Suspend" : "Activate"}
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </>
        )}

        {tab === "offline" && (
          <div className="card table-wrap">
            <h3>Offline Queue Events</h3>
            <table>
              <thead><tr><th>Direction</th><th>Local Outcome</th><th>Status</th><th>Reason</th><th>Occurred</th><th>Reconcile</th></tr></thead>
              <tbody>
                {offlineEvents.length === 0 ? (
                  <tr><td colSpan={6}>No offline events reported.</td></tr>
                ) : offlineEvents.map((oe) => (
                  <tr key={oe.id}>
                    <td>{oe.direction}</td>
                    <td>{oe.local_outcome}</td>
                    <td><StatusBadge status={oe.reconciliation_status} /></td>
                    <td>{oe.reason}</td>
                    <td>{formatIst(oe.occurred_at)}</td>
                    <td>
                      <div className="row">
                        <button
                          type="button"
                          className="btn btn-primary"
                          onClick={() => setActionModal({
                            title: "Mark offline event ACCEPTED?",
                            path: `/api/v1/admin/offline-events/${oe.id}/reconcile`,
                            method: "POST",
                            body: { resolution: "ACCEPTED" },
                            successMessage: "Offline event marked ACCEPTED.",
                          })}
                        >
                          Accept
                        </button>
                        <button
                          type="button"
                          className="btn btn-danger"
                          onClick={() => setActionModal({
                            title: "Mark offline event REJECTED?",
                            path: `/api/v1/admin/offline-events/${oe.id}/reconcile`,
                            method: "POST",
                            body: { resolution: "REJECTED" },
                            successMessage: "Offline event marked REJECTED.",
                          })}
                        >
                          Reject
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        {tab === "audit" && (
          <div className="card table-wrap">
            <table>
              <thead><tr><th>Time</th><th>Action</th><th>Entity</th><th>Request ID</th></tr></thead>
              <tbody>
                {audit.map((a) => (
                  <tr key={a.id}>
                    <td>{formatIst(a.occurred_at)}</td>
                    <td><strong>{a.action}</strong></td>
                    <td>{a.entity_type}</td>
                    <td style={{ fontFamily: "monospace", fontSize: "0.78rem" }}>{a.request_id}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </main>

      {actionModal && (
        <div className="modal-backdrop" role="dialog" aria-modal="true">
          <form className="modal" onSubmit={submitReasonAction}>
            <h2>{actionModal.title}</h2>
            <label htmlFor="reason-input">Audit Reason (required)</label>
            <input id="reason-input" required minLength={3} value={actionReason} onChange={(e) => setActionReason(e.target.value)} />
            <div className="row">
              <button type="button" className="btn btn-secondary" onClick={() => setActionModal(null)}>Cancel</button>
              <button type="submit" className="btn btn-danger">Confirm</button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
