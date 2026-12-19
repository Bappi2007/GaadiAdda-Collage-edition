-- 003: RFID cards, vehicles, and vehicle shares
CREATE TABLE rfid_cards (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  campus_id UUID NOT NULL REFERENCES campuses(id),
  student_id UUID NOT NULL,
  uid_digest TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'REVOKED')),
  linked_by UUID NOT NULL,
  linked_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  revoked_at TIMESTAMPTZ,
  digest_key_version INTEGER NOT NULL DEFAULT 1 CHECK (digest_key_version >= 1),
  UNIQUE (id, campus_id),
  FOREIGN KEY (student_id, campus_id) REFERENCES students(id, campus_id),
  FOREIGN KEY (linked_by, campus_id) REFERENCES accounts(id, campus_id),
  CHECK (
    (status = 'ACTIVE' AND revoked_at IS NULL) OR
    (status = 'REVOKED' AND revoked_at IS NOT NULL)
  )
);

-- At most one active card per UID digest within a campus.
CREATE UNIQUE INDEX uq_rfid_cards_active_digest
  ON rfid_cards (campus_id, uid_digest)
  WHERE status = 'ACTIVE';

-- At most one active card per student.
CREATE UNIQUE INDEX uq_rfid_cards_active_student
  ON rfid_cards (student_id)
  WHERE status = 'ACTIVE';

CREATE TABLE vehicles (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  campus_id UUID NOT NULL REFERENCES campuses(id),
  owner_student_id UUID NOT NULL,
  plate_display TEXT NOT NULL,
  plate_normalized TEXT NOT NULL,
  type TEXT,
  status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
  exit_locked BOOLEAN NOT NULL DEFAULT false,
  lock_version BIGINT NOT NULL DEFAULT 0 CHECK (lock_version >= 0),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (campus_id, plate_normalized),
  UNIQUE (id, campus_id),
  FOREIGN KEY (owner_student_id, campus_id) REFERENCES students(id, campus_id)
);

CREATE TABLE vehicle_shares (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  campus_id UUID NOT NULL REFERENCES campuses(id),
  vehicle_id UUID NOT NULL,
  recipient_student_id UUID NOT NULL,
  grantor_student_id UUID NOT NULL,
  starts_at TIMESTAMPTZ NOT NULL,
  ends_at TIMESTAMPTZ,
  revoked_at TIMESTAMPTZ,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (vehicle_id, recipient_student_id),
  FOREIGN KEY (vehicle_id, campus_id) REFERENCES vehicles(id, campus_id),
  FOREIGN KEY (recipient_student_id, campus_id) REFERENCES students(id, campus_id),
  FOREIGN KEY (grantor_student_id, campus_id) REFERENCES students(id, campus_id),
  CHECK (ends_at IS NULL OR ends_at > starts_at),
  CHECK (recipient_student_id <> grantor_student_id)
);
