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
The build scripts set up everything a debug build needs (JDK 17+, Android SDK command-line tools, Android 35, build-tools 35.0.0), build the APK and copy it to `dist/`.

Windows: double-click `build.cmd`, or run it from a terminal:
```bat
build.cmd -AcceptLicenses
```

macOS / Linux:
```bash
./build.sh --accept-licenses
```

Options: accept licenses (`-AcceptLicenses` / `--accept-licenses`, otherwise you are prompted once), clean first (`-Clean` / `--clean`), install on a USB-connected phone with adb (`-Install` / `--install`). Set `ANDROID_HOME` or `JAVA_HOME` to use an existing SDK or JDK.

If you already have Android Studio and SDK 35, `./gradlew assembleDebug` works directly. The project uses Gradle Kotlin DSL and a version catalog.

## Important limitations
No app can be literally fault-proof. This foundation is designed to grow toward fault tolerance, data integrity, offline operation, backups, and recoverability. Visa rules, tax rules, live prices, and booking availability must be sourced and timestamped before being treated as verified. The app must never infer work authorization or immigration status.

## Next implementation milestones
1. Transaction ledger, recurring income, budgets, runway, and reserve lock.
2. Destination cost models and itinerary planner.
3. Immigration source registry with effective dates and reminders.
4. Encrypted document vault and emergency packet.
5. Insurance, healthcare, tax-residency, connectivity, and offline sync.
6. Automated tests, backup/restore, accessibility, and release pipeline.
