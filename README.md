<div align="center">
  <img
    src="https://raw.githubusercontent.com/LoQiSeaking69/NOMAD-OS/main/assets/nomad-os-readme-banner.png"
    alt="NOMAD OS — Your International Lifestyle Command Center"
    width="100%"
  />

  <h1>NOMAD OS</h1>

  <p>
    <strong>Plan • Travel • Live • Thrive</strong>
  </p>

  <p>
    Offline-first Android command center for managing an international nomadic lifestyle.
  </p>
</div>

## Current implementation status

This repository is the initial runnable foundation, not a finished travel/immigration authority. It includes:
- Native Kotlin + Jetpack Compose application shell
- Finance dashboard seeded with the user's planning baseline
- Protected emergency reserve calculation
- Destination catalog for Georgia, China, Vietnam, and Japan
- Explicit exclusion of Thailand
- Local Room database foundation
- Clear separation between estimates, actual transactions, and verified external facts

## Baseline profile
- Starting capital: USD 10,000
- Monthly recurring income: USD 900
- Protected reserve: USD 5,000
- Income milestones: USD 1,200 / 1,800 / 2,500
- Destinations: Georgia, China (including Zhengzhou), Vietnam, Japan

## Repository layout
```
NOMAD-OS/
├── app/                                  Android application module
│   ├── build.gradle.kts                  App build config (SDK 35, min 26, Compose, Room via KSP)
│   └── src/main/
│       ├── AndroidManifest.xml
│       └── java/com/hermitech/nomados/
│           ├── MainActivity.kt           Compose UI shell and dashboards
│           └── data/                     Room database, DAO, finance models
├── docs/
│   └── PRODUCT_SCOPE.md                  Core modules and non-negotiable data rules
├── gradle/
│   └── libs.versions.toml                Version catalog (AGP, Kotlin, Compose, Room)
├── build.gradle.kts                      Root build (plugin declarations)
├── settings.gradle.kts                   Module and repository settings
└── gradle.properties
```

## Build
Open this directory in Android Studio (Giraffe or newer), install Android SDK 35, then run:
```bash
./gradlew assembleDebug
```
The project uses Gradle Kotlin DSL and a version catalog.

## Important limitations
No app can be literally fault-proof. This foundation is designed to grow toward fault tolerance, data integrity, offline operation, backups, and recoverability. Visa rules, tax rules, live prices, and booking availability must be sourced and timestamped before being treated as verified. The app must never infer work authorization or immigration status.

## Next implementation milestones
1. Transaction ledger, recurring income, budgets, runway, and reserve lock.
2. Destination cost models and itinerary planner.
3. Immigration source registry with effective dates and reminders.
4. Encrypted document vault and emergency packet.
5. Insurance, healthcare, tax-residency, connectivity, and offline sync.
6. Automated tests, backup/restore, accessibility, and release pipeline.
