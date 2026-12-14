# NOMAD-OS / Walbird Network Bubble Integration

## Scope and evidence boundary

This report is based on static inspection of the public Walbird repository at commit `bc551d1` and the NOMAD-OS repository at commit `c5be857`. No provisioning script was executed and no production device was contacted. A script, generated configuration, or successful process start is not treated as operational verification.

The requested source attachment ends mid-sentence at line 792, so this document records the verified first-stage findings rather than inventing the missing requirements.

## Walbird architecture

Walbird is a shell-script toolkit for installing and operating sing-box on conventional Linux systems. Its principal paths are:

- `provision-server.sh`: an interactive Google Cloud / existing-VPS provisioner using SSH and SCP.
- `setup-server.sh`: a root/systemd installer that downloads sing-box, generates a VLESS + REALITY server configuration, creates a service, and applies host hardening.
- `setup-singbox.sh`: a Linux client-side installer/configurator that consumes server parameters, optionally enables TUN mode, creates a systemd service, and runs a proxy health check.
- `configure-vm.sh`: client VM configuration and routing setup; it is intended for a Linux VM rather than an Android or embedded-router runtime.

The repository contains no Android library, no Room integration, no authenticated supervisory API, no Beryl-specific package feed, and no Raspberry Pi-specific deployment manifest.

## Script-by-script compatibility

| Component | Conventional Linux server | Raspberry Pi 5 | Beryl 7 | NOMAD-OS supervision |
|---|---:|---:|---:|---|
| `provision-server.sh` | Compatible with stated SSH/GCP assumptions | Not its purpose | Unsupported | Observe deployment result only; never execute from the app |
| `setup-server.sh` | Compatible where root + systemd exist | Potentially adaptable on 64-bit Raspberry Pi OS; unverified | Unsupported/unverified | Supervise service/config evidence through a protected agent or manual evidence |
| `setup-singbox.sh` | Compatible where root + systemd + TUN exist | Potentially adaptable; TUN, architecture, kernel and systemd require testing | Unsupported/unverified | Supervise health evidence; do not claim router enforcement |
| `configure-vm.sh` | VM/Linux-specific assumptions | Requires adaptation and review | Unsupported/unverified | Not directly runnable by Android |

The scripts include package-manager detection, downloads from GitHub and third-party mirrors, systemd assumptions, root operations, firewall changes, sysctl changes, and in some cases host-wide SSH/security changes. These are materially different from GL.iNet firmware behavior and must not be copied into Beryl firmware without a separate target-specific port.

## Raspberry Pi deployment assessment

The Pi 5 is the most plausible Walbird host, but compatibility is not yet verified. Required evidence before deployment includes:

1. Raspberry Pi OS architecture and kernel version.
2. Availability of systemd, `/dev/net/tun`, nftables/iptables behavior, and the selected firewall manager.
3. Whether sing-box's selected build supports the Pi architecture.
4. Whether subnet forwarding, return routes, DNS, and the authorized residential egress path are configured outside the script assumptions.
5. Whether installing Walbird changes an existing firewall or DNS service.
6. A rollback snapshot and a test plan for reboot, tunnel interruption, direct-WAN blocking, DNS leakage, IPv6, and route restoration.

Walbird's current server provisioner is not a home-anchor orchestrator. It provisions a Google Cloud-style VPS and should not be represented as configuring the Pi or home residential egress.

## Beryl 7 assessment

The Beryl 7 is a GL.iNet/OpenWrt-derived travel gateway, not a conventional Linux server. The inspected Walbird scripts do not establish compatibility with GL.iNet's firmware, package feeds, service manager policy, storage layout, firewall frontend, or TUN support. Therefore:

- Do not run `setup-server.sh`, `setup-singbox.sh`, or `configure-vm.sh` on the Beryl 7.
- Do not assume an OpenWrt package is installable or supported merely because it exists upstream.
- Do not expose LuCI, SSH, sing-box, or a management API to the public WAN for app convenience.
- Treat Beryl-specific sing-box and policy-routing work as a separate adapter that must be tested against the exact firmware build and target architecture.
- The cellular device remains an external tethering host; the Beryl 7 should not be modeled as having an internal Popcorn Mobile modem/eSIM.

Exact Beryl firmware version, package availability, USB tether behavior, IPv4/IPv6 behavior, and reboot persistence remain unverified until hardware access and a firmware-specific test record are available.

## Security implications

The scripts are operational provisioning tools, not a trust boundary. Important concerns for production adaptation include:

- `provision-server.sh` uses SSH/SCP and persists provisioning state; it must never receive permanent credentials from Android.
- `setup-server.sh` downloads release artifacts and mirror fallbacks; production use should pin versions and verify signed or independently trusted checksums before installation.
- Root-level firewall, sysctl, SSH, DNS, and systemd changes require a review against the existing host policy and a rollback path.
- A sing-box process being active proves only process state. It does not prove route reachability, DNS containment, IPv6 containment, residential egress, or fail-closed behavior.
- A Tailscale handshake likewise does not prove that subnet routes or exit-node traffic work.

## NOMAD-OS integration boundary

NOMAD-OS remains an Android supervisory control plane. The new `domain/bubble/BubbleDomain.kt` subsystem is intentionally pure Kotlin and provides deterministic models/evaluators for:

- explicit configuration versus evidence state;
- subnet-overlap detection;
- independent tunnel, firewall, DNS, IPv6, and residential-egress checks;
- fail-closed readiness decisions;
- stale evidence handling;
- usage accounting with negative-sample protection; and
- failover blocking decisions.

The accompanying tests demonstrate that a configured network is only `READY_FOR_TESTING`, while `OPERATIONAL` requires independent end-to-end evidence. No UI, router daemon, packet interception, root access, or fake telemetry is added by this slice.

The next integration stage should add Room entities/migrations and an authenticated, private-network-only evidence adapter. If no such adapter is available, NOMAD-OS must use manual evidence records explicitly labeled as manual and must not promote them to live telemetry.

## Required verification matrix

Before departure readiness can be granted, record successful evidence for normal connectivity, tunnel interruption, firewall enforcement, direct-WAN blocking, DNS behavior during interruption, IPv6 behavior, route restoration, reboot persistence, unexpected-interface activation, and configuration drift. Each record needs a timestamp, source, method, configuration revision, result, details, and staleness threshold.

## Rollback and recovery

Any target deployment must preserve the previous firewall, DNS, routing, service, and configuration state. The rollback procedure must be tested on the target hardware before the system is considered `VERIFIED_FOR_DEPARTURE`. A generated config or successful installer exit is not sufficient evidence.
