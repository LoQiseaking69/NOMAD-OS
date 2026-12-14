# Product scope and safety rules

## Product mission

NOMAD-OS is an offline-first Android command center for planning, documenting, and operating an international nomadic lifestyle. It combines personal finance, travel and immigration readiness, encrypted documents, emergency preparation, and supervision of an authorized private network bubble.

The application is a supervisory control plane. It does not replace the gateway, home anchor, firewall, DNS resolver, tunnel service, or residential egress device that enforce network policy.

## Core modules

- Command dashboard
- Finance ledger and runway
- Destination intelligence
- Immigration compliance
- Itinerary and transport
- Accommodation and local cost model
- Encrypted document vault
- Health, insurance, and emergency readiness
- Tax and financial residency tracker
- Network Bubble supervision and verification evidence
- Connectivity and communications
- Offline data and backup/recovery

## Network Bubble scope

The Network Bubble represents and supervises the intended authorized topology:

- Popcorn Mobile cellular uplink
- External cellular tethering host
- GL.iNet Beryl 7 travel gateway
- Travel LAN `10.88.1.0/24`
- Firewall and fail-closed policy
- Protected DNS resolver
- Active authorized transport
- Tailscale node and subnet route
- sing-box and Walbird-managed services
- Raspberry Pi 5 home anchor at `10.88.0.2`
- Home LAN `10.88.0.0/24`
- Tailscale range `100.64.0.0/10`
- Authorized U.S. residential egress
- Authorized client devices
- Observations, verifications, incidents, configuration revisions, and usage snapshots

The Beryl 7 is the travel gateway, not the cellular modem. Popcorn Mobile compatibility must be established through an external compatible tethering host. Walbird Linux provisioning scripts are not assumed to run on GL.iNet firmware or on the Beryl 7.

The Raspberry Pi 5 and Beryl 7 are separate deployment targets. Their exact operating system, firmware, architecture, package availability, firewall behavior, DNS behavior, IPv4/IPv6 behavior, route persistence, and reboot recovery must be tested on the actual hardware before operational claims are made.

## Network Bubble operating modes

The supported modes are:

- `TAILSCALE`: the authorized private-network path is provided by Tailscale.
- `SINGBOX_WALBIRD`: the verified Walbird-managed sing-box path is primary.
- `HYBRID`: a deliberately defined primary and secondary transport with explicit route precedence, DNS precedence, failover rules, health requirements, conflict detection, and recovery behavior.

`HYBRID` must never mean unrestricted simultaneous routing. If no transport is verified, affected client traffic must be blocked rather than sent directly over the cellular, Wi-Fi, or other public WAN.

## Network Bubble evidence rules

NOMAD-OS must distinguish configuration from tested operation. A configuration file, running process, successful Tailscale handshake, or reachable local proxy does not prove end-to-end operation.

Every observation or verification records, where applicable:

- Unique identifier
- Node and service identity
- Observation or test type
- Result and evidence state
- Timestamp
- Source and verification method
- Configuration revision
- Evidence and error details
- Expiration or staleness threshold

Evidence sources include manual entry, application-reported state, router-reported state, home-anchor-reported state, network probe, and successful end-to-end verification. Manual or assumed information must not be promoted to live telemetry or verified operational status.

Independent verification is required for:

1. Normal connectivity
2. Tunnel interruption
3. Firewall enforcement
4. Direct WAN blocking
5. DNS behavior during interruption
6. IPv6 containment or deliberate disablement
7. Route restoration
8. Reboot persistence
9. Unexpected interface activation
10. Configuration drift
11. Authorized residential egress
12. Home-anchor reachability and subnet routing

## Network Bubble readiness states

The application uses explicit operational states:

- `NOT_CONFIGURED`
- `INCOMPLETE`
- `AWAITING_VERIFICATION`
- `READY_FOR_TESTING`
- `VERIFIED_FOR_DEPARTURE`
- `OPERATIONAL`
- `DEGRADED`
- `FAILED`

Configured infrastructure is not necessarily verified infrastructure. A connected tunnel is not necessarily a verified residential route. A stale observation cannot qualify as current verification. A manually recorded check must remain identifiable as manual.

The application must not report `VERIFIED_FOR_DEPARTURE` unless the current evidence satisfies the departure gates and no critical incident is unresolved.

## Network security boundaries

The gateway and home anchor enforce network policy independently of Android. NOMAD-OS must not:

- Require root access
- Modify Android's system firewall
- Run router daemons inside the app
- Perform unauthorized packet inspection
- Expose router or home-anchor management interfaces to the public internet
- Embed permanent administrative credentials
- Store raw private keys, Tailscale auth keys, sing-box credentials, passwords, or API tokens in plaintext records, logs, or ordinary backups
- Claim that a kill switch works without a successful interruption test

Secrets use Android Keystore or an appropriate protected provisioning mechanism. Operational metadata and verification evidence remain separate from secret material.

## Fail-closed policy

The desired traffic policy is:

`Authorized LAN → Verified encrypted route → Authorized egress`

If the required transport becomes unavailable, affected client traffic is blocked. Direct WAN fallback, unverified proxy fallback, DNS escape, IPv6 bypass, unintended domestic broadband routing, and exposed management interfaces are not acceptable defaults.

## Data usage accounting

The initial planning threshold is 50 GB per month. This is a soft planning threshold, not a claim about a provider's actual cap or policy. The app supports configurable warnings at 70%, 90%, and 100% and distinguishes provider-reported, router-reported, application-calculated, estimated, and manually entered usage.

Where provider or router data is unavailable, NOMAD-OS must label values as estimated or incomplete and must not claim complete accounting.

## Non-negotiable data rules

1. Never mix actual transactions with estimates or forecasts.
2. Every external immigration or tax fact must carry source URL, jurisdiction, retrieval timestamp, effective date (if known), and verification status.
3. Never infer permission to work from permission to enter or reside.
4. Never mark a visa, booking, policy, or payment as confirmed without a verifiable confirmation record.
5. Keep the emergency reserve separate from ordinary spendable balance.
6. No Thailand destinations or itinerary suggestions.
7. User-entered data remains distinguishable from sourced data.
8. Offline mode must preserve read/write access to the local ledger and saved documents.
9. Network configuration must remain distinguishable from observation, verification, assumption, stale evidence, and failure.
10. Backup and restore must preserve existing user data, validate imported records before applying them, and never silently overwrite valid data with incomplete or corrupt content.
11. Ordinary exports must exclude secret material.
12. A successful handshake, process start, or configuration check must never be represented as end-to-end operational verification.

## Departure-readiness gates

Before international departure, the application should require:

- No overlap between home, travel, and Tailscale subnets
- Complete node and transport configuration
- Current observations within their freshness windows
- Independently verified firewall and DNS enforcement
- Successful tunnel interruption and direct-WAN blocking tests
- IPv6 behavior explicitly verified
- Successful route restoration and reboot recovery
- Authorized residential egress verified
- Home anchor reachable where required
- No unresolved critical incident or configuration drift
- Current usage baseline and threshold settings
- Offline runbook, recovery instructions, and evidence history available

If a gate cannot be verified, the app must clearly report that the bubble is not verified for departure.

## Initial user configuration

- Initial capital: USD 10,000
- Recurring monthly income: USD 900
- Protected reserve: USD 5,000
- Income milestones: USD 1,200, USD 1,800, USD 2,500
- Countries: Georgia, China, Vietnam, Japan
- China city that must remain in the destination set: Zhengzhou
