# NOMAD OS local API (0.4.0)

NOMAD OS runs an MCP server (JSON over HTTP) on the phone itself, so CortexBoard and the wealth-desk
agents can read and update it. Turn it on in **Agents → API**.

- Address: `http://127.0.0.1:8791/mcp` (the port can be changed). It listens on loopback only, never on Wi-Fi.
- From a computer: `adb forward tcp:8791 tcp:8791`, then use the same address.
- Auth: `Authorization: Bearer <token>`. Each client gets its own token in Agents → API → Clients, and
  every write is logged in the integration audit under that client.
- Background: with "keep running" on, a foreground service with a quiet notification keeps it reachable.

## Switches
Each area has its own Read and Write switch: Command, Finance, Travel, Comply, Safety, Reminders,
Integrations, Arbitrage, Wealth desk. The emergency packet has a separate switch and starts off.
The wealth desk is visible only to wealth-desk agents, never to CortexBoard.

## Tools
| Area | Read | Write |
|---|---|---|
| Command | `nomad_overview` | |
| Finance | `finance_summary`, `list_transactions`, `list_recurring_income`, `list_fx_rates` | `add_transaction`, `delete_transaction`, `record_recurring_income`, `save_recurring_income`, `delete_recurring_income`, `save_budget`, `delete_budget`, `save_fx_rate`, `delete_fx_rate`, `save_profile` |
| Travel | `list_destinations`, `list_itinerary` | `save_destination`, `delete_destination`, `save_itinerary_leg`, `delete_itinerary_leg` |
| Comply | `list_rules`, `stay_checks` | `save_rule`, `delete_rule` |
| Safety | `list_readiness`, `list_documents`, `emergency_packet` | `save_readiness`, `delete_readiness`, `set_document_in_packet` |
| Reminders | `list_reminders` | `add_reminder`, `complete_reminder`, `delete_reminder` |
| Integrations | `list_connections`, `list_account_events`, `list_audit` | |
| Arbitrage | `list_opportunities` | `set_opportunity_status` (RECOMMENDED, NEEDS_REVIEW, DISMISSED) |
| Wealth desk | `wealth_inbox`, `wealth_desk`, `get_wealth_soul`, `wealth_proposals` | `wealth_note`, `wealth_propose`, `wealth_withdraw`, `wealth_mark_done` |

Every write goes through `NomadCommands`, the same code the screens use, so the data rules in
`PRODUCT_SCOPE.md` hold for the API too: actual transactions only, the reserve lock, no Thailand,
Zhengzhou stays, CONFIRMED needs a confirmation reference, rules need a source.

Never available through the API: document contents, backups and restores, gateway credentials, and
approvals that pay someone or send a message (approve-to-contact and approve-to-buy stay in the app).

## CortexBoard
CortexBoard 0.3.1+: SYS → MCP UPLINKS → **◇ NOMAD OS** fills in the address; paste the CortexBoard
token from NOMAD OS. Its brain then sees the NOMAD tools as `nomad__…`.

## Wealth desk
Six Hermes agents with their soul.md files in `app/src/main/assets/wealth/` (also loaded into the
app, where you can edit them; each edit is a new version):
`wealth-lead`, `treasury`, `trading-desk`, `tax-residency`, `risk-protection`, `income-growth`.
Each runs as its own Hermes profile with its own token (issued under its id). They post notes and
proposals; Ant approves or rejects proposals in Agents → Wealth desk. Approving records the
decision; NOMAD OS itself never moves money or trades.
