-- 008: Add mobile_number column to students (used by both students and faculty)
ALTER TABLE students
  ADD COLUMN IF NOT EXISTS mobile_number TEXT;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint WHERE conname = 'chk_students_mobile_number_format'
  ) THEN
    ALTER TABLE students
      ADD CONSTRAINT chk_students_mobile_number_format
      CHECK (mobile_number IS NULL OR mobile_number ~ '^[0-9]{10,15}$');
  END IF;
END $$;
