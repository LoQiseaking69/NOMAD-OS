package com.hermitech.nomados

import com.hermitech.nomados.data.ArbitrageOpportunityEntity
import com.hermitech.nomados.data.ArbitrageStatus
import com.hermitech.nomados.data.BudgetEntity
import com.hermitech.nomados.data.DestinationEntity
import com.hermitech.nomados.data.FxRateEntity
import com.hermitech.nomados.data.IntegrationAuditEntity
import com.hermitech.nomados.data.ItineraryLegEntity
import com.hermitech.nomados.data.NomadDao
import com.hermitech.nomados.data.ReadinessItemEntity
import com.hermitech.nomados.data.RecurringIncomeEntity
import com.hermitech.nomados.data.ReminderEntity
import com.hermitech.nomados.data.Seed
import com.hermitech.nomados.data.SourcedFactEntity
import com.hermitech.nomados.data.TransactionEntity
import com.hermitech.nomados.data.toEpochMillis
import com.hermitech.nomados.domain.BookingStatus
import com.hermitech.nomados.domain.ComplianceEngine
import com.hermitech.nomados.domain.Direction
import com.hermitech.nomados.domain.FinanceEngine
import com.hermitech.nomados.domain.Fx
import com.hermitech.nomados.domain.Money
import com.hermitech.nomados.domain.ReserveCheck
import com.hermitech.nomados.domain.TravelEngine
import java.time.LocalDate
import java.time.YearMonth

/**
 * Every change NOMAD OS makes to its records, with the product's data rules (docs/PRODUCT_SCOPE.md)
 * checked in one place. The screens and the local API both go through here, so a rule can't be
 * skipped by coming in from the API.
 *
 * Each command checks first and returns [Plan.Rejected] with the reason, or [Plan.Accepted] with the
 * write still to run: the screens show the reason at once and run the write in the background; the
 * API runs it and answers with what happened.
 */
sealed interface Plan {
    data class Rejected(val reason: String) : Plan
    /** [run] writes and returns the id it saved, if any. [note] is a warning the user should see. */
    class Accepted(val note: String? = null, val run: suspend () -> Long? = { null }) : Plan
}

class NomadCommands(private val dao: NomadDao, private val now: () -> LocalDate = { LocalDate.now() }) {
    private fun no(reason: String) = Plan.Rejected(reason)
    private fun ok(note: String? = null, run: suspend () -> Long?) = Plan.Accepted(note, run)

    // ---- Ledger
    fun addTransaction(
        s: UiState, amountText: String, direction: Direction, category: String, date: LocalDate, note: String,
        reserveOverride: Boolean, currencyText: String = "",
    ): Plan {
        val amount = Money.parseToMinor(amountText) ?: return no("Enter an amount like 25 or 25.50")
        if (amount == 0L) return no("Amount must be more than zero")
        if (category.isBlank()) return no("Enter a category")
        if (date.isAfter(now())) return no("Only record transactions that have happened. Use a budget for plans.")
        val finance = s.finance ?: return no("Still loading")
        val currency = currencyText.trim().uppercase().ifEmpty { s.profile.baseCurrency }
        if (!Fx.isCurrencyCode(currency)) return no("Currency must be a 3-letter code such as USD or GEL")
        val baseAmount = s.fx.toBase(amount, currency)
        var breach = false
        if (direction == Direction.EXPENSE) {
            if (baseAmount == null) {
                if (s.profile.reserveLocked && !reserveOverride) {
                    return no("Record an exchange rate for $currency first (Finance > Exchange rates) so the reserve can be checked, or tick emergency withdrawal.")
                }
            } else {
                val check = FinanceEngine.reserveCheck(finance.spendableMinor, baseAmount)
                if (check is ReserveCheck.WouldBreach) {
                    if (s.profile.reserveLocked && !reserveOverride) {
                        return no("This would take ${Money.format(check.shortfallMinor, s.profile.baseCurrency)} from the protected reserve. Tick emergency withdrawal to record it anyway.")
                    }
                    breach = true
                }
            }
            if (baseAmount == null && reserveOverride) breach = true
        }
        return ok {
            dao.insertTransaction(
                TransactionEntity(
                    amountMinor = amount, currency = currency, direction = direction.name, category = category.trim(),
                    occurredAtEpochMillis = date.toEpochMillis(), note = note.trim().ifBlank { null }, reserveOverride = breach,
                )
            )
        }
    }

    fun deleteTransaction(s: UiState, id: Long): Plan {
        val t = s.transactions.firstOrNull { it.id == id } ?: return no("No transaction $id")
        return ok { dao.deleteTransaction(t); null }
    }

    fun saveFxRate(s: UiState, currencyText: String, rateText: String, asOf: LocalDate, source: String): Plan {
        val base = s.profile.baseCurrency
        val currency = currencyText.trim().uppercase()
        if (!Fx.isCurrencyCode(currency)) return no("Currency must be a 3-letter code such as GEL")
        if (currency == base) return no("$base is your base currency")
        val micros = Fx.parseRate(rateText) ?: return no("Enter a rate above zero with up to 6 decimals, like 0.3642")
        if (asOf.isAfter(now())) return no("The rate date can't be in the future")
        return ok { dao.saveFxRate(FxRateEntity(currency, micros, asOf.toEpochDay(), source.trim())); null }
    }

    fun deleteFxRate(s: UiState, currency: String): Plan {
        val r = s.fxRates.firstOrNull { it.currency == currency.trim().uppercase() } ?: return no("No rate recorded for $currency")
        return ok { dao.deleteFxRate(r); null }
    }

    /** Records each active recurring income not yet recorded this month, as an actual transaction. */
    fun recordRecurringIncome(s: UiState): Plan {
        val today = now()
        val month = YearMonth.from(today).toString()
        val due = s.recurring.filter { it.active && it.lastPostedMonth != month }
        return ok(if (due.isEmpty()) "Nothing left to record this month" else "Recorded ${due.size} income item(s)") {
            due.forEach {
                if (it.amountMinor > 0) dao.insertTransaction(
                    TransactionEntity(
                        amountMinor = it.amountMinor, currency = it.currency, direction = Direction.INCOME.name,
                        category = it.label, occurredAtEpochMillis = today.toEpochMillis(), isRecurring = true,
                    )
                )
                dao.saveRecurring(it.copy(lastPostedMonth = month))
            }
            due.size.toLong()
        }
    }

    fun saveRecurring(s: UiState, id: Long, label: String, amountText: String, active: Boolean): Plan {
        val amount = Money.parseToMinor(amountText) ?: return no("Enter an amount")
        if (label.isBlank()) return no("Enter a label")
        val existing = s.recurring.firstOrNull { it.id == id }
        if (id != 0L && existing == null) return no("No recurring income $id")
        return ok {
            dao.saveRecurring(
                existing?.copy(label = label.trim(), amountMinor = amount, active = active)
                    ?: RecurringIncomeEntity(label = label.trim(), amountMinor = amount, active = active)
            )
        }
    }

    fun deleteRecurring(s: UiState, id: Long): Plan {
        val r = s.recurring.firstOrNull { it.id == id } ?: return no("No recurring income $id")
        return ok { dao.deleteRecurring(r); null }
    }

    fun saveBudget(category: String, amountText: String): Plan {
        val amount = Money.parseToMinor(amountText) ?: return no("Enter a monthly limit")
        if (category.isBlank()) return no("Enter a category")
        return ok { dao.saveBudget(BudgetEntity(category.trim(), amount)); null }
    }

    fun deleteBudget(s: UiState, category: String): Plan {
        val b = s.budgets.firstOrNull { it.category.equals(category.trim(), ignoreCase = true) } ?: return no("No budget for $category")
        return ok { dao.deleteBudget(b); null }
    }

    fun saveProfile(s: UiState, startText: String, reserveText: String, locked: Boolean, milestonesText: String): Plan {
        val start = Money.parseToMinor(startText) ?: return no("Enter starting capital")
        val reserve = Money.parseToMinor(reserveText) ?: return no("Enter the protected reserve")
        if (reserve > start) return no("The reserve can't be larger than starting capital")
        val milestones = milestonesText.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            .map { Money.parseToMinor(it) ?: return no("Milestones must be amounts separated by commas") }
        return ok {
            dao.saveProfile(s.profile.copy(startingCapitalMinor = start, protectedReserveMinor = reserve, reserveLocked = locked, milestonesCsv = milestones.sorted().joinToString(",")))
            null
        }
    }

    // ---- Destinations and itinerary
    fun saveDestination(d: DestinationEntity): Plan {
        if (d.city.isBlank() || d.country.isBlank()) return no("Enter a city and country")
        if (TravelEngine.isExcludedCountry(d.country)) return no("Thailand is excluded from destinations")
        return ok { dao.saveDestination(d.copy(city = d.city.trim(), country = d.country.trim())) }
    }

    fun deleteDestination(s: UiState, id: Long): Plan {
        val d = s.destinations.firstOrNull { it.id == id } ?: return no("No destination $id")
        if (d.city in Seed.requiredCities) return no("${d.city} must stay in the destination set")
        return ok { dao.deleteLegsForDestination(d.id); dao.deleteDestination(d); null }
    }

    fun saveLeg(
        s: UiState, id: Long, destinationId: Long, arrive: LocalDate, depart: LocalDate, mode: String,
        requested: BookingStatus, confirmationRef: String, note: String,
    ): Plan {
        val dest = s.destinations.firstOrNull { it.id == destinationId } ?: return no("Pick a destination")
        if (TravelEngine.isExcludedCountry(dest.country)) return no("Thailand is excluded from itineraries")
        if (depart.isBefore(arrive)) return no("Departure must be on or after arrival")
        if (id != 0L && s.legs.none { it.leg.id == id }) return no("No itinerary leg $id")
        val status = ComplianceEngine.effectiveStatus(requested, confirmationRef)
        val warning = if (requested == BookingStatus.CONFIRMED && status != BookingStatus.CONFIRMED) "Saved as planned: a confirmation reference is required" else null
        return ok(warning) {
            dao.saveLeg(
                ItineraryLegEntity(
                    id = id, destinationId = destinationId, arriveEpochDay = arrive.toEpochDay(), departEpochDay = depart.toEpochDay(),
                    transportMode = mode.trim(), bookingStatus = status.name, confirmationRef = confirmationRef.trim().ifBlank { null }, note = note.trim(),
                )
            )
        }
    }

    fun deleteLeg(s: UiState, id: Long): Plan {
        val l = s.legs.firstOrNull { it.leg.id == id }?.leg ?: return no("No itinerary leg $id")
        return ok { dao.deleteLeg(l); null }
    }

    // ---- Sourced facts
    fun saveFact(f: SourcedFactEntity): Plan {
        if (f.title.isBlank() || f.country.isBlank()) return no("Enter a country and title")
        val check = ComplianceEngine.checkFact(f.sourceUrl, f.jurisdiction, f.retrievedAtMillis)
        if (!check.valid) return no(check.problems.joinToString(". "))
        if (TravelEngine.isExcludedCountry(f.country)) return no("Thailand is excluded")
        return ok { dao.saveFact(f.copy(sourceUrl = f.sourceUrl.trim(), jurisdiction = f.jurisdiction.trim())) }
    }

    fun deleteFact(s: UiState, id: Long): Plan {
        val f = s.facts.firstOrNull { it.id == id } ?: return no("No rule $id")
        return ok { dao.deleteFact(f); null }
    }

    // ---- Readiness and reminders
    fun saveReadiness(item: ReadinessItemEntity, requestConfirmed: Boolean): Plan {
        if (item.title.isBlank()) return no("Enter a title")
        val status = ComplianceEngine.effectiveStatus(if (requestConfirmed) BookingStatus.CONFIRMED else BookingStatus.PLANNED, item.confirmationRef)
        val warning = if (requestConfirmed && status != BookingStatus.CONFIRMED) "Saved as not confirmed: a confirmation reference is required" else null
        return ok(warning) { dao.saveReadiness(item.copy(status = status.name, confirmationRef = item.confirmationRef?.trim()?.ifBlank { null })) }
    }

    fun deleteReadiness(s: UiState, id: Long): Plan {
        val r = s.readiness.firstOrNull { it.id == id } ?: return no("No readiness item $id")
        return ok { dao.deleteReadiness(r); null }
    }

    fun addReminder(title: String, due: LocalDate): Plan {
        if (title.isBlank()) return no("Enter a title")
        return ok { dao.saveReminder(ReminderEntity(title = title.trim(), dueEpochDay = due.toEpochDay())) }
    }

    fun completeReminder(s: UiState, id: Long): Plan {
        val r = s.userReminders.firstOrNull { it.id == id } ?: return no("No reminder $id")
        return ok { dao.saveReminder(r.copy(done = true)) }
    }

    fun deleteReminder(s: UiState, id: Long): Plan {
        val r = s.userReminders.firstOrNull { it.id == id } ?: return no("No reminder $id")
        return ok { dao.deleteReminder(r); null }
    }

    fun setDocumentInPacket(s: UiState, id: Long, inPacket: Boolean): Plan {
        val d = s.documents.firstOrNull { it.id == id } ?: return no("No document $id")
        return ok { dao.saveDocument(d.copy(inEmergencyPacket = inPacket)) }
    }

    // ---- Arbitrage
    /**
     * Statuses another app may set. Approving contact or purchase stays a human tap inside NOMAD OS,
     * because each leads to a real message or a real payment.
     */
    fun setOpportunityStatus(items: List<ArbitrageOpportunityEntity>, id: String, status: String, actor: String): Plan {
        val item = items.firstOrNull { it.id == id } ?: return no("No opportunity $id")
        if (status !in API_OPPORTUNITY_STATUSES) return no("Only ${API_OPPORTUNITY_STATUSES.joinToString(", ")} can be set from outside NOMAD OS; approvals to contact or buy are made in the app")
        return ok {
            dao.saveOpportunity(item.copy(status = status))
            dao.addAudit(IntegrationAuditEntity(action = "SET_OPPORTUNITY_STATUS", target = id, decision = status, details = "Set through the local API. No marketplace action was taken.", actor = actor))
            null
        }
    }

    companion object {
        val API_OPPORTUNITY_STATUSES = listOf(ArbitrageStatus.RECOMMENDED, ArbitrageStatus.NEEDS_REVIEW, ArbitrageStatus.DISMISSED)
    }
}
