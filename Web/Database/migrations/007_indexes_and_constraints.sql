-- 007: Secondary and query-support indexes
CREATE INDEX IF NOT EXISTS idx_students_campus_number
  ON students (campus_id, student_number);

CREATE INDEX IF NOT EXISTS idx_vehicles_campus_owner
  ON vehicles (campus_id, owner_student_id);

CREATE INDEX IF NOT EXISTS idx_visits_campus_entered_desc
  ON visits (campus_id, entered_at DESC);

CREATE INDEX IF NOT EXISTS idx_visits_vehicle_entered_desc
  ON visits (vehicle_id, entered_at DESC);

CREATE INDEX IF NOT EXISTS idx_vehicle_shares_recipient_window
  ON vehicle_shares (recipient_student_id, starts_at, ends_at);

CREATE INDEX IF NOT EXISTS idx_gate_events_gate_received_desc
  ON gate_events (gate_id, received_at DESC);

CREATE INDEX IF NOT EXISTS idx_offline_events_status_received
  ON offline_events (reconciliation_status, received_at);

CREATE INDEX IF NOT EXISTS idx_audit_log_campus_occurred_desc
  ON audit_log (campus_id, occurred_at DESC);

CREATE INDEX IF NOT EXISTS idx_refresh_sessions_account_active
  ON refresh_sessions (account_id)
  WHERE revoked_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_devices_gate_status
  ON devices (gate_id, status);

CREATE INDEX IF NOT EXISTS idx_exception_approvals_status_expires
  ON exception_approvals (decision, expires_at);
