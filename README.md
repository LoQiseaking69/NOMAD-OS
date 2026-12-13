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

## Current implementation status (v0.2.0)

An offline-first first build of every milestone below. All data stays on the device.

- **Command center:** spendable balance, protected reserve status, runway forecast, deadlines, income milestones, current or next stay.
- **Finance:** ledger of actual transactions, recurring income (recorded only when you confirm it arrived), monthly budgets by category, reserve lock that blocks expenses dipping into the reserve unless marked as an emergency withdrawal, runway from recent spending or from your destination estimate.
- **Travel:** destination catalog (Zhengzhou cannot be removed, Thailand is rejected everywhere), your own monthly cost estimates per destination, itinerary with overlap checks and prorated cost, bookings marked confirmed only with a confirmation reference.
- **Comply:** immigration and tax rules, each with source URL, jurisdiction, retrieval date, effective and expiry dates and verification status; stay-limit checks (per entry or rolling window) against your itinerary; work permission shown as not established unless a source says otherwise; re-verify flag after 90 days; tax-residency day counts per country.
- **Safety:** document vault encrypted with AES-256-GCM using a key in the Android Keystore; insurance, health, connectivity and emergency-contact records; shareable emergency packet; JSON backup and restore.
- **Reminders:** notifications at 9:00 on the due day for stay limits (7 days ahead), document, cover and rule expiry (30 days ahead), and your own reminders. Alarms are re-registered after a restart, an app update, a clock change or a time-zone change, and each reminder is notified once (editing data no longer repeats today's notifications).
- **Backup safety:** a restored backup is checked first. Damaged files (repeated ids, unknown entries, negative amounts, vault file names outside the vault) are refused with nothing changed; data-rule breaks are repaired and listed (Thailand entries removed, Zhengzhou added back, confirmations without a reference set to planned, unsourced facts set to unverified). Files over 20 MB are refused.
- **Quality:** unit tests for the finance, travel, compliance, money, reminder, alarm-planning, backup and vault-path logic (run by the build scripts); content descriptions and heading semantics for screen readers.

## Baseline profile
- Starting capital: USD 10,000
- Monthly recurring income: USD 900
- Protected reserve: USD 5,000
- Income milestones: USD 1,200 / 1,800 / 2,500
- Destinations: Georgia, China (including Zhengzhou), Vietnam, Japan

## Repository layout
```
NOMAD-OS/
├── app/src/main/java/com/hermitech/nomados/
│   ├── MainActivity.kt        Navigation shell (Command, Finance, Travel, Comply, Safety)
│   ├── NomadViewModel.kt      App state and actions
│   ├── domain/                Pure Kotlin rules: finance, travel, compliance, reminders (unit tested)
│   ├── data/                  Room entities, DAO, database, seed data, backup codec, emergency packet
│   ├── security/              Keystore encryption and document vault
│   ├── reminders/             Notification scheduling and reboot/time-zone re-registration
│   └── ui/                    Compose screens and shared components
├── app/src/test/              Unit tests for domain/
├── build.cmd, build.ps1       Windows build script
├── build.sh                   macOS / Linux build script
├── docs/PRODUCT_SCOPE.md      Core modules and non-negotiable data rules
└── gradle/                    Wrapper and version catalog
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

Options (Windows / macOS-Linux):
- `-AcceptLicenses` / `--accept-licenses`: accept the SDK licenses without the prompt
- `-Install` / `--install`: install on a USB-connected phone with adb
- `-Release` / `--release`: build the release APK
- `-SkipTests` / `--skip-tests`: skip unit tests
- `-Clean` / `--clean`: clean first

Set `ANDROID_HOME` or `JAVA_HOME` to use an existing SDK or JDK. The debug build installs as `com.hermitech.nomados.debug`, so it can sit beside a release build.

### Release signing
Create `keystore.properties` in the repo root (git-ignored) to sign release builds:
```
storeFile=nomad-release.jks
storePassword=...
keyAlias=nomad
keyPassword=...
```
Without it, `-Release` produces `dist/NOMAD-OS-<version>-release-unsigned.apk`.

If you already have Android Studio and SDK 35, `./gradlew assembleDebug` works directly. The project uses Gradle Kotlin DSL and a version catalog.

## Important limitations
No app can be literally fault-proof. This foundation is designed to grow toward fault tolerance, data integrity, offline operation, backups, and recoverability. Visa rules, tax rules, live prices, and booking availability must be sourced and timestamped before being treated as verified. The app must never infer work authorization or immigration status.

## Milestones
1. [x] Transaction ledger, recurring income, budgets, runway, and reserve lock.
2. [x] Destination cost models and itinerary planner.
3. [x] Immigration source registry with effective dates and reminders.
4. [x] Encrypted document vault and emergency packet.
5. [x] Insurance, healthcare, tax-residency, connectivity, and offline backup.
6. [x] Automated tests, backup/restore, accessibility, and release build.

### Not in this first build
- Multi-currency conversion: other-currency transactions are kept but not counted, since no exchange rate is recorded.
- Cloud sync between devices: backups are manual JSON files.
- Vault files cannot move to a new phone: their key lives in this phone's Keystore.
- No live visa, tax or price feeds. Every fact is one you enter with its source.
