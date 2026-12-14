# NOMAD-OS Network Bubble Implementation Plan

## Purpose

Deliver a production-grade, offline-first supervisory system without confusing configuration, process state, connectivity, or end-to-end verification. NOMAD-OS owns user-facing state, persistence, evidence history, readiness gates, usage records, and alerts. The gateway and home anchor own packet enforcement and routing. Walbird owns Linux sing-box installation/configuration where its assumptions are valid.

## Non-negotiable boundaries

1. Android never runs Linux provisioning scripts, requires root, or claims to enforce a router kill switch.
2. Beryl 7 is treated as a GL.iNet/OpenWrt appliance. Walbird VM/server scripts are not run on it.
3. Raspberry Pi 5 compatibility is a testable target, not an assumption. Exact OS, architecture, kernel, systemd, TUN, firewall, DNS, and route behavior must be recorded.
4. A configuration file, running process, Tailscale handshake, or sing-box health check is not end-to-end verification.
5. No direct WAN fallback is considered safe for a fail-closed bubble.
6. Secrets stay on their target device or protected Android Keystore storage and never enter ordinary Room records, logs, or backups.

## Workstreams and patches

### A. Foundation and deterministic domain logic

- Add pure Kotlin bubble models and evaluators.
- Define explicit states: `NOT_CONFIGURED`, `INCOMPLETE`, `AWAITING_VERIFICATION`, `READY_FOR_TESTING`, `VERIFIED_FOR_DEPARTURE`, `OPERATIONAL`, `DEGRADED`, and `FAILED`.
- Add subnet-overlap validation for travel, home, and Tailscale ranges.
- Require independent evidence for tunnel route reachability, DNS containment, IPv6 containment, firewall enforcement, and residential egress.
- Add unit tests for stale evidence, failover blocking, negative usage samples, and configuration-versus-verification separation.

**Gate:** pure domain tests pass without Android or network access.

### B. Persistence and backup integration

- Add Room entities for bubble configuration, nodes, observations, verifications, incidents, failover events, usage snapshots, and configuration revisions.
- Add a forward migration; never recreate `nomad.db`.
- Add DAO flows and repository methods.
- Extend JSON backups with versioned optional bubble sections so older backups remain restorable.
- Validate IDs, timestamps, state enums, subnet syntax, and secret exclusion before restore.
- Keep manual evidence distinct from router-reported and end-to-end evidence.

**Gate:** migration tests preserve existing user data; backup round-trip tests preserve bubble records; malformed bubble data refuses restore without changes.

### C. Supervisory communication

Preferred order:

1. Authenticated private-network API/agent on the Pi and, separately, a Beryl-compatible status adapter.
2. Tailscale-only management path with explicit node authorization.
3. Manual evidence workflow when no authenticated adapter exists.

The Android app must show source and method for every observation. It must not silently treat a manual record as live telemetry.

**Gate:** management endpoints are unreachable from the public WAN, credentials are rotatable, and each adapter has a timeout, freshness limit, and failure state.

### D. Network enforcement

On the actual enforcement device, implement and test:

- authorized travel LAN only;
- verified transport route only;
- DNS forced through the intended resolver;
- IPv6 disabled or contained explicitly;
- direct WAN blocked when transport is unavailable;
- management interfaces isolated from untrusted WAN;
- reboot persistence and recovery.

Do not implement this by adding Android VPN behavior unless the user explicitly chooses Android as the enforcement device; the stated architecture assigns enforcement to the gateway/home anchor.

**Gate:** all ten interruption, leak, recovery, and drift tests pass and produce timestamped evidence.

### E. Walbird Linux support

- Pin sing-box versions for repeatable deployments and verify release checksums.
- Preserve a config and binary rollback before replacement.
- Validate configuration before service restart.
- Keep server, Linux client VM, Raspberry Pi candidate, and Beryl appliance profiles separate.
- Use persistent SSH known-hosts for provisioned servers.
- Provide a read-only verification command that emits evidence without changing firewall, routes, or services.

**Gate:** `setup-server.sh` and `setup-singbox.sh` pass shell syntax checks, dry-run checks, config validation, and rollback tests in a disposable Linux VM.

### F. Android dashboard and operations

- Add a Network Bubble dashboard using existing NOMAD-OS design language.
- Show configured, observed, verified, stale, degraded, failed, and unknown states separately.
- Add only real actions: run an authenticated check, record manual evidence, record incident, record usage, and view runbook/history.
- Surface stale heartbeat, DNS/IPv6 leak, direct-WAN exposure, home-anchor failure, drift, and recovery failure.
- Add WorkManager only for authenticated, bounded polling; do not imply that background polling itself is enforcement.

**Gate:** UI state is derived from persisted evidence and readiness evaluators; no success button is a simulation.

### G. Travel-readiness release gate

A departure-ready result requires:

- configured topology with no subnet overlap;
- current observations within their freshness windows;
- firewall and DNS enforcement independently verified;
- tunnel interruption tested;
- direct WAN and IPv6 bypass tests passed;
- residential egress verified as authorized;
- reboot recovery passed;
- no unresolved critical incident;
- configuration revision recorded;
- usage baseline recorded;
- rollback/runbook available offline.

Otherwise the app must report `AWAITING_VERIFICATION`, `DEGRADED`, or `FAILED` rather than `VERIFIED_FOR_DEPARTURE`.

## Patch sequence

1. Pure domain and tests.
2. Room migration, DAO, repository, and backup versioning.
3. Read-only Walbird verifier and hardened installer rollback.
4. Authenticated Pi/Beryl adapters or explicit manual evidence path.
5. ViewModel and dashboard integration.
6. Operational runbook, release build, migration/backup tests, and disposable-host verification.
7. Hardware acceptance on the exact Beryl firmware and Pi image.

## Definition of done

The work is complete only when the Android app, Room backup/restore, evidence adapters/manual workflow, dashboard, Walbird scripts, runbook, verification records, and rollback paths are connected and tested. A generated config, successful process start, or successful Tailscale handshake alone is never a completion signal.
