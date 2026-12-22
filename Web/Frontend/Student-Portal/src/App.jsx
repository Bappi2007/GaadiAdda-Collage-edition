import { useCallback, useEffect, useState } from "react";
import { StatusBadge } from "./components/StatusBadge.jsx";
import { apiFetch, formatIst } from "./services/api.js";

function RegistrationStepper({ initialMode = "STUDENT", onDone, onCancel }) {
  const [memberType, setMemberType] = useState(initialMode); // STUDENT | FACULTY
  const [step, setStep] = useState(1);
  const [form, setForm] = useState({
    name: "",
    studentNumber: "",
    mobileNumber: "",
    department: "",
    branch: "",
    academicYear: "1",
    semester: "1",
    login: "",
    password: "",
    vehicles: [{ plate: "", type: "BIKE" }],
  });
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  const isFaculty = memberType === "FACULTY";
  const update = (k, v) => setForm((f) => ({ ...f, [k]: v }));

  const switchMode = (nextMode) => {
    setMemberType(nextMode);
    setError("");
    setStep(1);
  };

  const isValidMobile = (val) => {
    const cleaned = String(val || "").trim().replace(/[\s\-()]/g, "").replace(/^\+/, "");
    return /^[0-9]{10,15}$/.test(cleaned);
  };

  const goToStep2 = () => {
    setError("");
    if (form.name.trim().length < 2) {
      setError("Please enter your full name (at least 2 characters).");
      return;
    }
    if (!isFaculty && form.studentNumber.trim().length < 3) {
      setError("Please enter a valid Student ID (min 3 characters).");
      return;
    }
    if (!isValidMobile(form.mobileNumber)) {
      setError("Please enter a valid Mobile Number (10–15 digits).");
      return;
    }
    if (form.department.trim().length < 2) {
      setError("Please enter your department.");
      return;
    }
    if (!isFaculty && form.branch.trim().length < 2) {
      setError("Please enter your branch or course.");
      return;
    }
    setStep(2);
  };

  const goToStep3 = () => {
    setError("");
    if (form.login.trim().length < 3) {
      setError("Login username must be at least 3 characters.");
      return;
    }
    if (form.password.length < 8) {
      setError("Password must be at least 8 characters.");
      return;
    }
    setStep(3);
  };

  const submit = async (e) => {
    e.preventDefault();
    setError("");
    setBusy(true);
    try {
      const vehicles = form.vehicles.filter((v) => v.plate.trim().length > 0);
      if (isFaculty && vehicles.length === 0) {
        setError("Please enter at least one vehicle license plate.");
        setBusy(false);
        return;
      }
      const payload = isFaculty
        ? {
            memberType: "FACULTY",
            name: form.name.trim(),
            mobileNumber: form.mobileNumber.trim(),
            department: form.department.trim(),
            login: form.login.trim(),
            password: form.password,
            vehicles,
          }
        : {
            memberType: "STUDENT",
            name: form.name.trim(),
            studentNumber: form.studentNumber.trim(),
            mobileNumber: form.mobileNumber.trim(),
            department: form.department.trim(),
            branch: form.branch.trim(),
            academicYear: Number(form.academicYear),
            semester: Number(form.semester),
            login: form.login.trim(),
            password: form.password,
            vehicles,
          };
      await apiFetch("/api/v1/auth/register", {
        method: "POST",
        body: payload,
      });
      onDone(memberType);
    } catch (err) {
      setError(`${err.code}: ${err.message}`);
    } finally {
      setBusy(false);
    }
  };

  return (
    <form className="card" onSubmit={submit}>
      <h2>{isFaculty ? "Faculty Registration" : "Student Registration"}</h2>
      <p>
        {isFaculty
          ? "Register your name, department, and vehicle details. Awaits in-person gatekeeper RFID verification."
          : "One-time registration. Account awaits in-person gatekeeper RFID verification."}
      </p>

      <div className="role-toggle" role="group" aria-label="Registration Type">
        <button
          type="button"
          className={`role-option ${!isFaculty ? "active" : ""}`}
          aria-pressed={!isFaculty}
          onClick={() => switchMode("STUDENT")}
        >
          Student
        </button>
        <button
          type="button"
          className={`role-option ${isFaculty ? "active" : ""}`}
          aria-pressed={isFaculty}
          onClick={() => switchMode("FACULTY")}
        >
          Faculty
        </button>
      </div>

      <div className="stepper" role="list">
        <div className={`step-pill ${step === 1 ? "current" : ""}`}>1. {isFaculty ? "Details" : "Identity"}</div>
        <div className={`step-pill ${step === 2 ? "current" : ""}`}>2. Account</div>
        <div className={`step-pill ${step === 3 ? "current" : ""}`}>3. Vehicles</div>
      </div>
      {error && <div className="banner banner-error" role="alert">{error}</div>}

      {step === 1 && (
        <>
          <label htmlFor="reg-name">Full Name</label>
          <input id="reg-name" required value={form.name} onChange={(e) => update("name", e.target.value)} />
          {!isFaculty && (
            <>
              <label htmlFor="reg-num">Student ID</label>
              <input id="reg-num" required value={form.studentNumber} onChange={(e) => update("studentNumber", e.target.value)} />
            </>
          )}
          <label htmlFor="reg-mobile">Mobile Number</label>
          <input
            id="reg-mobile"
            type="tel"
            inputMode="tel"
            autoComplete="tel"
            required
            placeholder="e.g. 9876543210"
            value={form.mobileNumber}
            onChange={(e) => update("mobileNumber", e.target.value)}
          />
          {isFaculty && (
            <p className="field-hint">Used by the gatekeeper to look up and link your RFID card at the gate.</p>
          )}
          <label htmlFor="reg-dept">Department</label>
          <input id="reg-dept" required placeholder={isFaculty ? "e.g. Computer Science" : ""} value={form.department} onChange={(e) => update("department", e.target.value)} />
          {!isFaculty && (
            <>
              <label htmlFor="reg-branch">Branch / Course</label>
              <input id="reg-branch" required value={form.branch} onChange={(e) => update("branch", e.target.value)} />
              <div className="row">
                <div style={{ flex: 1 }}>
                  <label htmlFor="reg-year">Academic Year</label>
                  <input id="reg-year" type="number" min="1" max="8" required value={form.academicYear} onChange={(e) => update("academicYear", e.target.value)} />
                </div>
                <div style={{ flex: 1 }}>
                  <label htmlFor="reg-sem">Semester</label>
                  <input id="reg-sem" type="number" min="1" max="16" required value={form.semester} onChange={(e) => update("semester", e.target.value)} />
                </div>
              </div>
            </>
          )}
          <div className="row">
            <button type="button" className="btn btn-secondary" onClick={onCancel}>Back to Login</button>
            <button type="button" className="btn btn-primary" onClick={goToStep2}>Next: Account</button>
          </div>
        </>
      )}

      {step === 2 && (
        <>
          <label htmlFor="reg-login">Login Username</label>
          <input id="reg-login" required value={form.login} onChange={(e) => update("login", e.target.value)} />
          <label htmlFor="reg-pass">Password (min 8 chars)</label>
          <input id="reg-pass" type="password" minLength={8} required value={form.password} onChange={(e) => update("password", e.target.value)} />
          <div className="row">
            <button type="button" className="btn btn-secondary" onClick={() => setStep(1)}>Back</button>
            <button type="button" className="btn btn-primary" onClick={goToStep3}>Next: Vehicles</button>
          </div>
        </>
      )}

      {step === 3 && (
        <>
          {form.vehicles.map((v, idx) => (
            <div key={idx} className="row" style={{ alignItems: "flex-end" }}>
              <div style={{ flex: 2 }}>
                <label htmlFor={`veh-plate-${idx}`}>Vehicle Plate #{idx + 1}</label>
                <input
                  id={`veh-plate-${idx}`}
                  required={isFaculty && idx === 0}
                  placeholder="e.g. MH12AB1234"
                  value={v.plate}
                  onChange={(e) => {
                    const next = [...form.vehicles];
                    next[idx] = { ...next[idx], plate: e.target.value };
                    update("vehicles", next);
                  }}
                />
              </div>
              <div style={{ flex: 1 }}>
                <label htmlFor={`veh-type-${idx}`}>Type</label>
                <select
                  id={`veh-type-${idx}`}
                  value={v.type}
                  onChange={(e) => {
                    const next = [...form.vehicles];
                    next[idx] = { ...next[idx], type: e.target.value };
                    update("vehicles", next);
                  }}
                >
                  <option value="BIKE">Bike / Scooter</option>
                  <option value="CAR">Car</option>
                </select>
              </div>
              {form.vehicles.length > 1 && (
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  style={{ marginBottom: 16 }}
                  onClick={() => update("vehicles", form.vehicles.filter((_, i) => i !== idx))}
                >
                  Remove
                </button>
              )}
            </div>
          ))}
          <button
            type="button"
            className="btn btn-secondary"
            style={{ marginBottom: 16 }}
            onClick={() => update("vehicles", [...form.vehicles, { plate: "", type: "BIKE" }])}
          >
            + Add Another Vehicle
          </button>
          <div className="row">
            <button type="button" className="btn btn-secondary" onClick={() => setStep(2)}>Back</button>
            <button type="submit" className="btn btn-accent" disabled={busy}>
              {busy ? "Submitting..." : isFaculty ? "Complete Faculty Registration" : "Complete Registration"}
            </button>
          </div>
        </>
      )}
    </form>
  );
}

export function App() {
  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(true);
  const [csrfToken, setCsrfToken] = useState("");
  const [view, setView] = useState("login"); // login | register | register-faculty
  const [tab, setTab] = useState("overview");
  const [loginForm, setLoginForm] = useState({ login: "", password: "" });
  const [notice, setNotice] = useState("");
  const [error, setError] = useState("");

  const [profile, setProfile] = useState(null);
  const [vehicles, setVehicles] = useState([]);
  const [visits, setVisits] = useState([]);
  const [sharesByVehicle, setSharesByVehicle] = useState({});
  const [newVehicle, setNewVehicle] = useState({ plate: "", type: "BIKE" });
  const [shareForm, setShareForm] = useState({ vehicleId: "", recipientStudentNumber: "", mode: "PERMANENT", startsAt: "", endsAt: "" });
  const [lockModal, setLockModal] = useState(null);

  const loadStudentData = useCallback(async () => {
    const [p, v, h] = await Promise.all([
      apiFetch("/api/v1/students/me"),
      apiFetch("/api/v1/vehicles"),
      apiFetch("/api/v1/students/me/visits"),
    ]);
    setProfile(p);
    setVehicles(v.items);
    setVisits(h.items);
    const owned = v.items.filter((x) => x.accessType === "OWNER");
    if (owned.length > 0) {
      setShareForm((s) => (s.vehicleId ? s : { ...s, vehicleId: owned[0].id }));
      const shareEntries = await Promise.all(
        owned.map(async (ov) => [ov.id, (await apiFetch(`/api/v1/vehicles/${ov.id}/shares`)).items])
      );
      setSharesByVehicle(Object.fromEntries(shareEntries));
    }
  }, []);

  useEffect(() => {
    apiFetch("/api/v1/me")
      .then((me) => {
        if (me.role !== "STUDENT") {
          setError("Please sign in with a Student account.");
          return;
        }
        setUser(me);
        return loadStudentData();
      })
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [loadStudentData]);

  const handleLogin = async (e) => {
    e.preventDefault();
    setError("");
    setNotice("");
    try {
      const data = await apiFetch("/api/v1/auth/login", {
        method: "POST",
        body: { login: loginForm.login, password: loginForm.password, clientType: "web" },
      });
      if (data.user.role !== "STUDENT") {
        setError("This portal is for Students only.");
        return;
      }
      setCsrfToken(data.csrfToken || "");
      setUser(data.user);
      await loadStudentData();
    } catch (err) {
      setError(`${err.code}: ${err.message}`);
    }
  };

  const handleLogout = async () => {
    await apiFetch("/api/v1/auth/logout", { method: "POST", csrfToken }).catch(() => {});
    setUser(null);
    setProfile(null);
    setVehicles([]);
    setVisits([]);
    setCsrfToken("");
  };

  const confirmLockToggle = async () => {
    if (!lockModal) return;
    setError("");
    try {
      await apiFetch(`/api/v1/vehicles/${lockModal.id}/lock`, {
        method: "PUT",
        csrfToken,
        body: { locked: !lockModal.exitLocked, expectedVersion: lockModal.lockVersion },
      });
      setNotice(`Vehicle ${lockModal.plateDisplay} is now ${!lockModal.exitLocked ? "LOCKED" : "UNLOCKED"}.`);
      setLockModal(null);
      await loadStudentData();
    } catch (err) {
      setError(`${err.code}: ${err.message}`);
      setLockModal(null);
    }
  };

  const addVehicle = async (e) => {
    e.preventDefault();
    setError("");
    try {
      await apiFetch("/api/v1/vehicles", { method: "POST", csrfToken, body: newVehicle });
      setNewVehicle({ plate: "", type: "BIKE" });
      setNotice("Vehicle added.");
      await loadStudentData();
    } catch (err) {
      setError(`${err.code}: ${err.message}`);
    }
  };

  const grantShare = async (e) => {
    e.preventDefault();
    setError("");
    try {
      const startsAt = shareForm.startsAt ? new Date(shareForm.startsAt).toISOString() : new Date().toISOString();
      const endsAt = shareForm.mode === "TEMPORARY" && shareForm.endsAt ? new Date(shareForm.endsAt).toISOString() : null;
      await apiFetch(`/api/v1/vehicles/${shareForm.vehicleId}/shares`, {
        method: "POST",
        csrfToken,
        body: { recipientStudentNumber: shareForm.recipientStudentNumber, startsAt, endsAt },
      });
      setShareForm((s) => ({ ...s, recipientStudentNumber: "", startsAt: "", endsAt: "" }));
      setNotice("Vehicle share granted.");
      await loadStudentData();
    } catch (err) {
      setError(`${err.code}: ${err.message}`);
    }
  };

  const revokeShare = async (vehicleId, shareId) => {
    setError("");
    try {
      await apiFetch(`/api/v1/vehicles/${vehicleId}/shares/${shareId}`, {
        method: "DELETE",
        csrfToken,
      });
      setNotice("Share revoked.");
      await loadStudentData();
    } catch (err) {
      setError(`${err.code}: ${err.message}`);
    }
  };

  if (loading) {
    return <main className="main"><div className="card">Loading Student Portal...</div></main>;
  }

  if (!user) {
    return (
      <div className="app-shell">
        <header className="topbar">
          <div className="brand">
            <img src="/logo.webp" alt="GaadiAdda" />
            <span className="brand-subtitle">College Edition — Student Portal</span>
          </div>
        </header>
        <div className="auth-wrap">
          {notice && <div className="banner banner-success" role="status">{notice}</div>}
          {error && <div className="banner banner-error" role="alert">{error}</div>}
          {view === "register" || view === "register-faculty" ? (
            <RegistrationStepper
              initialMode={view === "register-faculty" ? "FACULTY" : "STUDENT"}
              onCancel={() => setView("login")}
              onDone={(registeredType) => {
                setView("login");
                setNotice(
                  registeredType === "FACULTY"
                    ? "Faculty registration submitted. Please sign in and visit a campus gate for RFID verification."
                    : "Registration submitted. Please sign in and visit a campus gate for RFID verification."
                );
              }}
            />
          ) : (
            <form className="card" onSubmit={handleLogin}>
              <h1>Student &amp; Faculty Sign In</h1>
              <p>Access your vehicles, sharing rules, exit lock, and campus visit history.</p>
              <label htmlFor="login-user">Login Username</label>
              <input id="login-user" required value={loginForm.login} onChange={(e) => setLoginForm((f) => ({ ...f, login: e.target.value }))} />
              <label htmlFor="login-pass">Password</label>
              <input id="login-pass" type="password" required value={loginForm.password} onChange={(e) => setLoginForm((f) => ({ ...f, password: e.target.value }))} />
              <div className="row">
                <button type="submit" className="btn btn-primary" style={{ flex: 1 }}>Sign In</button>
              </div>
              <div className="row" style={{ marginTop: 12 }}>
                <button type="button" className="btn btn-accent" style={{ flex: 1 }} onClick={() => { setError(""); setView("register"); }}>
                  Register Student
                </button>
                <button type="button" className="btn btn-secondary" style={{ flex: 1 }} onClick={() => { setError(""); setView("register-faculty"); }}>
                  Register Faculty
                </button>
              </div>
            </form>
          )}
        </div>
        <footer className="footer">GaadiAdda College Edition • Campus Vehicle Access</footer>
      </div>
    );
  }

  const ownedVehicles = vehicles.filter((v) => v.accessType === "OWNER");
  const isFacultyProfile = profile?.memberType === "FACULTY" || profile?.branch === "FACULTY";

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="brand">
          <img src="/logo.webp" alt="GaadiAdda" />
          <span className="brand-subtitle">College Edition</span>
        </div>
        <nav className="nav-links" aria-label="Student Portal Navigation">
          {["overview", "vehicles", "sharing", "history", "profile"].map((t) => (
            <button
              key={t}
              type="button"
              className={`nav-btn ${tab === t ? "active" : ""}`}
              onClick={() => setTab(t)}
            >
              {t[0].toUpperCase() + t.slice(1)}
            </button>
          ))}
          <button type="button" className="nav-btn" onClick={handleLogout}>Sign Out</button>
        </nav>
      </header>

      <main className="main">
        {notice && <div className="banner banner-success" role="status">{notice}</div>}
        {error && <div className="banner banner-error" role="alert">{error}</div>}
        {profile?.status === "PENDING_VERIFICATION" && (
          <div className="banner banner-warning" role="status">
            Verification pending — bring your college ID card to an assigned gatekeeper to link your RFID card in person.
          </div>
        )}

        {tab === "overview" && (
          <div className="card-grid">
            <div className="card">
              <h2>Account Status</h2>
              <StatusBadge status={profile?.status} />
              <p style={{ marginTop: 12 }}>
                Account Type: <strong>{isFacultyProfile ? "Faculty" : "Student"}</strong><br />
                {isFacultyProfile ? "Mobile Number" : "Student ID"}: <strong>{isFacultyProfile ? (profile?.mobileNumber || profile?.studentNumber) : profile?.studentNumber}</strong><br />
                {!isFacultyProfile && profile?.mobileNumber && (
                  <>Mobile Number: <strong>{profile.mobileNumber}</strong><br /></>
                )}
                RFID Card: <strong>{profile?.cardLinked ? "Linked" : "Not linked yet"}</strong>
              </p>
            </div>
            <div className="card">
              <h2>Vehicles</h2>
              <p><strong>{ownedVehicles.length}</strong> owned • <strong>{vehicles.length - ownedVehicles.length}</strong> shared with you</p>
              <button type="button" className="btn btn-primary" onClick={() => setTab("vehicles")}>Manage Vehicles</button>
            </div>
            <div className="card">
              <h2>Recent Visits</h2>
              <p><strong>{visits.length}</strong> visit records loaded</p>
              <button type="button" className="btn btn-secondary" onClick={() => setTab("history")}>View History</button>
            </div>
          </div>
        )}

        {tab === "vehicles" && (
          <>
            <div className="card-grid">
              {vehicles.length === 0 ? (
                <div className="card">No vehicles registered yet.</div>
              ) : (
                vehicles.map((v) => (
                  <div className="card" key={v.id}>
                    <h3>{v.plateDisplay}</h3>
                    <div className="row" style={{ marginBottom: 12 }}>
                      <StatusBadge status={v.exitLocked ? "LOCKED" : "UNLOCKED"} />
                      <StatusBadge status={v.hasOpenVisit ? "OPEN" : "CLOSED"} />
                    </div>
                    <p>
                      Access: <strong>{v.accessType}</strong><br />
                      Type: {v.type || "Not specified"}<br />
                      {v.accessType === "SHARED" && (
                        <>Expires: <strong>{v.endsAt ? formatIst(v.endsAt) : "Permanent"}</strong><br /></>
                      )}
                      Updated: {formatIst(v.updatedAt)}
                    </p>
                    {v.accessType === "OWNER" && (
                      <button
                        type="button"
                        className={`btn ${v.exitLocked ? "btn-accent" : "btn-danger"}`}
                        onClick={() => setLockModal(v)}
                      >
                        {v.exitLocked ? "Unlock Exit" : "Lock Exit"}
                      </button>
                    )}
                  </div>
                ))
              )}
            </div>

            {profile?.status === "ACTIVE" && (
              <form className="card" onSubmit={addVehicle}>
                <h2>Add Vehicle</h2>
                <div className="row" style={{ alignItems: "flex-end" }}>
                  <div style={{ flex: 2 }}>
                    <label htmlFor="add-plate">License Plate</label>
                    <input id="add-plate" required value={newVehicle.plate} onChange={(e) => setNewVehicle((nv) => ({ ...nv, plate: e.target.value }))} />
                  </div>
                  <div style={{ flex: 1 }}>
                    <label htmlFor="add-type">Type</label>
                    <select id="add-type" value={newVehicle.type} onChange={(e) => setNewVehicle((nv) => ({ ...nv, type: e.target.value }))}>
                      <option value="BIKE">Bike / Scooter</option>
                      <option value="CAR">Car</option>
                    </select>
                  </div>
                  <button type="submit" className="btn btn-primary" style={{ marginBottom: 16 }}>Add Vehicle</button>
                </div>
              </form>
            )}
          </>
        )}

        {tab === "sharing" && (
          <>
            <form className="card" onSubmit={grantShare}>
              <h2>Share an Owned Vehicle</h2>
              <p>Recipients must already be verified and use their own linked college RFID card.</p>
              {ownedVehicles.length === 0 ? (
                <p>No owned vehicles available to share.</p>
              ) : (
                <>
                  <label htmlFor="sh-veh">Vehicle</label>
                  <select id="sh-veh" value={shareForm.vehicleId} onChange={(e) => setShareForm((s) => ({ ...s, vehicleId: e.target.value }))}>
                    {ownedVehicles.map((ov) => (
                      <option key={ov.id} value={ov.id}>{ov.plateDisplay}</option>
                    ))}
                  </select>
                  <label htmlFor="sh-rec">Recipient Student ID</label>
                  <input id="sh-rec" required value={shareForm.recipientStudentNumber} onChange={(e) => setShareForm((s) => ({ ...s, recipientStudentNumber: e.target.value }))} />
                  <label htmlFor="sh-mode">Duration</label>
                  <select id="sh-mode" value={shareForm.mode} onChange={(e) => setShareForm((s) => ({ ...s, mode: e.target.value }))}>
                    <option value="PERMANENT">Permanent (until revoked)</option>
                    <option value="TEMPORARY">Temporary Window</option>
                  </select>
                  {shareForm.mode === "TEMPORARY" && (
                    <div className="row">
                      <div style={{ flex: 1 }}>
                        <label htmlFor="sh-start">Starts At</label>
                        <input id="sh-start" type="datetime-local" value={shareForm.startsAt} onChange={(e) => setShareForm((s) => ({ ...s, startsAt: e.target.value }))} />
                      </div>
                      <div style={{ flex: 1 }}>
                        <label htmlFor="sh-end">Ends At</label>
                        <input id="sh-end" type="datetime-local" required value={shareForm.endsAt} onChange={(e) => setShareForm((s) => ({ ...s, endsAt: e.target.value }))} />
                      </div>
                    </div>
                  )}
                  <button type="submit" className="btn btn-primary">Grant Access</button>
                </>
              )}
            </form>

            {ownedVehicles.map((ov) => (
              <div className="card" key={ov.id}>
                <h3>Shares for {ov.plateDisplay}</h3>
                {(sharesByVehicle[ov.id] ?? []).length === 0 ? (
                  <p>No shares granted.</p>
                ) : (
                  <div className="table-wrap">
                    <table>
                      <thead>
                        <tr><th>Recipient ID</th><th>Status</th><th>Window</th><th>Action</th></tr>
                      </thead>
                      <tbody>
                        {sharesByVehicle[ov.id].map((sh) => (
                          <tr key={sh.id}>
                            <td>{sh.recipientStudentNumber}</td>
                            <td><StatusBadge status={sh.effectiveStatus} /></td>
                            <td>{sh.endsAt ? `${formatIst(sh.startsAt)} → ${formatIst(sh.endsAt)}` : "Permanent"}</td>
                            <td>
                              {sh.effectiveStatus !== "REVOKED" && (
                                <button type="button" className="btn btn-danger" onClick={() => revokeShare(ov.id, sh.id)}>
                                  Revoke
                                </button>
                              )}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            ))}
          </>
        )}

        {tab === "history" && (
          <div className="card">
            <h2>Visit History</h2>
            {visits.length === 0 ? (
              <p>No campus visits recorded yet.</p>
            ) : (
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr><th>Plate</th><th>State</th><th>Entered</th><th>Entry Gate</th><th>Exited</th><th>Exit Gate</th></tr>
                  </thead>
                  <tbody>
                    {visits.map((vi) => (
                      <tr key={vi.id}>
                        <td>{vi.plateDisplay}</td>
                        <td><StatusBadge status={vi.state} /></td>
                        <td>{formatIst(vi.enteredAt)}</td>
                        <td>{vi.entryGateName}</td>
                        <td>{formatIst(vi.exitedAt)}</td>
                        <td>{vi.exitGateName || "—"}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        )}

        {tab === "profile" && (
          <div className="card">
            <h2>Profile</h2>
            <p>
              <strong>Account Type:</strong> {isFacultyProfile ? "Faculty" : "Student"}<br />
              <strong>Name:</strong> {profile?.fullName}<br />
              {isFacultyProfile ? (
                <>
                  <strong>Mobile Number:</strong> {profile?.mobileNumber || profile?.studentNumber}<br />
                  <strong>Department:</strong> {profile?.department}<br />
                </>
              ) : (
                <>
                  <strong>Student ID:</strong> {profile?.studentNumber}<br />
                  <strong>Mobile Number:</strong> {profile?.mobileNumber || "—"}<br />
                  <strong>Department / Branch:</strong> {profile?.department} / {profile?.branch}<br />
                  <strong>Year / Semester:</strong> Year {profile?.academicYear}, Sem {profile?.semester}<br />
                </>
              )}
              <strong>Status:</strong> <StatusBadge status={profile?.status} />
            </p>
          </div>
        )}
      </main>

      {lockModal && (
        <div className="modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="lock-title">
          <div className="modal">
            <h2 id="lock-title">{lockModal.exitLocked ? "Unlock Vehicle Exit?" : "Lock Vehicle Exit?"}</h2>
            <p>
              {lockModal.exitLocked
                ? `Unlocking ${lockModal.plateDisplay} will allow authorized drivers to exit after normal checks.`
                : `Locking ${lockModal.plateDisplay} blocks EXIT for EVERYONE — including you (the owner) and all shared recipients. No gatekeeper or admin can override an exit lock.`}
            </p>
            <div className="row">
              <button type="button" className="btn btn-secondary" onClick={() => setLockModal(null)}>Cancel</button>
              <button type="button" className={`btn ${lockModal.exitLocked ? "btn-accent" : "btn-danger"}`} onClick={confirmLockToggle}>
                Confirm {lockModal.exitLocked ? "Unlock" : "Lock"}
              </button>
            </div>
          </div>
        </div>
      )}

      <footer className="footer">GaadiAdda College Edition • Campus Vehicle Access</footer>
    </div>
  );
}
