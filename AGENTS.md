# Rules for all coding agents
Read README, PRD, DECISIONS, WORKFLOW, BUSINESS-LOGIC, API, DATABASE, OFFLINE-SYNC, SECURITY, DESIGN and the component brief before edits. These are shared contracts; do not silently reinterpret them.
- Work in assigned directories. Use Web/Frontend/Student-Portal, Web/Frontend/Admin-Dashboard, Web/Backend, Web/Database, Android/Gatekeeper-App, Hardware/ESP32-RFID. Shared/Branding is canonical. Do not restructure or rename components without agreement.
- Build incrementally. First establish API/database constraints and tests, then clients, then real hardware integration. Do not fake integrations or report unrun tests as passed.
- Server controls authorization and all committed state changes. Never infer identity or access merely from a UID, UI role, plate or offline status. Keep entry and exit atomic, idempotent and audited. Known locked vehicles deny everyone on exit; no override for locks.
- Never implement unrestricted offline exit, UI-only locking, arbitrary offline admin approval or automatic gate actuation. Offline policy is Option D (see docs/OFFLINE-SYNC.md). Keep offline exception capability disabled until approved and tested.
- No raw card UIDs, tokens, passwords or student data in logs, Git, demos or telemetry. Synthetic seed data only. Secrets via environment or OS secure storage.
- Do not overwrite the supplied logo or palette. Use DESIGN.md accessibility overrides.
- Use a consistent API error envelope and reason codes. Contract changes require updating API, database docs, tests and affected handoff files together.
- Prefer small changes, meaningful tests and explicit file paths. Add no paid service or unexpected dependency without explaining need.
- Before handing off: run available lint/build/tests, update docs/TASKS.md and relevant handoff, document changed files, migration/env changes, endpoint contracts, validation, commands/results, blockers, and next action.
- Do not commit directly to the shared main branch unless team agrees. No force pushes. Use small pull requests or coordinated sequential merges; do not overwrite another teammate's work.
- A hardware, policy or privacy ambiguity is a blocker for real pilot use, not permission to invent a production behavior.
