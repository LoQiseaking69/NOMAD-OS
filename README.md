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
    Hybrid Android command center for managing an international nomadic lifestyle.
  </p>
</div>

## Current implementation status (v0.4.0)

The app is hybrid: Room provides resilient local read/write access, while configured APIs and MCP connectors synchronize finance, operations, and sourced records when connected. Sync status and stale data remain explicit.

- **Command center:** spendable balance, protected reserve status, runway forecast, six-month income and spending chart, deadlines, income milestones, current or next stay. Tabs show how many items need attention (overdue deadlines, budgets over limit, itinerary issues, overstays).
- **Finance:** ledger of actual transactions in any currency (with search), exchange rates you record (rate, date and source; flagged after 30 days) so other currencies count toward balance, budgets, runway and destination costs, recurring income (recorded only when you confirm it arrived), monthly budgets by category, reserve lock that blocks expenses dipping into the reserve unless marked as an emergency withdrawal, runway from recent spending or from your destination estimate.
- **Travel:** destination catalog (Zhengzhou cannot be removed, Thailand is rejected everywhere), your own monthly cost estimates per destination, itinerary with overlap checks and prorated cost, bookings marked confirmed only with a confirmation reference.
- **Comply:** immigration and tax rules, each with source URL, jurisdiction, retrieval date, effective and expiry dates and verification status; stay-limit checks (per entry or rolling window) against your itinerary; work permission shown as not established unless a source says otherwise; re-verify flag after 90 days; tax-residency day counts per country.
- **Safety:** document vault encrypted with AES-256-GCM using a key in the Android Keystore; insurance, health, connectivity and emergency-contact records; shareable emergency packet; JSON backup and restore.
- **Reminders:** notifications at 9:00 on the due day for stay limits (7 days ahead), document, cover and rule expiry (30 days ahead), and your own reminders. Alarms are re-registered after a restart, an app update, a clock change or a time-zone change, and each reminder is notified once (editing data no longer repeats today's notifications).
- **Backup safety:** a restored backup is checked first. Damaged files (repeated ids, unknown entries, negative amounts, vault file names outside the vault) are refused with nothing changed; data-rule breaks are repaired and listed (Thailand entries removed, Zhengzhou added back, confirmations without a reference set to planned, unsourced facts set to unverified). Files over 20 MB are refused.
- **Local API:** an MCP server on this phone only (127.0.0.1:8791) covering every area above, with a read and a write switch per area, one token per client and every write logged. CortexBoard connects to it, and so do the wealth desk agents. See `docs/API.md`.
- **Agents → Wealth desk:** six Hermes agents for Ant's personal wealth strategy (strategist, treasury, trading-systems overseer, tax and residency, risk and protection, income), each with its own soul.md (`app/src/main/assets/wealth/`, editable in the app with version history). They post live notes and file proposals; Ant approves or rejects them in the app. NOMAD OS never moves money or trades.
- **Quality:** unit tests for the finance, travel, compliance, money, reminder, alarm-planning, backup and vault-path logic (run by the build scripts); content descriptions and heading semantics for screen readers.

## Baseline profile
- Starting capital: USD 0 until configured
- Monthly recurring income: USD 0 until configured
- Protected reserve: USD 0 until configured
- Income milestones: none until configured
- Destinations: Zhengzhou only (required by the data rules), with no cost estimate until you enter one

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
│   ├── api/                   Local MCP API: settings, tools, loopback server, background service
│   ├── wealth/                Wealth desk agents, notes and proposals
│   ├── NomadCommands.kt       Every validated change, shared by the screens and the API
│   ├── NomadState.kt          State derivation shared by the screens and the API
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
build.cmd -CheckOnly          :: see what is installed and what would be downloaded
build.cmd -AcceptLicenses     :: first build on a computer (accepts the Android SDK licenses)
build.cmd                     :: later builds
```
The script checks free disk space (about 6 GB) and the folder path first, retries downloads, writes the full Gradle output to `build-logs\`, shows the likely cause if the build fails, and prints the APK path and SHA-256 at the end. The Windows script has not yet been run on a Windows machine; if it stops, the first lines of the error say why.

macOS / Linux:
```bash
./build.sh --accept-licenses
```

Options (Windows / macOS-Linux):
- `-AcceptLicenses` / `--accept-licenses`: accept the SDK licenses (the build stops and explains how otherwise)
- `-CheckOnly` / `--check`: only report what is installed; nothing is downloaded or built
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
No app can be literally fault-proof. This hybrid foundation is designed for fault tolerance, data integrity, connected synchronization, local continuity, backups, and recoverability. Visa rules, tax rules, live prices, and booking availability must be sourced and timestamped before being treated as verified. The app must never infer work authorization or immigration status.

## Milestones
1. [x] Transaction ledger, recurring income, budgets, runway, and reserve lock.
2. [x] Destination cost models and itinerary planner.
3. [x] Immigration source registry with effective dates and reminders.
4. [x] Encrypted document vault and emergency packet.
5. [x] Insurance, healthcare, tax-residency, connectivity, and hybrid backup/sync.
6. [x] Automated tests, backup/restore, accessibility, and release build.

### Not in this first build
- Live exchange rates: exchange-rate/API connectors are configurable; a transaction in a currency with no fresh recorded rate is kept but not counted.
- Connected sync: account streams use configured APIs/MCP gateways with cursors, idempotent events, freshness thresholds, and explicit stale/error states.
- Vault files cannot move to a new phone: their key lives in this phone's Keystore.
- No live visa, tax or price feeds. Every fact is one you enter with its source.
