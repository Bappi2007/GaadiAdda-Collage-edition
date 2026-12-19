# GaadiAdda College Edition — development blueprint
**Version:** 1.0 • 19 December 2026 • Status: specification, not implemented

An RFID-assisted campus vehicle management system for enrolled students. ESP32 reads the college ID card and sends its identifier to a gatekeeper's Android phone over BLE. The mobile app and web portals use one backend and database. Gatekeepers visually match the physical vehicle to the selected plate; the backend is the authoritative policy engine.

## Start here
1. Review [PRD](docs/PRD.md) and [decisions](docs/DECISIONS.md), particularly open pilot decisions.
2. Read [workflow](docs/WORKFLOW.md), [business rules](docs/BUSINESS-LOGIC.md), [architecture](docs/ARCHITECTURE.md).
3. Review [database](docs/DATABASE.md), [API](docs/API.md), [offline safety](docs/OFFLINE-SYNC.md), [security](docs/SECURITY.md).
4. Read [AGENTS.md](AGENTS.md) and paste [MASTER-PROMPT.md](MASTER-PROMPT.md) into your coding agent.
5. Follow [tasks](docs/TASKS.md), [integration](docs/INTEGRATION.md), [tests](docs/TESTING.md), [deployment](docs/DEPLOYMENT.md).

## Selected stack
- Student Portal and Admin Dashboard: React + Vite.
- Shared API: Node.js + Express; PostgreSQL with versioned migrations.
- Gatekeeper Android: Kotlin, Jetpack Compose, Room, Retrofit/OkHttp, Android BLE APIs.
- Hardware: ESP32 with the college-card-compatible RFID reader; BLE GATT.
- Branding: original supplied logo and color palette in Shared/Branding; consult docs/DESIGN.md.
- Recommended pilot hosting: Vercel (web apps), Render (API), managed PostgreSQL or approved campus infrastructure. Hosting not provisioned.

## Directory map
See docs/FILE-STRUCTURE.md. Web contains both frontends, shared backend and database. Android and firmware are independent clients. The component folders initially contain implementation briefs, not generated applications. No credentials, actual student information, or runnable services are included.

Original GaadiAdda public parking platform functionality is outside this edition: no paid bookings, merchant marketplace, fuel/EV discovery, QR tickets, allocation or visitor access in MVP. Original branding is preserved.
