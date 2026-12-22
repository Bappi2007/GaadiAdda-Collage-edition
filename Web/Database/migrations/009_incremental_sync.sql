-- 009: Incremental delta synchronization cursor, tombstones, and configurable campus sync policy
CREATE SEQUENCE IF NOT EXISTS sync_seq START 1;

-- Add monotonic sync_version + optional soft-delete timestamp to synced verification tables
ALTER TABLE students
  ADD COLUMN IF NOT EXISTS sync_version BIGINT NOT NULL DEFAULT nextval('sync_seq'),
  ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ;

ALTER TABLE rfid_cards
  ADD COLUMN IF NOT EXISTS sync_version BIGINT NOT NULL DEFAULT nextval('sync_seq'),
  ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ;

ALTER TABLE vehicles
  ADD COLUMN IF NOT EXISTS sync_version BIGINT NOT NULL DEFAULT nextval('sync_seq'),
  ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ;

ALTER TABLE vehicle_shares
  ADD COLUMN IF NOT EXISTS sync_version BIGINT NOT NULL DEFAULT nextval('sync_seq'),
  ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ;

ALTER TABLE visits
  ADD COLUMN IF NOT EXISTS sync_version BIGINT NOT NULL DEFAULT nextval('sync_seq'),
  ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ;

-- Automatic trigger so EVERY write automatically advances sync_version (zero missed deltas)
CREATE OR REPLACE FUNCTION ga_bump_sync_version()
RETURNS TRIGGER AS $$
BEGIN
  NEW.sync_version := nextval('sync_seq');
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DO $$
DECLARE
  tbl TEXT;
BEGIN
  FOREACH tbl IN ARRAY ARRAY['students', 'rfid_cards', 'vehicles', 'vehicle_shares', 'visits']
  LOOP
    EXECUTE format('DROP TRIGGER IF EXISTS trg_%I_sync_version ON %I', tbl, tbl);
    EXECUTE format(
      'CREATE TRIGGER trg_%I_sync_version BEFORE INSERT OR UPDATE ON %I FOR EACH ROW EXECUTE FUNCTION ga_bump_sync_version()',
      tbl, tbl
    );
  END LOOP;
END $$;

-- Fast delta query indexes (campus-scoped, ascending cursor order)
CREATE INDEX IF NOT EXISTS idx_students_campus_sync_ver
  ON students (campus_id, sync_version);

CREATE INDEX IF NOT EXISTS idx_rfid_cards_campus_sync_ver
  ON rfid_cards (campus_id, sync_version);

CREATE INDEX IF NOT EXISTS idx_vehicles_campus_sync_ver
  ON vehicles (campus_id, sync_version);

CREATE INDEX IF NOT EXISTS idx_vehicle_shares_campus_sync_ver
  ON vehicle_shares (campus_id, sync_version);

CREATE INDEX IF NOT EXISTS idx_visits_campus_sync_ver
  ON visits (campus_id, sync_version);

-- Administrator-configurable offline authorization & sync interval policy
-- Option D safe default: offline_exit_enabled = false until approved by campus administration.
CREATE TABLE IF NOT EXISTS campus_sync_policy (
  campus_id UUID PRIMARY KEY REFERENCES campuses(id),
  sync_interval_seconds INTEGER NOT NULL DEFAULT 15
    CHECK (sync_interval_seconds BETWEEN 5 AND 300),
  offline_entry_enabled BOOLEAN NOT NULL DEFAULT true,
  offline_entry_max_age_seconds INTEGER NOT NULL DEFAULT 900
    CHECK (offline_entry_max_age_seconds BETWEEN 60 AND 86400),
  offline_exit_enabled BOOLEAN NOT NULL DEFAULT false,
  offline_exit_max_age_seconds INTEGER NOT NULL DEFAULT 300
    CHECK (offline_exit_max_age_seconds BETWEEN 30 AND 1800),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_by UUID REFERENCES accounts(id)
);

-- Seed default policy row for every existing campus (idempotent)
INSERT INTO campus_sync_policy (campus_id)
SELECT id FROM campuses
ON CONFLICT (campus_id) DO NOTHING;

-- Extend offline_events metadata safely for richer conflict reconciliation & auditing
ALTER TABLE offline_events
  ADD COLUMN IF NOT EXISTS mode TEXT NOT NULL DEFAULT 'OFFLINE'
    CHECK (mode IN ('ONLINE', 'OFFLINE')),
  ADD COLUMN IF NOT EXISTS auth_data_version BIGINT NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS retry_count INTEGER NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS student_id UUID REFERENCES students(id);
