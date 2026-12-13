package com.hermitech.nomados.data

import com.hermitech.nomados.domain.BookingStatus
import com.hermitech.nomados.domain.ComplianceEngine
import com.hermitech.nomados.domain.Direction
import com.hermitech.nomados.domain.TravelEngine
import com.hermitech.nomados.domain.Verification
import com.hermitech.nomados.domain.WorkPermission
import com.hermitech.nomados.security.VaultPaths

/**
 * Result of checking a backup before it replaces every table.
 * [problems] block the restore. [fixes] were applied to [data] and are reported to the user.
 */
data class BackupCheck(val data: BackupData, val problems: List<String>, val fixes: List<String>) {
    val ok: Boolean get() = problems.isEmpty()
}

/**
 * A backup is a plain JSON file anyone can edit, so it is held to the same data rules as
 * the in-app forms (docs/PRODUCT_SCOPE.md) before it is restored:
 * - structural damage (duplicate ids, unknown directions, negative amounts) blocks the restore;
 * - rule breaks the app would never save are repaired and reported, never silently kept.
 */
object BackupValidator {
    private val CURRENCY = Regex("^[A-Z]{3}$")
    private val DIRECTIONS = Direction.entries.map { it.name }.toSet()
    private val WORK = WorkPermission.entries.map { it.name }.toSet()
    private val VERIFY = Verification.entries.map { it.name }.toSet()

    fun check(input: BackupData): BackupCheck {
        val problems = mutableListOf<String>()
        val fixes = mutableListOf<String>()

        // ---- structure: these cannot be repaired without guessing -------------------------
        duplicateIds("transactions", input.transactions.map { it.id }, problems)
        duplicateIds("recurring income", input.recurring.map { it.id }, problems)
        duplicateIds("destinations", input.destinations.map { it.id }, problems)
        duplicateIds("itinerary legs", input.legs.map { it.id }, problems)
        duplicateIds("sourced facts", input.facts.map { it.id }, problems)
        duplicateIds("documents", input.documents.map { it.id }, problems)
        duplicateIds("readiness items", input.readiness.map { it.id }, problems)
        duplicateIds("reminders", input.reminders.map { it.id }, problems)
        input.fxRates.groupBy { it.currency.uppercase() }.filter { it.value.size > 1 }.keys.forEach {
            problems += "Exchange rate for $it appears more than once"
        }
        input.fxRates.forEach { r ->
            if (!CURRENCY.matches(r.currency)) problems += "Exchange rate has an invalid currency \"${r.currency}\""
            if (r.basePerUnitMicros <= 0) problems += "Exchange rate for ${r.currency} is zero or less"
        }
        // Budgets are keyed by the exact category text, so "Food" and "food" can both exist.
        input.budgets.groupBy { it.category }.filter { it.value.size > 1 }.keys.forEach {
            problems += "Budget category \"$it\" appears more than once"
        }

        input.profile?.let { p ->
            if (p.startingCapitalMinor < 0) problems += "Starting capital is negative"
            if (p.protectedReserveMinor < 0) problems += "Protected reserve is negative"
            if (p.monthlyIncomeMinor < 0) problems += "Monthly income is negative"
            if (!CURRENCY.matches(p.baseCurrency)) problems += "Base currency \"${p.baseCurrency}\" is not a 3-letter code"
        }
        input.transactions.forEach { t ->
            // Zero is allowed: a zero recurring income could be recorded by earlier versions.
            if (t.amountMinor < 0) problems += "Transaction ${t.id} has a negative amount"
            if (t.direction !in DIRECTIONS) problems += "Transaction ${t.id} has an unknown direction \"${t.direction}\""
            if (!CURRENCY.matches(t.currency)) problems += "Transaction ${t.id} has an invalid currency \"${t.currency}\""
            if (t.category.isBlank()) problems += "Transaction ${t.id} has no category"
        }
        input.recurring.forEach { r ->
            if (r.amountMinor < 0) problems += "Recurring income \"${r.label}\" is negative"
            if (!CURRENCY.matches(r.currency)) problems += "Recurring income \"${r.label}\" has an invalid currency"
        }
        input.budgets.forEach { b -> if (b.monthlyLimitMinor < 0) problems += "Budget \"${b.category}\" is negative" }
        input.destinations.forEach { d ->
            val parts = listOf(d.accommodationMinor, d.foodMinor, d.transportMinor, d.connectivityMinor, d.otherMinor)
            if (parts.any { it < 0 }) problems += "${d.city} has a negative cost estimate"
        }
        input.documents.forEach { d ->
            if (!VaultPaths.isSafeStoredName(d.storedFileName)) {
                problems += "Document \"${d.title}\" points to an invalid vault file name"
            }
        }
        if (problems.isNotEmpty()) return BackupCheck(input, problems, fixes)

        // ---- data rules: repair and report ---------------------------------------------------
        // Rule 6: no Thailand destinations, itinerary entries or facts.
        val excluded = input.destinations.filter { TravelEngine.isExcludedCountry(it.country) }
        val excludedIds = excluded.map { it.id }.toSet()
        if (excluded.isNotEmpty()) fixes += "Removed ${excluded.size} Thailand destination(s)"
        var destinations = input.destinations.filter { it.id !in excludedIds }
        // Legs are matched against the destinations that came with the backup, before any
        // required destination is added, so a new id can never adopt a removed one's legs.
        val destIds = destinations.map { it.id }.toSet()

        // Required destinations stay in the set, with an id no destination in the file used.
        Seed.destinations.filter { it.city in Seed.requiredCities }.forEach { required ->
            if (destinations.none { it.city.equals(required.city, true) && it.country.equals(required.country, true) }) {
                val nextId = maxOf(input.destinations.maxOfOrNull { it.id } ?: 0L, destinations.maxOfOrNull { it.id } ?: 0L) + 1
                destinations = destinations + required.copy(id = nextId)
                fixes += "Added back ${required.city}, which must stay in the destination set"
            }
        }

        // Legs need an existing destination; rule 4 for bookings.
        val orphanLegs = input.legs.count { it.destinationId !in destIds }
        if (orphanLegs > 0) fixes += "Removed $orphanLegs itinerary leg(s) without a destination"
        var unconfirmedLegs = 0
        val legs = input.legs.filter { it.destinationId in destIds }.map { l ->
            val status = statusOf(l.bookingStatus, l.confirmationRef)
            if (status.name != l.bookingStatus) unconfirmedLegs++
            l.copy(bookingStatus = status.name, confirmationRef = l.confirmationRef?.trim()?.ifBlank { null })
        }
        if (unconfirmedLegs > 0) fixes += "Marked $unconfirmedLegs booking(s) as planned: no confirmation reference"

        // Rules 2, 3 and 6 for sourced facts.
        val thaiFacts = input.facts.count { TravelEngine.isExcludedCountry(it.country) }
        if (thaiFacts > 0) fixes += "Removed $thaiFacts Thailand fact(s)"
        var unsourced = 0
        var unknownWork = 0
        var unknownVerification = 0
        val facts = input.facts.filterNot { TravelEngine.isExcludedCountry(it.country) }.map { f ->
            var out = f
            if (f.workPermission !in WORK) { unknownWork++; out = out.copy(workPermission = WorkPermission.UNKNOWN.name) }
            val sourced = ComplianceEngine.checkFact(f.sourceUrl, f.jurisdiction, f.retrievedAtMillis).valid
            val verification = if (out.verification in VERIFY) out.verification else {
                unknownVerification++
                Verification.UNVERIFIED.name
            }
            if (!sourced && verification == Verification.VERIFIED.name) {
                unsourced++
                out = out.copy(verification = Verification.UNVERIFIED.name)
            } else {
                out = out.copy(verification = verification)
            }
            out
        }
        if (unsourced > 0) fixes += "Marked $unsourced fact(s) unverified: source, jurisdiction or retrieval time missing"
        if (unknownWork > 0) fixes += "Set work permission to unknown on $unknownWork fact(s)"
        if (unknownVerification > 0) fixes += "Set $unknownVerification fact(s) with an unknown verification status to unverified"

        // Rule 4 for insurance and other readiness items.
        var unconfirmedItems = 0
        val readiness = input.readiness.map { r ->
            val status = statusOf(r.status, r.confirmationRef).name
            if (status != r.status) unconfirmedItems++
            r.copy(status = status, confirmationRef = r.confirmationRef?.trim()?.ifBlank { null })
        }
        if (unconfirmedItems > 0) fixes += "Marked $unconfirmedItems readiness item(s) as planned: no confirmation reference"

        // A rate for the base currency itself means nothing; drop it rather than confuse totals.
        val base = input.profile?.baseCurrency ?: Seed.profile.baseCurrency
        val fxRates = input.fxRates.filterNot { it.currency.equals(base, true) }
        if (fxRates.size != input.fxRates.size) fixes += "Removed an exchange rate for the base currency $base"

        val recurring = input.recurring.map { it.copy(dayOfMonth = it.dayOfMonth.coerceIn(1, 31)) }
        if (recurring != input.recurring) fixes += "Moved recurring income days into the 1-31 range"

        return BackupCheck(
            input.copy(destinations = destinations, legs = legs, facts = facts, readiness = readiness, recurring = recurring, fxRates = fxRates),
            problems,
            fixes
        )
    }

    private fun statusOf(raw: String, ref: String?): BookingStatus {
        val requested = if (raw == BookingStatus.CONFIRMED.name) BookingStatus.CONFIRMED else BookingStatus.PLANNED
        return ComplianceEngine.effectiveStatus(requested, ref)
    }

    private fun duplicateIds(table: String, ids: List<Long>, problems: MutableList<String>) {
        val dupes = ids.filter { it != 0L }.groupBy { it }.filter { it.value.size > 1 }.keys
        if (dupes.isNotEmpty()) problems += "The $table list repeats id ${dupes.sorted().joinToString(", ")}"
    }
}
