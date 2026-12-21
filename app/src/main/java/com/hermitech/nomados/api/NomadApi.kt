package com.hermitech.nomados.api

import com.hermitech.nomados.NomadCommands
import com.hermitech.nomados.Plan
import com.hermitech.nomados.UiState
import com.hermitech.nomados.data.DestinationEntity
import com.hermitech.nomados.data.EmergencyPacket
import com.hermitech.nomados.data.IntegrationAuditEntity
import com.hermitech.nomados.data.NomadDao
import com.hermitech.nomados.data.ReadinessItemEntity
import com.hermitech.nomados.data.SourcedFactEntity
import com.hermitech.nomados.deriveState
import com.hermitech.nomados.domain.BookingStatus
import com.hermitech.nomados.domain.Direction
import com.hermitech.nomados.domain.Fx
import com.hermitech.nomados.domain.Money
import com.hermitech.nomados.loadDb
import com.hermitech.nomados.wealth.NOTE_STATES
import com.hermitech.nomados.wealth.PROPOSAL_KINDS
import com.hermitech.nomados.wealth.ProposalStatus
import com.hermitech.nomados.wealth.WealthDao
import com.hermitech.nomados.wealth.WealthNoteEntity
import com.hermitech.nomados.wealth.WealthProposalEntity
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

/** A refusal whose message is safe and useful to show the caller. */
class ApiError(message: String) : Exception(message)

/**
 * NOMAD OS as MCP tools: every area of the app, read and write, behind the switches in
 * [ApiConfig]. Writes go through [NomadCommands], so the API keeps exactly the app's data rules,
 * and every call is written to the integration audit under the client that made it.
 *
 * What stays out on purpose: document contents (the vault never leaves the app), backups and
 * restores, gateway credentials, and approvals that lead to a real payment or message.
 */
class NomadApi(
    private val dao: NomadDao,
    private val wealth: WealthDao,
    private val config: () -> ApiConfig,
    private val now: () -> Long = System::currentTimeMillis,
    private val today: () -> LocalDate = { LocalDate.now() },
) {
    private val commands = NomadCommands(dao, today)

    class Tool(
        val name: String, val area: ApiArea, val write: Boolean, val description: String, val schema: JSONObject,
        val destructive: Boolean = false, val run: suspend (args: JSONObject, client: String) -> Any,
    )

    private suspend fun state(): UiState = deriveState(dao.loadDb(), today())

    /** The tools [client] may use under the current switches. */
    fun toolsFor(client: String): List<Tool> {
        val c = config()
        val agent = client != ApiConfig.CORTEXBOARD
        return tools.filter { t ->
            // The wealth desk is personal: only its own agents see it, never CortexBoard.
            if (t.area == ApiArea.WEALTH) agent && (if (t.write) ApiArea.WEALTH in c.write else ApiArea.WEALTH in c.read)
            else if (t.write) t.area in c.write else t.area in c.read && (t.name != "emergency_packet" || c.emergencyPacket)
        }
    }

    /** Handles one JSON-RPC message. Null for notifications. */
    suspend fun handle(rpc: JSONObject, client: String): JSONObject? {
        val id = rpc.opt("id")
        val method = rpc.optString("method")
        if (!rpc.has("id")) return null
        return when (method) {
            "initialize" -> result(id, JSONObject().put("protocolVersion", rpc.optJSONObject("params")?.optString("protocolVersion")?.ifBlank { null } ?: PROTOCOL)
                .put("capabilities", JSONObject().put("tools", JSONObject()))
                .put("serverInfo", JSONObject().put("name", "nomad-os").put("version", VERSION))
                .put("instructions", "NOMAD OS, Ant's international lifestyle command center. You are connected as $client. Amounts are in minor units (cents) with a formatted copy. Records follow NOMAD OS's data rules; a refused write says why."))
            "ping" -> result(id, JSONObject())
            "tools/list" -> result(id, JSONObject().put("tools", JSONArray(toolsFor(client).map { t ->
                JSONObject().put("name", t.name).put("description", t.description).put("inputSchema", t.schema)
                    .put("annotations", JSONObject().put("readOnlyHint", !t.write).put("destructiveHint", t.destructive).put("openWorldHint", false))
            })))
            "tools/call" -> {
                val params = rpc.optJSONObject("params") ?: JSONObject()
                val name = params.optString("name")
                val args = params.optJSONObject("arguments") ?: JSONObject()
                result(id, call(name, args, client))
            }
            else -> JSONObject().put("jsonrpc", "2.0").put("id", id).put("error", JSONObject().put("code", -32601).put("message", "method not found: $method"))
        }
    }

    private suspend fun call(name: String, args: JSONObject, client: String): JSONObject {
        val tool = toolsFor(client).firstOrNull { it.name == name }
        val (text, error) = try {
            if (tool == null) throw ApiError(if (tools.any { it.name == name }) "$name is switched off for $client in NOMAD OS → Agents → API" else "no tool $name")
            val out = tool.run(args, client)
            (if (out is String) out else (out as? JSONObject)?.toString(2) ?: (out as JSONArray).toString(2)) to false
        } catch (e: ApiError) { "ERROR: ${e.message}" to true
        } catch (e: Exception) { "ERROR: $name failed: ${e.message ?: e.javaClass.simpleName}" to true }
        if (tool?.write == true || error) runCatching {
            dao.addAudit(IntegrationAuditEntity(action = "API_${name.uppercase()}", target = client, decision = if (error) "REFUSED" else "DONE",
                details = (if (error) text else args.toString()).take(600), actor = "API:$client"))
        }
        if (client != ApiConfig.CORTEXBOARD) runCatching { wealth.touch(client, now()) }
        return JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text))).put("isError", error)
    }

    // ---- helpers
    private fun result(id: Any?, r: JSONObject) = JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", r)
    private fun JSONObject.need(key: String): String = optString(key).trim().ifEmpty { throw ApiError("$key is required") }
    private fun JSONObject.long(key: String): Long = if (has(key)) optLong(key) else throw ApiError("$key is required")
    private fun JSONObject.date(key: String): LocalDate = runCatching { LocalDate.parse(need(key)) }.getOrElse { throw ApiError("$key must be a date like 2026-12-24") }
    private fun JSONObject.optDate(key: String): LocalDate? = optString(key).ifBlank { null }?.let { runCatching { LocalDate.parse(it) }.getOrElse { throw ApiError("$key must be a date like 2026-12-24") } }
    private fun money(minor: Long?, currency: String) = JSONObject().put("minor", minor ?: JSONObject.NULL).put("currency", currency).put("text", minor?.let { Money.format(it, currency) } ?: JSONObject.NULL)
    private fun day(epoch: Long?) = epoch?.let { LocalDate.ofEpochDay(it).toString() } ?: JSONObject.NULL
    private fun at(millis: Long?) = millis?.let { Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL
    private suspend fun apply(plan: Plan, what: String): JSONObject = when (plan) {
        is Plan.Rejected -> throw ApiError(plan.reason)
        is Plan.Accepted -> JSONObject().put("done", what).put("id", plan.run() ?: JSONObject.NULL).put("note", plan.note ?: JSONObject.NULL)
    }

    private fun schema(vararg props: Triple<String, String, String>, required: List<String> = emptyList()) = JSONObject().put("type", "object").put("properties", JSONObject().apply {
        props.forEach { (n, type, desc) ->
            val p = JSONObject().put("description", desc)
            if (type.startsWith("enum:")) p.put("type", "string").put("enum", JSONArray(type.removePrefix("enum:").split('|'))) else p.put("type", type)
            put(n, p)
        }
    }).also { if (required.isNotEmpty()) it.put("required", JSONArray(required)) }
    private fun s(n: String, d: String) = Triple(n, "string", d)
    private fun i(n: String, d: String) = Triple(n, "integer", d)
    private fun b(n: String, d: String) = Triple(n, "boolean", d)
    private fun e(n: String, values: List<String>, d: String) = Triple(n, "enum:" + values.joinToString("|"), d)

    // ---- the tool set
    val tools: List<Tool> = buildList {
        fun read(name: String, area: ApiArea, d: String, sc: JSONObject = schema(), run: suspend (JSONObject, String) -> Any) = add(Tool(name, area, false, d, sc, run = run))
        fun write(name: String, area: ApiArea, d: String, sc: JSONObject, destructive: Boolean = false, run: suspend (JSONObject, String) -> Any) = add(Tool(name, area, true, d, sc, destructive, run))

        // Command center
        read("nomad_overview", ApiArea.OVERVIEW, "The command center: spendable balance, reserve, runway, this month's flow, deadlines, current or next stay and what needs attention.") { _, _ ->
            val st = state(); val f = st.finance; val base = st.profile.baseCurrency
            val next = st.legs.filter { it.stay != null && !it.stay.depart.isBefore(st.today) }.minByOrNull { it.leg.arriveEpochDay }
            JSONObject().put("today", st.today.toString()).put("base_currency", base)
                .put("spendable", money(f?.spendableMinor, base)).put("balance", money(f?.balanceMinor, base)).put("reserve", money(f?.reserveMinor, base))
                .put("reserve_intact", f?.reserveIntact ?: JSONObject.NULL).put("runway_months", f?.runwayMonths ?: "covered by recurring income")
                .put("month_income", money(f?.monthIncomeMinor, base)).put("month_spending", money(f?.monthExpenseMinor, base))
                .put("current_or_next_stay", next?.let { JSONObject().put("city", it.destination?.city).put("country", it.destination?.country).put("arrive", it.stay!!.arrive.toString()).put("depart", it.stay.depart.toString()) } ?: JSONObject.NULL)
                .put("attention", JSONObject().put("overdue_deadlines", st.overdue.size).put("budgets_over", st.budgetStatuses.count { it.overBudget })
                    .put("itinerary_issues", st.itineraryIssues.size).put("overstays", st.assessments.count { it.overstay }).put("income_to_record", st.pendingRecurringCount))
                .put("next_deadlines", JSONArray(st.upcoming.take(8).map { JSONObject().put("title", it.title).put("due", it.due.toString()).put("source", it.source.name) }))
        }

        // Finance
        read("finance_summary", ApiArea.FINANCE, "Balance, reserve, burn and runway, budgets against spending, income milestones and the last six months of income and spending.") { _, _ ->
            val st = state(); val f = st.finance; val base = st.profile.baseCurrency
            JSONObject().put("base_currency", base)
                .put("snapshot", f?.let { JSONObject().put("balance", money(it.balanceMinor, base)).put("spendable", money(it.spendableMinor, base)).put("reserve", money(it.reserveMinor, base))
                    .put("monthly_burn", money(it.monthlyBurnMinor, base)).put("burn_basis", it.burnBasis.name).put("net_monthly_burn", money(it.netMonthlyBurnMinor, base))
                    .put("recurring_income", money(it.recurringIncomeMinor, base)).put("runway_months", it.runwayMonths ?: JSONObject.NULL).put("reserve_intact", it.reserveIntact)
                    .put("foreign_entries_without_rate", it.excludedForeignCount).put("foreign_entries_converted", it.convertedForeignCount) } ?: JSONObject.NULL)
                .put("profile", JSONObject().put("starting_capital", money(st.profile.startingCapitalMinor, base)).put("protected_reserve", money(st.profile.protectedReserveMinor, base)).put("reserve_locked", st.profile.reserveLocked))
                .put("budgets", JSONArray(st.budgetStatuses.map { JSONObject().put("category", it.category).put("limit", money(it.limitMinor, base)).put("spent", money(it.spentMinor, base)).put("over", it.overBudget) }))
                .put("milestones", JSONArray(st.milestones.map { JSONObject().put("target", money(it.targetMinor, base)).put("reached", it.reached).put("progress", it.fraction.toDouble()) }))
                .put("monthly_flows", JSONArray(st.monthlyFlows.map { JSONObject().put("month", it.month.toString()).put("income", money(it.incomeMinor, base)).put("spending", money(it.expenseMinor, base)) }))
                .put("recurring_income_to_record", st.pendingRecurringCount)
        }
        read("list_transactions", ApiArea.FINANCE, "Actual transactions, newest first. Filter by text, category, direction or date.", schema(
            s("query", "Text in the category or note"), s("since", "Earliest date, YYYY-MM-DD"), e("direction", listOf("INCOME", "EXPENSE"), "Only income or only spending"), i("limit", "Default 50, at most 500")
        )) { a, _ ->
            val since = a.optDate("since"); val q = a.optString("query").trim().lowercase(); val dir = a.optString("direction")
            JSONArray(state().transactions.asSequence()
                .filter { since == null || it.occurredAtEpochMillis >= since.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
                .filter { q.isEmpty() || it.category.lowercase().contains(q) || it.note?.lowercase()?.contains(q) == true }
                .filter { dir.isEmpty() || it.direction == dir }
                .sortedByDescending { it.occurredAtEpochMillis }.take(a.optInt("limit", 50).coerceIn(1, 500))
                .map { t -> JSONObject().put("id", t.id).put("amount", money(t.amountMinor, t.currency)).put("direction", t.direction).put("category", t.category)
                    .put("occurred_at", at(t.occurredAtEpochMillis)).put("note", t.note ?: JSONObject.NULL).put("recurring", t.isRecurring).put("reserve_override", t.reserveOverride).put("provenance", t.provenance) }.toList())
        }
        read("list_recurring_income", ApiArea.FINANCE, "Recurring income streams and the month each was last recorded.") { _, _ ->
            JSONArray(state().recurring.map { JSONObject().put("id", it.id).put("label", it.label).put("amount", money(it.amountMinor, it.currency)).put("day_of_month", it.dayOfMonth).put("active", it.active).put("last_recorded_month", it.lastPostedMonth ?: JSONObject.NULL) })
        }
        read("list_fx_rates", ApiArea.FINANCE, "Exchange rates you recorded: base-currency value of one unit, date and source. Rates over 30 days old are flagged.") { _, _ ->
            val st = state()
            JSONArray(st.fxRates.map { JSONObject().put("currency", it.currency).put("base_per_unit", Fx.formatRate(it.basePerUnitMicros)).put("base", st.profile.baseCurrency).put("as_of", day(it.asOfEpochDay)).put("source", it.sourceNote).put("stale", st.today.toEpochDay() - it.asOfEpochDay > 30) })
        }
        write("add_transaction", ApiArea.FINANCE, "Record a transaction that has happened. Spending that would dip into the protected reserve is refused unless emergency is true.", schema(
            s("amount", "Like 25 or 25.50"), e("direction", listOf("INCOME", "EXPENSE"), "Income or spending"), s("category", "Category"), s("date", "YYYY-MM-DD, today or earlier"),
            s("currency", "3-letter code; the base currency if left out"), s("note", "Optional note"), b("emergency", "Allow it to dip into the reserve"),
            required = listOf("amount", "direction", "category", "date")
        )) { a, _ ->
            val dir = runCatching { Direction.valueOf(a.need("direction")) }.getOrElse { throw ApiError("direction must be INCOME or EXPENSE") }
            apply(commands.addTransaction(state(), a.need("amount"), dir, a.need("category"), a.date("date"), a.optString("note"), a.optBoolean("emergency"), a.optString("currency")), "transaction recorded")
        }
        write("delete_transaction", ApiArea.FINANCE, "Delete a transaction by id.", schema(i("id", "Transaction id"), required = listOf("id")), destructive = true) { a, _ -> apply(commands.deleteTransaction(state(), a.long("id")), "transaction deleted") }
        write("record_recurring_income", ApiArea.FINANCE, "Record this month's active recurring income that hasn't been recorded yet, as actual income.", schema()) { _, _ -> apply(commands.recordRecurringIncome(state()), "recurring income recorded") }
        write("save_recurring_income", ApiArea.FINANCE, "Add a recurring income stream, or change one by id.", schema(i("id", "Leave out to add"), s("label", "Name"), s("amount", "Monthly amount"), b("active", "Default true"), required = listOf("label", "amount"))) { a, _ ->
            apply(commands.saveRecurring(state(), a.optLong("id", 0), a.need("label"), a.need("amount"), a.optBoolean("active", true)), "recurring income saved")
        }
        write("delete_recurring_income", ApiArea.FINANCE, "Delete a recurring income stream by id.", schema(i("id", "Stream id"), required = listOf("id")), destructive = true) { a, _ -> apply(commands.deleteRecurring(state(), a.long("id")), "recurring income deleted") }
        write("save_budget", ApiArea.FINANCE, "Set a category's monthly limit.", schema(s("category", "Category"), s("limit", "Monthly limit"), required = listOf("category", "limit"))) { a, _ -> apply(commands.saveBudget(a.need("category"), a.need("limit")), "budget saved") }
        write("delete_budget", ApiArea.FINANCE, "Remove a category's budget.", schema(s("category", "Category"), required = listOf("category")), destructive = true) { a, _ -> apply(commands.deleteBudget(state(), a.need("category")), "budget deleted") }
        write("save_fx_rate", ApiArea.FINANCE, "Record how many base-currency units one unit of a currency is worth, with its date and source.", schema(s("currency", "3-letter code"), s("rate", "Like 0.3642"), s("as_of", "YYYY-MM-DD"), s("source", "Where the rate came from"), required = listOf("currency", "rate", "as_of", "source"))) { a, _ ->
            apply(commands.saveFxRate(state(), a.need("currency"), a.need("rate"), a.date("as_of"), a.need("source")), "rate saved")
        }
        write("delete_fx_rate", ApiArea.FINANCE, "Remove a recorded exchange rate.", schema(s("currency", "3-letter code"), required = listOf("currency")), destructive = true) { a, _ -> apply(commands.deleteFxRate(state(), a.need("currency")), "rate deleted") }
        write("save_profile", ApiArea.FINANCE, "Set starting capital, the protected reserve, whether it's locked, and income milestones.", schema(s("starting_capital", "Amount"), s("reserve", "Amount, no more than starting capital"), b("reserve_locked", "Block spending that dips into it"), s("milestones", "Monthly income targets, comma separated"), required = listOf("starting_capital", "reserve"))) { a, _ ->
            val st = state()
            apply(commands.saveProfile(st, a.need("starting_capital"), a.need("reserve"), a.optBoolean("reserve_locked", st.profile.reserveLocked), a.optString("milestones")), "profile saved")
        }

        // Travel
        read("list_destinations", ApiArea.TRAVEL, "Destinations with your monthly cost estimates, in their currency and in the base currency where a rate is recorded.") { _, _ ->
            val st = state()
            JSONArray(st.destinations.map { d ->
                val total = d.accommodationMinor + d.foodMinor + d.transportMinor + d.connectivityMinor + d.otherMinor
                JSONObject().put("id", d.id).put("city", d.city).put("country", d.country).put("note", d.note)
                    .put("monthly_cost", money(total.takeIf { it > 0 }, d.costCurrency)).put("monthly_cost_base", money(if (total > 0) st.fx.toBase(total, d.costCurrency) else null, st.profile.baseCurrency))
                    .put("breakdown", JSONObject().put("accommodation", d.accommodationMinor).put("food", d.foodMinor).put("transport", d.transportMinor).put("connectivity", d.connectivityMinor).put("other", d.otherMinor))
                    .put("cost_source", d.costSourceNote).put("cost_updated", at(d.costUpdatedAtMillis)).put("provenance", d.provenance)
            })
        }
        read("list_itinerary", ApiArea.TRAVEL, "Itinerary legs with nights, prorated cost, booking status and any overlap problems.") { _, _ ->
            val st = state(); val base = st.profile.baseCurrency
            JSONObject().put("legs", JSONArray(st.legs.sortedBy { it.leg.arriveEpochDay }.map { v ->
                JSONObject().put("id", v.leg.id).put("destination_id", v.leg.destinationId).put("city", v.destination?.city).put("country", v.destination?.country)
                    .put("arrive", day(v.leg.arriveEpochDay)).put("depart", day(v.leg.departEpochDay)).put("nights", v.stay?.nights ?: JSONObject.NULL)
                    .put("transport", v.leg.transportMode).put("booking", v.leg.bookingStatus).put("confirmation_ref", v.leg.confirmationRef ?: JSONObject.NULL).put("note", v.leg.note)
                    .put("estimated_cost", money(v.estimatedCostMinor, base))
            })).put("issues", JSONArray(st.itineraryIssues.map { it.message })).put("future_cost", money(st.itineraryCostMinor, base)).put("future_cost_complete", st.itineraryCostComplete)
        }
        write("save_destination", ApiArea.TRAVEL, "Add a destination, or change one by id, with monthly cost estimates in minor units. Thailand is refused.", schema(
            i("id", "Leave out to add"), s("city", "City"), s("country", "Country"), s("note", "Note"), s("currency", "Currency of the estimates"),
            i("accommodation", "Monthly, minor units"), i("food", "Monthly, minor units"), i("transport", "Monthly, minor units"), i("connectivity", "Monthly, minor units"), i("other", "Monthly, minor units"), s("source", "Where the estimates came from"),
            required = listOf("city", "country")
        )) { a, _ ->
            val old = state().destinations.firstOrNull { it.id == a.optLong("id", 0) }
            if (a.has("id") && old == null) throw ApiError("No destination ${a.optLong("id")}")
            val base = old ?: DestinationEntity(city = "", country = "")
            apply(commands.saveDestination(base.copy(city = a.need("city"), country = a.need("country"), note = a.optString("note", base.note),
                costCurrency = a.optString("currency").ifBlank { base.costCurrency }.uppercase(),
                accommodationMinor = a.optLong("accommodation", base.accommodationMinor), foodMinor = a.optLong("food", base.foodMinor), transportMinor = a.optLong("transport", base.transportMinor),
                connectivityMinor = a.optLong("connectivity", base.connectivityMinor), otherMinor = a.optLong("other", base.otherMinor),
                costSourceNote = a.optString("source", base.costSourceNote), costUpdatedAtMillis = now())), "destination saved")
        }
        write("delete_destination", ApiArea.TRAVEL, "Delete a destination and its legs. Zhengzhou can't be removed.", schema(i("id", "Destination id"), required = listOf("id")), destructive = true) { a, _ -> apply(commands.deleteDestination(state(), a.long("id")), "destination deleted") }
        write("save_itinerary_leg", ApiArea.TRAVEL, "Add a leg, or change one by id. CONFIRMED needs a confirmation reference, or it's saved as planned.", schema(
            i("id", "Leave out to add"), i("destination_id", "Destination"), s("arrive", "YYYY-MM-DD"), s("depart", "YYYY-MM-DD"), s("transport", "How"),
            e("booking", listOf("PLANNED", "CONFIRMED"), "Booking status"), s("confirmation_ref", "Booking reference"), s("note", "Note"), required = listOf("destination_id", "arrive", "depart")
        )) { a, _ ->
            val booking = runCatching { BookingStatus.valueOf(a.optString("booking", "PLANNED")) }.getOrElse { throw ApiError("booking must be PLANNED or CONFIRMED") }
            apply(commands.saveLeg(state(), a.optLong("id", 0), a.long("destination_id"), a.date("arrive"), a.date("depart"), a.optString("transport"), booking, a.optString("confirmation_ref"), a.optString("note")), "leg saved")
        }
        write("delete_itinerary_leg", ApiArea.TRAVEL, "Delete an itinerary leg by id.", schema(i("id", "Leg id"), required = listOf("id")), destructive = true) { a, _ -> apply(commands.deleteLeg(state(), a.long("id")), "leg deleted") }

        // Compliance
        read("list_rules", ApiArea.COMPLY, "Immigration and tax rules, each with source, jurisdiction, retrieval date, effective and expiry dates and verification status.") { _, _ ->
            val st = state()
            JSONArray(st.facts.map { f -> JSONObject().put("id", f.id).put("category", f.category).put("country", f.country).put("title", f.title).put("detail", f.detail)
                .put("max_stay_days", f.maxStayDays ?: JSONObject.NULL).put("window_days", f.windowDays ?: JSONObject.NULL).put("work_permission", f.workPermission)
                .put("source_url", f.sourceUrl).put("jurisdiction", f.jurisdiction).put("retrieved_at", at(f.retrievedAtMillis)).put("effective", day(f.effectiveEpochDay)).put("expires", day(f.expiresEpochDay))
                .put("verification", f.verification).put("reverify", now() - f.retrievedAtMillis > 90L * 86_400_000) })
        }
        read("stay_checks", ApiArea.COMPLY, "Each planned stay checked against the stay limits, and tax-residency days per country this year.") { _, _ ->
            val st = state()
            JSONObject().put("assessments", JSONArray(st.assessments.map { s -> JSONObject().put("city", s.city).put("country", s.country).put("arrive", s.arrive.toString()).put("depart", s.depart.toString())
                .put("days_used", s.daysUsed).put("limit_days", s.limitDays).put("last_allowed_day", s.lastAllowedDay.toString()).put("overstay", s.overstay) }))
                .put("tax_days_this_year", JSONObject(st.taxDays as Map<*, *>))
        }
        write("save_rule", ApiArea.COMPLY, "Add or change an immigration or tax rule. It needs a source URL, jurisdiction and retrieval time; unsourced rules are refused.", schema(
            i("id", "Leave out to add"), e("category", listOf("IMMIGRATION", "TAX"), "Kind of rule"), s("country", "Country"), s("title", "Title"), s("detail", "Detail"),
            i("max_stay_days", "Stay limit"), i("window_days", "Rolling window, if any"), e("work_permission", listOf("UNKNOWN", "NOT_PERMITTED", "PERMITTED"), "Work permission"),
            s("source_url", "Official source"), s("jurisdiction", "Who makes the rule"), s("retrieved_at", "When the source was read, ISO time; now if left out"),
            s("effective", "YYYY-MM-DD"), s("expires", "YYYY-MM-DD"), e("verification", listOf("UNVERIFIED", "VERIFIED", "OUTDATED"), "Default UNVERIFIED"),
            required = listOf("category", "country", "title", "source_url", "jurisdiction")
        )) { a, _ ->
            val retrieved = a.optString("retrieved_at").ifBlank { null }?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrElse { throw ApiError("retrieved_at must be an ISO time") } } ?: now()
            apply(commands.saveFact(SourcedFactEntity(id = a.optLong("id", 0), category = a.need("category"), country = a.need("country"), title = a.need("title"), detail = a.optString("detail"),
                maxStayDays = if (a.has("max_stay_days")) a.optInt("max_stay_days") else null, windowDays = if (a.has("window_days")) a.optInt("window_days") else null,
                workPermission = a.optString("work_permission", "UNKNOWN"), sourceUrl = a.need("source_url"), jurisdiction = a.need("jurisdiction"), retrievedAtMillis = retrieved,
                effectiveEpochDay = a.optDate("effective")?.toEpochDay(), expiresEpochDay = a.optDate("expires")?.toEpochDay(), verification = a.optString("verification", "UNVERIFIED"))), "rule saved")
        }
        write("delete_rule", ApiArea.COMPLY, "Delete a rule by id.", schema(i("id", "Rule id"), required = listOf("id")), destructive = true) { a, _ -> apply(commands.deleteFact(state(), a.long("id")), "rule deleted") }

        // Safety
        read("list_readiness", ApiArea.SAFETY, "Insurance, health, connectivity and emergency-contact records.") { _, _ ->
            JSONArray(state().readiness.map { r -> JSONObject().put("id", r.id).put("kind", r.kind).put("title", r.title).put("provider", r.provider).put("reference", r.reference).put("phone", r.phone)
                .put("status", r.status).put("confirmation_ref", r.confirmationRef ?: JSONObject.NULL).put("expires", day(r.expiresEpochDay)).put("notes", r.notes) })
        }
        read("list_documents", ApiArea.SAFETY, "The document vault's list: title, kind, size, expiry and whether each is in the emergency packet. File contents never leave the app.") { _, _ ->
            JSONArray(state().documents.map { d -> JSONObject().put("id", d.id).put("title", d.title).put("kind", d.kind).put("mime_type", d.mimeType).put("size_bytes", d.sizeBytes).put("added_at", at(d.addedAtMillis)).put("expires", day(d.expiresEpochDay)).put("in_emergency_packet", d.inEmergencyPacket) })
        }
        read("emergency_packet", ApiArea.SAFETY, "The shareable emergency packet as text. Off unless switched on in NOMAD OS → Agents → API.") { _, _ ->
            val st = state(); val f = st.finance ?: throw ApiError("Still loading")
            EmergencyPacket.build(st.today, f, st.profile.baseCurrency, st.readiness, st.documents, st.legs.map { it.leg }, st.destinations.associateBy { it.id })
        }
        write("save_readiness", ApiArea.SAFETY, "Add or change an insurance, health, connectivity or contact record. Confirmed needs a confirmation reference.", schema(
            i("id", "Leave out to add"), e("kind", listOf("INSURANCE", "HEALTH", "CONNECTIVITY", "CONTACT"), "Kind"), s("title", "Title"), s("provider", "Provider"), s("reference", "Policy or account reference"),
            s("phone", "Phone"), b("confirmed", "Mark confirmed"), s("confirmation_ref", "Confirmation reference"), s("expires", "YYYY-MM-DD"), s("notes", "Notes"), required = listOf("kind", "title")
        )) { a, _ ->
            if (a.has("id") && state().readiness.none { it.id == a.optLong("id") }) throw ApiError("No readiness item ${a.optLong("id")}")
            apply(commands.saveReadiness(ReadinessItemEntity(id = a.optLong("id", 0), kind = a.need("kind"), title = a.need("title"), provider = a.optString("provider"), reference = a.optString("reference"),
                phone = a.optString("phone"), confirmationRef = a.optString("confirmation_ref").ifBlank { null }, expiresEpochDay = a.optDate("expires")?.toEpochDay(), notes = a.optString("notes")), a.optBoolean("confirmed")), "readiness saved")
        }
        write("delete_readiness", ApiArea.SAFETY, "Delete a readiness record by id.", schema(i("id", "Record id"), required = listOf("id")), destructive = true) { a, _ -> apply(commands.deleteReadiness(state(), a.long("id")), "readiness deleted") }
        write("set_document_in_packet", ApiArea.SAFETY, "Include or leave out a document in the emergency packet.", schema(i("id", "Document id"), b("in_packet", "Include it"), required = listOf("id", "in_packet"))) { a, _ ->
            apply(commands.setDocumentInPacket(state(), a.long("id"), a.optBoolean("in_packet")), "packet updated")
        }

        // Reminders
        read("list_reminders", ApiArea.REMINDERS, "Upcoming and overdue reminders (stay limits, expiries, your own), and your own reminders with their ids.") { _, _ ->
            val st = state()
            JSONObject().put("overdue", JSONArray(st.overdue.map { JSONObject().put("title", it.title).put("due", it.due.toString()).put("source", it.source.name) }))
                .put("upcoming", JSONArray(st.upcoming.map { JSONObject().put("title", it.title).put("due", it.due.toString()).put("source", it.source.name) }))
                .put("yours", JSONArray(st.userReminders.map { JSONObject().put("id", it.id).put("title", it.title).put("due", day(it.dueEpochDay)).put("done", it.done) }))
        }
        write("add_reminder", ApiArea.REMINDERS, "Add a reminder; NOMAD OS notifies at 9:00 on the day.", schema(s("title", "What"), s("due", "YYYY-MM-DD"), required = listOf("title", "due"))) { a, _ -> apply(commands.addReminder(a.need("title"), a.date("due")), "reminder added") }
        write("complete_reminder", ApiArea.REMINDERS, "Mark one of your reminders done.", schema(i("id", "Reminder id"), required = listOf("id"))) { a, _ -> apply(commands.completeReminder(state(), a.long("id")), "reminder done") }
        write("delete_reminder", ApiArea.REMINDERS, "Delete one of your reminders.", schema(i("id", "Reminder id"), required = listOf("id")), destructive = true) { a, _ -> apply(commands.deleteReminder(state(), a.long("id")), "reminder deleted") }

        // Integrations
        read("list_connections", ApiArea.INTEGRATIONS, "Gateway connections: provider, endpoint, scopes, sync status and freshness. Credentials are never shown.") { _, _ ->
            JSONArray(dao.allConnections().map { c -> JSONObject().put("id", c.id).put("provider", c.provider).put("name", c.displayName).put("endpoint", c.endpoint).put("scopes", c.scopes).put("status", c.status)
                .put("last_sync", at(c.lastSuccessfulSyncMillis)).put("stale", c.lastSuccessfulSyncMillis?.let { now() - it > c.staleAfterMillis } ?: true).put("last_error", c.lastError ?: JSONObject.NULL) })
        }
        read("list_account_events", ApiArea.INTEGRATIONS, "Events synced from connected gateways, newest first.", schema(s("connection_id", "One connection"), i("limit", "Default 50, at most 300"))) { a, _ ->
            val cid = a.optString("connection_id")
            JSONArray(dao.allAccountEvents().filter { cid.isEmpty() || it.connectionId == cid }.sortedByDescending { it.occurredAtMillis }.take(a.optInt("limit", 50).coerceIn(1, 300))
                .map { JSONObject().put("connection_id", it.connectionId).put("key", it.eventKey).put("type", it.eventType).put("occurred_at", at(it.occurredAtMillis)).put("payload", runCatching { JSONObject(it.payloadJson) }.getOrDefault(JSONObject())) })
        }
        read("list_audit", ApiArea.INTEGRATIONS, "The integration audit: gateway checks, syncs, API calls and approvals, newest first.", schema(i("limit", "Default 50, at most 300"))) { a, _ ->
            JSONArray(dao.allAudit().sortedByDescending { it.createdAtMillis }.take(a.optInt("limit", 50).coerceIn(1, 300))
                .map { JSONObject().put("id", it.id).put("action", it.action).put("target", it.target).put("decision", it.decision).put("details", it.details).put("actor", it.actor).put("at", at(it.createdAtMillis)) })
        }

        // Arbitrage
        read("list_opportunities", ApiArea.ARBITRAGE, "Arbitrage opportunities with price, resale estimate, scores, status and freshness, best first.") { _, _ ->
            JSONArray(dao.allOpportunities().sortedByDescending { it.compositeScore }.map { o -> JSONObject().put("id", o.id).put("category", o.category).put("buyer_requirement", o.buyerRequirement).put("service", o.serviceTitle)
                .put("provider", o.providerUsername ?: JSONObject.NULL).put("source_url", o.sourceUrl ?: JSONObject.NULL).put("price", money(o.priceMinor, o.currency)).put("estimated_resale", money(o.estimatedResaleMinor, o.currency))
                .put("delivery_days", o.deliveryDays ?: JSONObject.NULL).put("scores", JSONObject().put("composite", o.compositeScore).put("risk", o.riskScore).put("quality", o.qualityScore).put("margin", o.marginScore).put("turnaround", o.turnaroundScore))
                .put("status", o.status).put("retrieved_at", at(o.retrievedAtMillis)).put("stale", now() - o.retrievedAtMillis > o.staleAfterMillis) })
        }
        write("set_opportunity_status", ApiArea.ARBITRAGE, "Mark an opportunity for review, dismiss it, or put it back to recommended. Approvals to contact a seller or buy are made in NOMAD OS.", schema(
            s("id", "Opportunity id"), e("status", NomadCommands.API_OPPORTUNITY_STATUSES, "New status"), required = listOf("id", "status")
        )) { a, client -> apply(commands.setOpportunityStatus(dao.allOpportunities(), a.need("id"), a.need("status"), "API:$client"), "status set") }

        // Wealth desk (its own agents only)
        read("wealth_inbox", ApiArea.WEALTH, "Start here: your soul.md version, Ant's decisions on your proposals, and notes other desk agents left for you.") { _, client ->
            val me = wealth.agent(client) ?: throw ApiError("$client isn't a wealth desk agent")
            JSONObject().put("agent", me.id).put("title", me.title).put("soul_version", me.soulVersion)
                .put("decided", JSONArray(wealth.proposals(null, 100).filter { it.agentId == client && it.status != ProposalStatus.PENDING && (it.decidedAtMillis ?: 0) > (me.lastSeenMillis ?: 0) }.map(::proposalJson)))
                .put("pending", JSONArray(wealth.proposals(ProposalStatus.PENDING, 100).filter { it.agentId == client }.map(::proposalJson)))
                .put("notes_for_you", JSONArray(wealth.notes(null, 300).filter { it.ref == client && it.agentId != client && it.atMillis > (me.lastSeenMillis ?: 0) }.map(::noteJson)))
        }
        read("wealth_desk", ApiArea.WEALTH, "Every desk agent, what it covers, when it was last active, and the newest notes.", schema(i("limit", "Notes to include, default 30"))) { a, _ ->
            JSONObject().put("agents", JSONArray(wealth.agents().map { JSONObject().put("id", it.id).put("title", it.title).put("focus", it.focus).put("enabled", it.enabled).put("soul_version", it.soulVersion).put("last_seen", at(it.lastSeenMillis)) }))
                .put("notes", JSONArray(wealth.notes(null, a.optInt("limit", 30).coerceIn(1, 200)).map(::noteJson)))
        }
        read("get_wealth_soul", ApiArea.WEALTH, "A desk agent's soul.md: mission, ownership, limits and how to work. Yours if agent is left out.", schema(s("agent", "Agent id"))) { a, client ->
            val ag = wealth.agent(a.optString("agent").ifBlank { client }) ?: throw ApiError("No desk agent ${a.optString("agent").ifBlank { client }}")
            JSONObject().put("agent", ag.id).put("version", ag.soulVersion).put("text", ag.soul)
        }
        read("wealth_proposals", ApiArea.WEALTH, "Proposals on the desk, newest first.", schema(e("status", listOf(ProposalStatus.PENDING, ProposalStatus.APPROVED, ProposalStatus.REJECTED, ProposalStatus.WITHDRAWN, ProposalStatus.DONE), "Filter"), i("limit", "Default 50"))) { a, _ ->
            JSONArray(wealth.proposals(a.optString("status").ifBlank { null }, a.optInt("limit", 50).coerceIn(1, 200)).map(::proposalJson))
        }
        write("wealth_note", ApiArea.WEALTH, "Post what you're doing, so Ant sees it live in NOMAD OS → Agents. Use ref for the proposal id, or another agent's id to leave it a note.", schema(
            e("state", NOTE_STATES, "Where the work stands"), s("text", "One plain line"), s("ref", "A proposal id or an agent id"), required = listOf("state", "text")
        )) { a, client ->
            wealth.agent(client)?.takeIf { it.enabled } ?: throw ApiError("$client isn't an active wealth desk agent")
            val text = a.need("text").take(600)
            val id = wealth.addNote(WealthNoteEntity(agentId = client, state = a.need("state").uppercase().also { if (it !in NOTE_STATES) throw ApiError("state must be one of ${NOTE_STATES.joinToString()}") }, text = text, ref = a.optString("ref").ifBlank { null }, atMillis = now()))
            wealth.trimNotes()
            JSONObject().put("id", id).put("posted", true)
        }
        write("wealth_propose", ApiArea.WEALTH, "Ask Ant for a decision: anything that moves money, trades, changes a live bot, opens an account or files with a tax authority. One decision per proposal.", schema(
            e("kind", PROPOSAL_KINDS, "What it is"), s("title", "One line; say so if it touches the reserve"), s("detail", "The case: numbers, sources, what happens if he says no"),
            s("amount", "Amount involved, if any"), s("currency", "3-letter code"), s("undo", "How to reverse it, or 'irreversible'"), required = listOf("kind", "title", "detail", "undo")
        )) { a, client ->
            wealth.agent(client)?.takeIf { it.enabled } ?: throw ApiError("$client isn't an active wealth desk agent")
            val kind = a.need("kind").uppercase().also { if (it !in PROPOSAL_KINDS) throw ApiError("kind must be one of ${PROPOSAL_KINDS.joinToString()}") }
            val amount = a.optString("amount").ifBlank { null }?.let { Money.parseToMinor(it) ?: throw ApiError("amount must look like 250 or 250.50") }
            val currency = a.optString("currency").ifBlank { null }?.uppercase()?.also { if (!Fx.isCurrencyCode(it)) throw ApiError("currency must be a 3-letter code") }
            val id = wealth.addProposal(WealthProposalEntity(agentId = client, kind = kind, title = a.need("title").take(200), detail = a.need("detail").take(8000), amountMinor = amount, currency = currency, undo = a.need("undo").take(600), createdAtMillis = now()))
            JSONObject().put("id", id).put("status", ProposalStatus.PENDING).put("next", "Ant decides in NOMAD OS → Agents. You'll see it in wealth_inbox.")
        }
        write("wealth_withdraw", ApiArea.WEALTH, "Withdraw one of your pending proposals.", schema(i("id", "Proposal id"), s("reason", "Why"), required = listOf("id", "reason"))) { a, client ->
            val p = wealth.proposal(a.long("id"))?.takeIf { it.agentId == client } ?: throw ApiError("You have no proposal ${a.optLong("id")}")
            if (p.status != ProposalStatus.PENDING) throw ApiError("Proposal ${p.id} is ${p.status}")
            wealth.saveProposal(p.copy(status = ProposalStatus.WITHDRAWN, decidedAtMillis = now(), decisionNote = "Withdrawn: ${a.need("reason")}"))
            JSONObject().put("id", p.id).put("status", ProposalStatus.WITHDRAWN)
        }
        write("wealth_mark_done", ApiArea.WEALTH, "Report that an approved proposal has been carried out (by Ant or by the system it was for).", schema(i("id", "Proposal id"), s("result", "What was done and where to check"), required = listOf("id", "result"))) { a, client ->
            val p = wealth.proposal(a.long("id"))?.takeIf { it.agentId == client } ?: throw ApiError("You have no proposal ${a.optLong("id")}")
            if (p.status != ProposalStatus.APPROVED) throw ApiError("Proposal ${p.id} is ${p.status}; only approved proposals can be marked done")
            wealth.saveProposal(p.copy(status = ProposalStatus.DONE, decisionNote = listOfNotNull(p.decisionNote, "Done: ${a.need("result")}").joinToString("\n")))
            JSONObject().put("id", p.id).put("status", ProposalStatus.DONE)
        }
    }

    private fun proposalJson(p: WealthProposalEntity) = JSONObject().put("id", p.id).put("agent", p.agentId).put("kind", p.kind).put("title", p.title).put("detail", p.detail)
        .put("amount", if (p.amountMinor != null) money(p.amountMinor, p.currency ?: "USD") else JSONObject.NULL).put("undo", p.undo).put("status", p.status)
        .put("created_at", at(p.createdAtMillis)).put("decided_at", at(p.decidedAtMillis)).put("decision", p.decisionNote ?: JSONObject.NULL)

    private fun noteJson(n: WealthNoteEntity) = JSONObject().put("id", n.id).put("agent", n.agentId).put("state", n.state).put("text", n.text).put("ref", n.ref ?: JSONObject.NULL).put("at", at(n.atMillis))

    companion object {
        const val PROTOCOL = "2025-06-18"
        const val VERSION = "0.4.0"
    }
}
