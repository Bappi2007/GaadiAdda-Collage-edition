-- 002: Gates, devices, and gate assignments
CREATE TABLE gates (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  campus_id UUID NOT NULL REFERENCES campuses(id),
  name TEXT NOT NULL,
  active BOOLEAN NOT NULL DEFAULT true,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (campus_id, name),
  UNIQUE (id, campus_id)
);

CREATE TABLE devices (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  campus_id UUID NOT NULL REFERENCES campuses(id),
  gate_id UUID NOT NULL,
  device_identifier TEXT NOT NULL,
  type TEXT NOT NULL CHECK (type IN ('ANDROID', 'READER')),
  status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'REVOKED')),
  enrolled_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  revoked_at TIMESTAMPTZ,
  UNIQUE (campus_id, device_identifier),
  UNIQUE (id, campus_id),
  FOREIGN KEY (gate_id, campus_id) REFERENCES gates(id, campus_id)
);

CREATE TABLE gate_assignments (
  account_id UUID NOT NULL REFERENCES accounts(id),
  gate_id UUID NOT NULL REFERENCES gates(id),
  active BOOLEAN NOT NULL DEFAULT true,
  assigned_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (account_id, gate_id)
);
