-- 004: Gate events and visits (with cyclic FK added after both tables exist)
CREATE TABLE gate_events (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  campus_id UUID NOT NULL REFERENCES campuses(id),
  event_key UUID NOT NULL,
  actor_account_id UUID NOT NULL,
  gate_id UUID NOT NULL,
  device_id UUID NOT NULL,
  card_id UUID,
  vehicle_id UUID,
  visit_id UUID,
  type TEXT NOT NULL CHECK (type IN ('ENTRY', 'EXIT')),
  source TEXT NOT NULL CHECK (source IN ('ONLINE', 'OFFLINE')),
  client_time TIMESTAMPTZ NOT NULL,
  received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  outcome TEXT NOT NULL CHECK (outcome IN ('AUTHORIZED', 'DENIED', 'PROVISIONAL_ENTRY', 'MANUAL_EXCEPTION')),
  reason_code TEXT NOT NULL,
  request_hash TEXT NOT NULL,
  UNIQUE (campus_id, event_key),
  UNIQUE (id, campus_id),
  FOREIGN KEY (actor_account_id, campus_id) REFERENCES accounts(id, campus_id),
  FOREIGN KEY (gate_id, campus_id) REFERENCES gates(id, campus_id),
  FOREIGN KEY (device_id, campus_id) REFERENCES devices(id, campus_id),
  FOREIGN KEY (card_id, campus_id) REFERENCES rfid_cards(id, campus_id),
  FOREIGN KEY (vehicle_id, campus_id) REFERENCES vehicles(id, campus_id)
);

CREATE TABLE visits (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  campus_id UUID NOT NULL REFERENCES campuses(id),
  vehicle_id UUID NOT NULL,
  entry_student_id UUID NOT NULL,
  entry_gate_id UUID NOT NULL,
  entry_event_id UUID NOT NULL UNIQUE,
  entered_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  state TEXT NOT NULL CHECK (state IN ('OPEN', 'CLOSED')),
  exit_student_id UUID,
  exit_gate_id UUID,
  exit_event_id UUID UNIQUE,
  exited_at TIMESTAMPTZ,
  UNIQUE (id, campus_id),
  FOREIGN KEY (vehicle_id, campus_id) REFERENCES vehicles(id, campus_id),
  FOREIGN KEY (entry_student_id, campus_id) REFERENCES students(id, campus_id),
  FOREIGN KEY (entry_gate_id, campus_id) REFERENCES gates(id, campus_id),
  FOREIGN KEY (entry_event_id, campus_id) REFERENCES gate_events(id, campus_id),
  FOREIGN KEY (exit_student_id, campus_id) REFERENCES students(id, campus_id),
  FOREIGN KEY (exit_gate_id, campus_id) REFERENCES gates(id, campus_id),
  FOREIGN KEY (exit_event_id, campus_id) REFERENCES gate_events(id, campus_id),
  CHECK (
    (state = 'OPEN' AND exit_student_id IS NULL AND exit_gate_id IS NULL AND exit_event_id IS NULL AND exited_at IS NULL) OR
    (state = 'CLOSED' AND exit_student_id IS NOT NULL AND exit_gate_id IS NOT NULL AND exit_event_id IS NOT NULL AND exited_at IS NOT NULL AND exited_at >= entered_at)
  )
);

-- At most one OPEN visit per vehicle.
CREATE UNIQUE INDEX uq_visits_one_open_per_vehicle
  ON visits (vehicle_id)
  WHERE state = 'OPEN';

-- Cyclic foreign key added after both tables exist.
ALTER TABLE gate_events
  ADD CONSTRAINT fk_gate_events_visit
  FOREIGN KEY (visit_id, campus_id) REFERENCES visits(id, campus_id);
