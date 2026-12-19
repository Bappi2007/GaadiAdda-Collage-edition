# Target repository structure
This is the intended implementation tree, not a claim all source files exist yet. Actual starter kit includes briefs and documentation.
```
GaadiAdda-College-Edition/
├── Web/
│   ├── Frontend/
│   │   ├── Student-Portal/
│   │   │   ├── public/
│   │   │   ├── src/{assets,components,pages,features,services,hooks,styles}/
│   │   │   ├── tests/
│   │   │   ├── package.json
│   │   │   ├── vite.config.js
│   │   │   └── .env.example
│   │   └── Admin-Dashboard/
│   │       ├── public/
│   │       ├── src/{assets,components,pages,features,services,hooks,styles}/
│   │       ├── tests/
│   │       ├── package.json
│   │       ├── vite.config.js
│   │       └── .env.example
│   ├── Backend/
│   │   ├── src/{config,middleware,routes,controllers,services,repositories,schemas,utils}/
│   │   ├── tests/{unit,integration,contract}/
│   │   ├── package.json
│   │   └── .env.example
│   └── Database/
│       ├── migrations/
│       ├── seeds/
│       └── tests/
├── Android/
│   └── Gatekeeper-App/
│       ├── app/src/main/{java,res}/
│       ├── app/src/{test,androidTest}/
│       ├── gradle/
│       └── build.gradle.kts
├── Hardware/
│   └── ESP32-RFID/
│       ├── src/
│       ├── include/
│       ├── tests/
│       └── platform/toolchain config
├── Shared/
│   └── Branding/{logo.webp,palette.json,tokens.css}
├── docs/
│   ├── handoffs/
│   └── [project specifications]
├── tests/ [cross-component acceptance scenarios]
├── AGENTS.md
├── MASTER-PROMPT.md
├── README.md
└── .gitignore
```
Each component owns build/config files and tests. Backend/Database under Web serve both portals and native Android, not just web. Shared assets must be copied into builds or included through documented workspace tooling, not fetched from unverified URLs.
