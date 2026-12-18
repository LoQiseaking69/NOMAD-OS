# Product scope and safety rules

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
- Account integrations and Custom MCP gateway
- Electronics service-arbitrage recommendations

## Integrations and arbitrage scope
- Provider connectors use authenticated, least-privilege gateways; Android stores only Keystore secret references.
- Account streams use idempotent event keys, cursors, offline cache, freshness thresholds, and explicit stale/error states.
- Fiverr MCP is used for electronics-sector discovery, seller vetting, gig comparison, and project scoping.
- Recommendations normalize price, delivery, ratings, revisions, availability, margin, quality, turnaround, and risk.
- Messaging, checkout, purchase, requirement submission, revision requests, and delivery acceptance require separate human approval.
- No provider response, margin, availability, order, payment, or execution is fabricated when a connector is unavailable.
- External account writes and marketplace actions are audited and kept separate from sourced recommendations.

## Network Bubble scope
- Travel gateway: GL.iNet Beryl 7 (GL-MT3600BE)
- Cellular uplink: Popcorn Mobile through a compatible external tethering host
- Travel LAN: `10.88.1.0/24`
- Home anchor: Raspberry Pi 5 at `10.88.0.2`
- Home LAN: `10.88.0.0/24`
- Tailscale range: `100.64.0.0/10`
- Authorized transports: Tailscale and Walbird-managed sing-box
- Authorized U.S. residential egress
- Firewall, DNS, route, usage, incident, and verification evidence

The Beryl 7 is the travel gateway, not the cellular modem. Walbird Linux provisioning scripts are not assumed to run on Beryl firmware. Raspberry Pi and Beryl compatibility must be tested against the exact installed operating system or firmware before being treated as operational.

## Network Bubble safety rules
1. Configuration does not equal verification. A config file, running process, or successful Tailscale handshake is not proof of end-to-end operation.
2. Verify tunnel reachability, DNS protection, IPv6 behavior, firewall enforcement, direct-WAN blocking, residential egress, route restoration, reboot recovery, and configuration drift independently.
3. Use `TAILSCALE`, `SINGBOX_WALBIRD`, or a deliberately defined `HYBRID` mode. Hybrid mode must define primary transport, route/DNS precedence, failover, recovery, and conflict behavior.
4. If the verified transport fails, affected client traffic must be blocked. No direct WAN, unverified proxy, DNS, IPv6, or unintended broadband fallback is allowed.
5. Keep configuration, observation, verification, assumption, stale evidence, and failure states distinct.
6. Every observation records its source, method, timestamp, configuration revision, result, details, and freshness threshold.
7. Android supervises and records evidence; the gateway and home anchor enforce network policy. Android does not require root, run router daemons, or claim to enforce the network kill switch.
8. Do not store private keys, Tailscale auth keys, sing-box credentials, passwords, or API tokens in plaintext records, logs, or ordinary backups.
9. Do not claim complete data accounting when provider or router data is unavailable. The initial planning threshold is 50 GB/month, with warnings at 70%, 90%, and 100%.

## Network Bubble readiness states
- `NOT_CONFIGURED`
- `INCOMPLETE`
- `AWAITING_VERIFICATION`
- `READY_FOR_TESTING`
- `VERIFIED_FOR_DEPARTURE`
- `OPERATIONAL`
- `DEGRADED`
- `FAILED`

`VERIFIED_FOR_DEPARTURE` requires current evidence, no subnet overlap, verified firewall/DNS/IPv6 behavior, successful interruption and recovery tests, authorized residential egress, no critical incident, a usage baseline, and an offline recovery runbook.

## Non-negotiable data rules
1. Never mix actual transactions with estimates or forecasts.
2. Every external immigration or tax fact must carry source URL, jurisdiction, retrieval timestamp, effective date (if known), and verification status.
3. Never infer permission to work from permission to enter or reside.
4. Never mark a visa, booking, policy, or payment as confirmed without a verifiable confirmation record.
5. Keep the emergency reserve separate from ordinary spendable balance.
6. No Thailand destinations or itinerary suggestions.
7. User-entered data remains distinguishable from sourced data.
8. Offline mode must preserve read/write access to the local ledger and saved documents.
9. Backup and restore must validate imported data and never silently overwrite valid data with incomplete or corrupt content.
10. Ordinary exports must exclude secret material.

## Initial user configuration
- Initial capital: USD 10,000
- Recurring monthly income: USD 900
- Protected reserve: USD 5,000
- Income milestones: USD 1,200, USD 1,800, USD 2,500
- Countries: Georgia, China, Vietnam, Japan
- China city that must remain in the destination set: Zhengzhou
