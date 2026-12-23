-- 010: Separate visitor/non-student manual OCR entry & exit table (never bypasses student/faculty RFID or lock rules)
CREATE TABLE IF NOT EXISTS visitor_entries (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  campus_id UUID NOT NULL REFERENCES campuses(id),
  entry_event_key UUID NOT NULL,
  exit_event_key UUID,
  plate_display TEXT NOT NULL,
  plate_normalized TEXT NOT NULL,
  visitor_name TEXT NOT NULL,
  state TEXT NOT NULL DEFAULT 'OPEN' CHECK (state IN ('OPEN', 'CLOSED')),
  entry_gate_id UUID NOT NULL,
  entry_device_id UUID NOT NULL,
  entry_actor_id UUID NOT NULL,
  entered_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  exit_gate_id UUID,
  exit_device_id UUID,
  exit_actor_id UUID,
  exited_at TIMESTAMPTZ,
  source TEXT NOT NULL DEFAULT 'ONLINE' CHECK (source IN ('ONLINE', 'OFFLINE')),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (campus_id, entry_event_key),
  UNIQUE (campus_id, exit_event_key),
  FOREIGN KEY (entry_gate_id, campus_id) REFERENCES gates(id, campus_id),
  FOREIGN KEY (entry_device_id, campus_id) REFERENCES devices(id, campus_id),
  FOREIGN KEY (entry_actor_id, campus_id) REFERENCES accounts(id, campus_id),
  FOREIGN KEY (exit_gate_id, campus_id) REFERENCES gates(id, campus_id),
  FOREIGN KEY (exit_device_id, campus_id) REFERENCES devices(id, campus_id),
  FOREIGN KEY (exit_actor_id, campus_id) REFERENCES accounts(id, campus_id),
  CHECK (
    (state = 'OPEN' AND exit_event_key IS NULL AND exit_gate_id IS NULL AND exit_device_id IS NULL AND exit_actor_id IS NULL AND exited_at IS NULL) OR
    (state = 'CLOSED' AND exit_gate_id IS NOT NULL AND exit_actor_id IS NOT NULL AND exited_at IS NOT NULL AND exited_at >= entered_at)
  )
);

-- At most one OPEN visitor entry per normalized plate within a campus.
CREATE UNIQUE INDEX IF NOT EXISTS uq_visitor_entries_one_open_per_plate
  ON visitor_entries (campus_id, plate_normalized)
  WHERE state = 'OPEN';

CREATE INDEX IF NOT EXISTS idx_visitor_entries_campus_entered_desc
  ON visitor_entries (campus_id, entered_at DESC);

CREATE INDEX IF NOT EXISTS idx_visitor_entries_campus_plate_state
  ON visitor_entries (campus_id, plate_normalized, state);
