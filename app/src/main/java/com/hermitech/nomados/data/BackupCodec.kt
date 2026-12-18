package com.hermitech.nomados.data

import java.io.ByteArrayOutputStream
import java.io.InputStream
import org.json.JSONArray
import org.json.JSONObject

/**
 * Plain JSON backup of every table. Vault files are encrypted with a key that
 * never leaves this device, so a backup carries document metadata only.
 */
object BackupCodec {
    const val FORMAT = "nomad-os-backup"
    /** 3: adds integration metadata and arbitrage records. Older files still restore. */
    const val VERSION = 3

    fun encode(d: BackupData, createdAtMillis: Long): String = JSONObject().apply {
        put("format", FORMAT)
        put("version", VERSION)
        put("createdAtMillis", createdAtMillis)
        d.profile?.let { p ->
            put("profile", JSONObject().apply {
                put("startingCapitalMinor", p.startingCapitalMinor)
                put("monthlyIncomeMinor", p.monthlyIncomeMinor)
                put("protectedReserveMinor", p.protectedReserveMinor)
                put("baseCurrency", p.baseCurrency)
                put("reserveLocked", p.reserveLocked)
                put("milestonesCsv", p.milestonesCsv)
            })
        }
        put("transactions", arr(d.transactions) { t ->
            put("id", t.id); put("amountMinor", t.amountMinor); put("currency", t.currency)
            put("direction", t.direction); put("category", t.category)
            put("occurredAtEpochMillis", t.occurredAtEpochMillis); putOpt("note", t.note)
            put("isRecurring", t.isRecurring); put("reserveOverride", t.reserveOverride); put("provenance", t.provenance)
        })
        put("recurring", arr(d.recurring) { r ->
            put("id", r.id); put("label", r.label); put("amountMinor", r.amountMinor); put("currency", r.currency)
            put("dayOfMonth", r.dayOfMonth); put("active", r.active); putOpt("lastPostedMonth", r.lastPostedMonth)
        })
        put("budgets", arr(d.budgets) { b -> put("category", b.category); put("monthlyLimitMinor", b.monthlyLimitMinor) })
        put("destinations", arr(d.destinations) { x ->
            put("id", x.id); put("city", x.city); put("country", x.country); put("note", x.note)
            put("accommodationMinor", x.accommodationMinor); put("foodMinor", x.foodMinor)
            put("transportMinor", x.transportMinor); put("connectivityMinor", x.connectivityMinor)
            put("otherMinor", x.otherMinor); put("costCurrency", x.costCurrency); put("costSourceNote", x.costSourceNote)
            putOpt("costUpdatedAtMillis", x.costUpdatedAtMillis); put("provenance", x.provenance)
        })
        put("legs", arr(d.legs) { l ->
            put("id", l.id); put("destinationId", l.destinationId); put("arriveEpochDay", l.arriveEpochDay)
            put("departEpochDay", l.departEpochDay); put("transportMode", l.transportMode)
            put("bookingStatus", l.bookingStatus); putOpt("confirmationRef", l.confirmationRef); put("note", l.note)
        })
        put("facts", arr(d.facts) { f ->
            put("id", f.id); put("category", f.category); put("country", f.country); put("title", f.title)
            put("detail", f.detail); putOpt("maxStayDays", f.maxStayDays); putOpt("windowDays", f.windowDays)
            put("workPermission", f.workPermission); put("sourceUrl", f.sourceUrl); put("jurisdiction", f.jurisdiction)
            put("retrievedAtMillis", f.retrievedAtMillis); putOpt("effectiveEpochDay", f.effectiveEpochDay)
            putOpt("expiresEpochDay", f.expiresEpochDay); put("verification", f.verification); put("provenance", f.provenance)
        })
        put("documents", arr(d.documents) { x ->
            put("id", x.id); put("title", x.title); put("kind", x.kind); put("storedFileName", x.storedFileName)
            put("mimeType", x.mimeType); put("sizeBytes", x.sizeBytes); put("addedAtMillis", x.addedAtMillis)
            putOpt("expiresEpochDay", x.expiresEpochDay); put("inEmergencyPacket", x.inEmergencyPacket)
        })
        put("readiness", arr(d.readiness) { x ->
            put("id", x.id); put("kind", x.kind); put("title", x.title); put("provider", x.provider)
            put("reference", x.reference); put("phone", x.phone); put("status", x.status)
            putOpt("confirmationRef", x.confirmationRef); putOpt("expiresEpochDay", x.expiresEpochDay); put("notes", x.notes)
        })
        put("reminders", arr(d.reminders) { x ->
            put("id", x.id); put("title", x.title); put("dueEpochDay", x.dueEpochDay); put("done", x.done)
        })
        put("fxRates", arr(d.fxRates) { x ->
            put("currency", x.currency); put("basePerUnitMicros", x.basePerUnitMicros); put("asOfEpochDay", x.asOfEpochDay)
            put("sourceNote", x.sourceNote); put("provenance", x.provenance)
        })
        put("connections", arr(d.connections) { x ->
            put("id", x.id); put("provider", x.provider); put("displayName", x.displayName); put("endpoint", x.endpoint)
            putOpt("credentialAlias", x.credentialAlias); put("scopes", x.scopes); put("status", x.status)
            putOpt("lastSuccessfulSyncMillis", x.lastSuccessfulSyncMillis); putOpt("lastError", x.lastError)
            put("staleAfterMillis", x.staleAfterMillis); put("updatedAtMillis", x.updatedAtMillis)
        })
        put("opportunities", arr(d.opportunities) { x ->
            put("id", x.id); put("category", x.category); put("buyerRequirement", x.buyerRequirement)
            putOpt("providerUsername", x.providerUsername); put("serviceTitle", x.serviceTitle); putOpt("sourceUrl", x.sourceUrl)
            putOpt("priceMinor", x.priceMinor); put("currency", x.currency); putOpt("deliveryDays", x.deliveryDays)
            putOpt("ratingMicros", x.ratingMicros); putOpt("reviewCount", x.reviewCount); putOpt("revisions", x.revisions)
            putOpt("estimatedResaleMinor", x.estimatedResaleMinor); put("riskScore", x.riskScore); put("qualityScore", x.qualityScore)
            put("marginScore", x.marginScore); put("turnaroundScore", x.turnaroundScore); put("compositeScore", x.compositeScore)
            put("status", x.status); put("retrievedAtMillis", x.retrievedAtMillis); put("staleAfterMillis", x.staleAfterMillis); put("provenance", x.provenance)
        })
    }.toString(2)

    fun decode(text: String): BackupData {
        val o = JSONObject(text)
        require(o.optString("format") == FORMAT) { "Not a NOMAD OS backup file" }
        val version = o.optInt("version")
        require(version <= VERSION) { "Backup was made by a newer app version" }
        return BackupData(
            profile = o.optJSONObject("profile")?.let { p ->
                PlanningProfileEntity(
                    startingCapitalMinor = p.getLong("startingCapitalMinor"),
                    monthlyIncomeMinor = p.getLong("monthlyIncomeMinor"),
                    protectedReserveMinor = p.getLong("protectedReserveMinor"),
                    baseCurrency = p.getString("baseCurrency"),
                    reserveLocked = p.optBoolean("reserveLocked", true),
                    milestonesCsv = p.optString("milestonesCsv", "120000,180000,250000")
                )
            },
            transactions = list(o, "transactions") { j ->
                TransactionEntity(
                    id = j.getLong("id"), amountMinor = j.getLong("amountMinor"), currency = j.getString("currency"),
                    direction = j.getString("direction"), category = j.getString("category"),
                    occurredAtEpochMillis = j.getLong("occurredAtEpochMillis"), note = j.str("note"),
                    isRecurring = j.optBoolean("isRecurring"), reserveOverride = j.optBoolean("reserveOverride"),
                    provenance = j.optString("provenance", Provenance.USER_ENTERED)
                )
            },
            recurring = list(o, "recurring") { j ->
                RecurringIncomeEntity(
                    id = j.getLong("id"), label = j.getString("label"), amountMinor = j.getLong("amountMinor"),
                    currency = j.getString("currency"), dayOfMonth = j.optInt("dayOfMonth", 1),
                    active = j.optBoolean("active", true), lastPostedMonth = j.str("lastPostedMonth")
                )
            },
            budgets = list(o, "budgets") { j -> BudgetEntity(j.getString("category"), j.getLong("monthlyLimitMinor")) },
            destinations = list(o, "destinations") { j ->
                DestinationEntity(
                    id = j.getLong("id"), city = j.getString("city"), country = j.getString("country"),
                    note = j.optString("note"), accommodationMinor = j.optLong("accommodationMinor"),
                    foodMinor = j.optLong("foodMinor"), transportMinor = j.optLong("transportMinor"),
                    connectivityMinor = j.optLong("connectivityMinor"), otherMinor = j.optLong("otherMinor"),
                    costCurrency = j.optString("costCurrency", "USD"), costSourceNote = j.optString("costSourceNote"),
                    costUpdatedAtMillis = j.long("costUpdatedAtMillis"),
                    provenance = j.optString("provenance", Provenance.USER_ENTERED)
                )
            },
            legs = list(o, "legs") { j ->
                ItineraryLegEntity(
                    id = j.getLong("id"), destinationId = j.getLong("destinationId"),
                    arriveEpochDay = j.getLong("arriveEpochDay"), departEpochDay = j.getLong("departEpochDay"),
                    transportMode = j.optString("transportMode"), bookingStatus = j.optString("bookingStatus", "PLANNED"),
                    confirmationRef = j.str("confirmationRef"), note = j.optString("note")
                )
            },
            facts = list(o, "facts") { j ->
                SourcedFactEntity(
                    id = j.getLong("id"), category = j.getString("category"), country = j.getString("country"),
                    title = j.getString("title"), detail = j.optString("detail"),
                    maxStayDays = j.int("maxStayDays"), windowDays = j.int("windowDays"),
                    workPermission = j.optString("workPermission", "UNKNOWN"), sourceUrl = j.getString("sourceUrl"),
                    jurisdiction = j.getString("jurisdiction"), retrievedAtMillis = j.getLong("retrievedAtMillis"),
                    effectiveEpochDay = j.long("effectiveEpochDay"), expiresEpochDay = j.long("expiresEpochDay"),
                    verification = j.optString("verification", "UNVERIFIED"),
                    provenance = j.optString("provenance", Provenance.SOURCED)
                )
            },
            documents = list(o, "documents") { j ->
                DocumentEntity(
                    id = j.getLong("id"), title = j.getString("title"), kind = j.getString("kind"),
                    storedFileName = j.getString("storedFileName"), mimeType = j.getString("mimeType"),
                    sizeBytes = j.getLong("sizeBytes"), addedAtMillis = j.getLong("addedAtMillis"),
                    expiresEpochDay = j.long("expiresEpochDay"), inEmergencyPacket = j.optBoolean("inEmergencyPacket", true)
                )
            },
            readiness = list(o, "readiness") { j ->
                ReadinessItemEntity(
                    id = j.getLong("id"), kind = j.getString("kind"), title = j.getString("title"),
                    provider = j.optString("provider"), reference = j.optString("reference"), phone = j.optString("phone"),
                    status = j.optString("status", "PLANNED"), confirmationRef = j.str("confirmationRef"),
                    expiresEpochDay = j.long("expiresEpochDay"), notes = j.optString("notes")
                )
            },
            reminders = list(o, "reminders") { j ->
                ReminderEntity(id = j.getLong("id"), title = j.getString("title"), dueEpochDay = j.getLong("dueEpochDay"), done = j.optBoolean("done"))
            },
            // Exchange rates arrived in version 2: only older files may leave them out.
            fxRates = list(o, "fxRates", optional = version < 2) { j ->
                FxRateEntity(
                    currency = j.getString("currency"), basePerUnitMicros = j.getLong("basePerUnitMicros"),
                    asOfEpochDay = j.getLong("asOfEpochDay"), sourceNote = j.optString("sourceNote"),
                    provenance = j.optString("provenance", Provenance.USER_ENTERED)
                )
            },
            connections = list(o, "connections", optional = version < 3) { j ->
                AccountConnectionEntity(j.getString("id"), j.getString("provider"), j.getString("displayName"), j.getString("endpoint"), j.str("credentialAlias"), j.optString("scopes", "read"), j.optString("status", ConnectionStatus.NOT_CONFIGURED), j.long("lastSuccessfulSyncMillis"), j.str("lastError"), j.optLong("staleAfterMillis", 900000), j.optLong("updatedAtMillis", 0))
            },
            opportunities = list(o, "opportunities", optional = version < 3) { j ->
                ArbitrageOpportunityEntity(j.getString("id"), j.getString("category"), j.getString("buyerRequirement"), j.str("providerUsername"), j.getString("serviceTitle"), j.str("sourceUrl"), j.long("priceMinor"), j.optString("currency", "USD"), j.int("deliveryDays"), j.long("ratingMicros"), j.int("reviewCount"), j.int("revisions"), j.long("estimatedResaleMinor"), j.optInt("riskScore"), j.optInt("qualityScore"), j.optInt("marginScore"), j.optInt("turnaroundScore"), j.optInt("compositeScore"), j.optString("status", ArbitrageStatus.RECOMMENDED), j.optLong("retrievedAtMillis"), j.optLong("staleAfterMillis", 86400000), j.optString("provenance", Provenance.SOURCED))
            }
        )
    }

    /** Reads at most [maxBytes], failing instead of loading an oversized file into memory. */
    fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            require(out.size() <= maxBytes) { "the file is larger than ${maxBytes / (1024 * 1024)} MB" }
        }
        return out.toByteArray()
    }

    private fun <T> arr(items: List<T>, fill: JSONObject.(T) -> Unit): JSONArray =
        JSONArray().apply { items.forEach { put(JSONObject().apply { fill(it) }) } }

    /**
     * Reads one table. A missing or wrong-typed table is an error, never an empty list: restoring
     * replaces every table, so treating damage as "empty" would silently delete data.
     * [optional] tables (added in later versions) may be absent.
     */
    private fun <T> list(o: JSONObject, key: String, optional: Boolean = false, map: (JSONObject) -> T): List<T> {
        if (!o.has(key)) {
            require(optional) { "The backup has no \"$key\" list" }
            return emptyList()
        }
        val a = o.optJSONArray(key) ?: throw IllegalArgumentException("\"$key\" in the backup is not a list")
        return (0 until a.length()).map { i ->
            val item = a.optJSONObject(i) ?: throw IllegalArgumentException("Entry ${i + 1} of \"$key\" is not an object")
            map(item)
        }
    }

    private fun JSONObject.str(key: String): String? = if (isNull(key) || !has(key)) null else getString(key)
    private fun JSONObject.long(key: String): Long? = if (isNull(key) || !has(key)) null else getLong(key)
    private fun JSONObject.int(key: String): Int? = if (isNull(key) || !has(key)) null else getInt(key)
}
