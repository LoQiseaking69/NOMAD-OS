package com.hermitech.nomados

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hermitech.nomados.data.BackupCodec
import com.hermitech.nomados.data.BudgetEntity
import com.hermitech.nomados.data.DestinationEntity
import com.hermitech.nomados.data.DocumentEntity
import com.hermitech.nomados.data.EmergencyPacket
import com.hermitech.nomados.data.FxRateEntity
import com.hermitech.nomados.data.toFxTable
import com.hermitech.nomados.data.ItineraryLegEntity
import com.hermitech.nomados.data.NomadDatabase
import com.hermitech.nomados.data.NomadRepository
import com.hermitech.nomados.data.PlanningProfileEntity
import com.hermitech.nomados.data.ReadinessItemEntity
import com.hermitech.nomados.data.RecurringIncomeEntity
import com.hermitech.nomados.data.ReminderEntity
import com.hermitech.nomados.data.ReminderPlanner
import com.hermitech.nomados.data.BackupValidator
import com.hermitech.nomados.data.Seed
import com.hermitech.nomados.data.SourcedFactEntity
import com.hermitech.nomados.data.TransactionEntity
import com.hermitech.nomados.data.cost
import com.hermitech.nomados.data.milestones
import com.hermitech.nomados.data.toEpochMillis
import com.hermitech.nomados.data.toLedger
import com.hermitech.nomados.data.toStay
import com.hermitech.nomados.data.toStayRule
import com.hermitech.nomados.domain.BookingStatus
import com.hermitech.nomados.domain.BudgetStatus
import com.hermitech.nomados.domain.ComplianceEngine
import com.hermitech.nomados.domain.Direction
import com.hermitech.nomados.domain.FinanceEngine
import com.hermitech.nomados.domain.FinanceSnapshot
import com.hermitech.nomados.domain.Fx
import com.hermitech.nomados.domain.FxTable
import com.hermitech.nomados.domain.MonthFlow
import com.hermitech.nomados.domain.ItineraryIssue
import com.hermitech.nomados.domain.MilestoneProgress
import com.hermitech.nomados.domain.Money
import com.hermitech.nomados.domain.Reminder
import com.hermitech.nomados.domain.ReminderEngine
import com.hermitech.nomados.domain.ReserveCheck
import com.hermitech.nomados.domain.Stay
import com.hermitech.nomados.domain.StayAssessment
import com.hermitech.nomados.domain.TravelEngine
import com.hermitech.nomados.reminders.ReminderScheduler
import com.hermitech.nomados.security.DocumentVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

data class LegView(val leg: ItineraryLegEntity, val destination: DestinationEntity?, val stay: Stay?, val estimatedCostMinor: Long?)

data class UiState(
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val profile: PlanningProfileEntity = Seed.profile,
    val transactions: List<TransactionEntity> = emptyList(),
    val recurring: List<RecurringIncomeEntity> = emptyList(),
    val budgets: List<BudgetEntity> = emptyList(),
    val destinations: List<DestinationEntity> = emptyList(),
    val legs: List<LegView> = emptyList(),
    val facts: List<SourcedFactEntity> = emptyList(),
    val documents: List<DocumentEntity> = emptyList(),
    val readiness: List<ReadinessItemEntity> = emptyList(),
    val userReminders: List<ReminderEntity> = emptyList(),
    val finance: FinanceSnapshot? = null,
    val budgetStatuses: List<BudgetStatus> = emptyList(),
    val milestones: List<MilestoneProgress> = emptyList(),
    val recurringTotalMinor: Long = 0,
    val itineraryIssues: List<ItineraryIssue> = emptyList(),
    val itineraryCostMinor: Long = 0,
    val itineraryCostComplete: Boolean = true,
    val assessments: List<StayAssessment> = emptyList(),
    val taxDays: Map<String, Int> = emptyMap(),
    val upcoming: List<Reminder> = emptyList(),
    val overdue: List<Reminder> = emptyList(),
    val pendingRecurringCount: Int = 0,
    val fxRates: List<FxRateEntity> = emptyList(),
    val fx: FxTable = FxTable.EMPTY,
    /** Last six months of actual income and spending, oldest first. */
    val monthlyFlows: List<MonthFlow> = emptyList()
)

private data class Db(
    val profile: PlanningProfileEntity?,
    val transactions: List<TransactionEntity>,
    val recurring: List<RecurringIncomeEntity>,
    val budgets: List<BudgetEntity>,
    val destinations: List<DestinationEntity>,
    val legs: List<ItineraryLegEntity>,
    val facts: List<SourcedFactEntity>,
    val documents: List<DocumentEntity>,
    val readiness: List<ReadinessItemEntity>,
    val reminders: List<ReminderEntity>,
    val fxRates: List<FxRateEntity>
)

class NomadViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = NomadRepository(NomadDatabase.get(app))
    private val dao = repo.dao
    private val vault = DocumentVault(app)

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }
    private fun say(text: String) { _message.value = text }

    private val first = combine(
        dao.observeProfile(), dao.observeTransactions(), dao.observeRecurring(), dao.observeBudgets(), dao.observeDestinations()
    ) { p, t, r, b, d -> listOf(p, t, r, b, d) }
    private val second = combine(
        dao.observeLegs(), dao.observeFacts(), dao.observeDocuments(), dao.observeReadiness(), dao.observeReminders()
    ) { l, f, doc, rd, rm -> listOf(l, f, doc, rd, rm) }

    @Suppress("UNCHECKED_CAST")
    val state: StateFlow<UiState> = combine(first, second, dao.observeFxRates()) { a, b, fx ->
        Db(
            a[0] as PlanningProfileEntity?, a[1] as List<TransactionEntity>, a[2] as List<RecurringIncomeEntity>,
            a[3] as List<BudgetEntity>, a[4] as List<DestinationEntity>, b[0] as List<ItineraryLegEntity>,
            b[1] as List<SourcedFactEntity>, b[2] as List<DocumentEntity>, b[3] as List<ReadinessItemEntity>,
            b[4] as List<ReminderEntity>, fx
        )
    }.map { derive(it) }.stateIn(viewModelScope, SharingStarted.Eagerly, UiState())

    init {
        viewModelScope.launch { repo.seedIfEmpty() }
        viewModelScope.launch {
            // Wait for the database's first emission: planning from the empty initial state would
            // forget which reminders were already delivered and post them again.
            state.filter { it.loaded }.map { it.upcoming }.distinctUntilChanged().collect { reminders ->
                runCatching { ReminderScheduler.scheduleAll(getApplication<Application>(), reminders) }
            }
        }
    }

    private fun derive(db: Db): UiState {
        val today = LocalDate.now()
        val profile = db.profile ?: Seed.profile
        val base = profile.baseCurrency
        val fx = db.fxRates.toFxTable(base)
        // Other-currency entries with a recorded rate are counted in the base currency.
        val normalized = fx.normalize(db.transactions.map { it.toLedger() })
        val ledger = normalized.entries
        val destById = db.destinations.associateBy { it.id }
        val activeRecurring = db.recurring.filter { it.active && fx.canConvert(it.currency) }
        val recurringTotal = activeRecurring.sumOf { fx.toBase(it.amountMinor, it.currency) ?: 0L }

        fun monthlyCost(d: DestinationEntity): Long? = d.takeIf { it.cost().isSet }?.let { fx.toBase(it.cost().totalMonthlyMinor, it.costCurrency) }

        val legViews = db.legs.map { leg ->
            val dest = destById[leg.destinationId]
            val stay = leg.toStay(destById)
            val monthly = dest?.let { monthlyCost(it) }
            val cost = if (stay != null && monthly != null) TravelEngine.prorate(monthly, stay.nights) else null
            LegView(leg, dest, stay, cost)
        }
        val stays = legViews.mapNotNull { it.stay }
        val future = legViews.filter { it.stay != null && !it.stay.depart.isBefore(today) }
        val currentOrNext = future.minByOrNull { it.leg.arriveEpochDay }?.destination
        val planned = currentOrNext?.let { monthlyCost(it) }

        val finance = FinanceEngine.snapshot(
            startingCapitalMinor = profile.startingCapitalMinor,
            reserveMinor = profile.protectedReserveMinor,
            recurringIncomeMinor = recurringTotal,
            entries = ledger,
            baseCurrency = base,
            today = today,
            plannedMonthlyCostMinor = planned
        ).copy(convertedForeignCount = normalized.convertedCount)
        val rules = db.facts.mapNotNull { it.toStayRule() }
        val assessments = ComplianceEngine.assess(stays, rules)
        val reminders = ReminderPlanner.build(assessments, db.facts, db.documents, db.readiness, db.reminders, today)
        val thisMonth = YearMonth.from(today).toString()

        return UiState(
            loaded = db.profile != null,
            today = today,
            profile = profile,
            transactions = db.transactions,
            recurring = db.recurring,
            budgets = db.budgets,
            destinations = db.destinations,
            legs = legViews,
            facts = db.facts,
            documents = db.documents,
            readiness = db.readiness,
            userReminders = db.reminders,
            finance = finance,
            budgetStatuses = FinanceEngine.budgetStatuses(
                db.budgets.map { com.hermitech.nomados.domain.Budget(it.category, it.monthlyLimitMinor) }, ledger, base, YearMonth.from(today)
            ),
            milestones = FinanceEngine.milestoneProgress(recurringTotal, profile.milestones()),
            recurringTotalMinor = recurringTotal,
            itineraryIssues = TravelEngine.validate(stays),
            itineraryCostMinor = future.sumOf { it.estimatedCostMinor ?: 0L },
            itineraryCostComplete = future.all { it.estimatedCostMinor != null },
            assessments = assessments,
            taxDays = TravelEngine.daysByCountry(stays, today.year),
            upcoming = ReminderEngine.upcoming(reminders, today),
            overdue = ReminderEngine.overdue(reminders, today),
            pendingRecurringCount = db.recurring.count { it.active && it.lastPostedMonth != thisMonth },
            fxRates = db.fxRates,
            fx = fx,
            monthlyFlows = FinanceEngine.monthlyFlows(ledger, base, today)
        )
    }

    // ---- Ledger ---------------------------------------------------------------

    /** Returns null on success or an error to show inline. */
    fun addTransaction(
        amountText: String, direction: Direction, category: String, date: LocalDate, note: String, reserveOverride: Boolean,
        currencyText: String = ""
    ): String? {
        val amount = Money.parseToMinor(amountText) ?: return "Enter an amount like 25 or 25.50"
        if (amount == 0L) return "Amount must be more than zero"
        if (category.isBlank()) return "Enter a category"
        if (date.isAfter(LocalDate.now())) return "Only record transactions that have happened. Use a budget for plans."
        val s = state.value
        val finance = s.finance ?: return "Still loading"
        val currency = currencyText.trim().uppercase().ifEmpty { s.profile.baseCurrency }
        if (!Fx.isCurrencyCode(currency)) return "Currency must be a 3-letter code such as USD or GEL"
        // The reserve check needs the amount in the base currency.
        val baseAmount = s.fx.toBase(amount, currency)
        var breach = false
        if (direction == Direction.EXPENSE) {
            if (baseAmount == null) {
                if (s.profile.reserveLocked && !reserveOverride) {
                    return "Record an exchange rate for $currency first (Finance > Exchange rates) so the reserve can be checked, or tick emergency withdrawal."
                }
            } else {
                val check = FinanceEngine.reserveCheck(finance.spendableMinor, baseAmount)
                if (check is ReserveCheck.WouldBreach) {
                    if (s.profile.reserveLocked && !reserveOverride) {
                        return "This would take ${Money.format(check.shortfallMinor, s.profile.baseCurrency)} from the protected reserve. Tick emergency withdrawal to record it anyway."
                    }
                    breach = true
                }
            }
            if (baseAmount == null && reserveOverride) breach = true
        }
        viewModelScope.launch {
            dao.insertTransaction(
                TransactionEntity(
                    amountMinor = amount, currency = currency, direction = direction.name,
                    category = category.trim(), occurredAtEpochMillis = date.toEpochMillis(),
                    note = note.trim().ifBlank { null }, reserveOverride = breach
                )
            )
        }
        return null
    }

    // ---- Exchange rates ---------------------------------------------------------

    /** Records how many base-currency units one unit of [currencyText] is worth on [asOf]. */
    fun saveFxRate(currencyText: String, rateText: String, asOf: LocalDate, source: String): String? {
        val base = state.value.profile.baseCurrency
        val currency = currencyText.trim().uppercase()
        if (!Fx.isCurrencyCode(currency)) return "Currency must be a 3-letter code such as GEL"
        if (currency == base) return "$base is your base currency"
        val micros = Fx.parseRate(rateText) ?: return "Enter a rate above zero with up to 6 decimals, like 0.3642"
        if (asOf.isAfter(LocalDate.now())) return "The rate date can't be in the future"
        viewModelScope.launch {
            dao.saveFxRate(FxRateEntity(currency, micros, asOf.toEpochDay(), source.trim()))
        }
        return null
    }

    fun deleteFxRate(r: FxRateEntity) = viewModelScope.launch { dao.deleteFxRate(r) }

    fun deleteTransaction(t: TransactionEntity) = viewModelScope.launch { dao.deleteTransaction(t) }

    /** Records each active recurring income not yet recorded this month as an actual transaction. */
    fun recordRecurringIncome() = viewModelScope.launch {
        val month = YearMonth.now().toString()
        val due = state.value.recurring.filter { it.active && it.lastPostedMonth != month }
        due.forEach {
            // A zero amount is marked as recorded but adds no transaction.
            if (it.amountMinor > 0) dao.insertTransaction(
                TransactionEntity(
                    amountMinor = it.amountMinor, currency = it.currency, direction = Direction.INCOME.name,
                    category = it.label, occurredAtEpochMillis = LocalDate.now().toEpochMillis(), isRecurring = true
                )
            )
            dao.saveRecurring(it.copy(lastPostedMonth = month))
        }
        say(if (due.isEmpty()) "Nothing left to record this month" else "Recorded ${due.size} income item(s)")
    }

    fun saveRecurring(id: Long, label: String, amountText: String, active: Boolean): String? {
        val amount = Money.parseToMinor(amountText) ?: return "Enter an amount"
        if (label.isBlank()) return "Enter a label"
        val existing = state.value.recurring.firstOrNull { it.id == id }
        viewModelScope.launch {
            dao.saveRecurring(
                existing?.copy(label = label.trim(), amountMinor = amount, active = active)
                    ?: RecurringIncomeEntity(label = label.trim(), amountMinor = amount, active = active)
            )
        }
        return null
    }

    fun deleteRecurring(r: RecurringIncomeEntity) = viewModelScope.launch { dao.deleteRecurring(r) }

    fun saveBudget(category: String, amountText: String): String? {
        val amount = Money.parseToMinor(amountText) ?: return "Enter a monthly limit"
        if (category.isBlank()) return "Enter a category"
        viewModelScope.launch { dao.saveBudget(BudgetEntity(category.trim(), amount)) }
        return null
    }

    fun deleteBudget(b: BudgetEntity) = viewModelScope.launch { dao.deleteBudget(b) }

    fun saveProfile(startText: String, reserveText: String, locked: Boolean, milestonesText: String): String? {
        val start = Money.parseToMinor(startText) ?: return "Enter starting capital"
        val reserve = Money.parseToMinor(reserveText) ?: return "Enter the protected reserve"
        if (reserve > start) return "The reserve can't be larger than starting capital"
        val milestones = milestonesText.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            .map { Money.parseToMinor(it) ?: return "Milestones must be amounts separated by commas" }
        viewModelScope.launch {
            dao.saveProfile(
                state.value.profile.copy(
                    startingCapitalMinor = start, protectedReserveMinor = reserve, reserveLocked = locked,
                    milestonesCsv = milestones.sorted().joinToString(",")
                )
            )
        }
        return null
    }

    // ---- Destinations and itinerary -------------------------------------------

    fun saveDestination(d: DestinationEntity): String? {
        if (d.city.isBlank() || d.country.isBlank()) return "Enter a city and country"
        if (TravelEngine.isExcludedCountry(d.country)) return "Thailand is excluded from destinations"
        viewModelScope.launch { dao.saveDestination(d.copy(city = d.city.trim(), country = d.country.trim())) }
        return null
    }

    fun deleteDestination(d: DestinationEntity): String? {
        if (d.city in Seed.requiredCities) return "${d.city} must stay in the destination set"
        viewModelScope.launch {
            dao.deleteLegsForDestination(d.id)
            dao.deleteDestination(d)
        }
        return null
    }

    fun saveLeg(
        id: Long, destinationId: Long, arrive: LocalDate, depart: LocalDate, mode: String,
        requested: BookingStatus, confirmationRef: String, note: String
    ): String? {
        val dest = state.value.destinations.firstOrNull { it.id == destinationId } ?: return "Pick a destination"
        if (TravelEngine.isExcludedCountry(dest.country)) return "Thailand is excluded from itineraries"
        if (depart.isBefore(arrive)) return "Departure must be on or after arrival"
        val status = ComplianceEngine.effectiveStatus(requested, confirmationRef)
        val warning = if (requested == BookingStatus.CONFIRMED && status != BookingStatus.CONFIRMED) "Saved as planned: a confirmation reference is required" else null
        viewModelScope.launch {
            dao.saveLeg(
                ItineraryLegEntity(
                    id = id, destinationId = destinationId, arriveEpochDay = arrive.toEpochDay(), departEpochDay = depart.toEpochDay(),
                    transportMode = mode.trim(), bookingStatus = status.name,
                    confirmationRef = confirmationRef.trim().ifBlank { null }, note = note.trim()
                )
            )
            warning?.let { say(it) }
        }
        return null
    }

    fun deleteLeg(l: ItineraryLegEntity) = viewModelScope.launch { dao.deleteLeg(l) }

    // ---- Sourced facts ----------------------------------------------------------

    fun saveFact(f: SourcedFactEntity): String? {
        if (f.title.isBlank() || f.country.isBlank()) return "Enter a country and title"
        val check = ComplianceEngine.checkFact(f.sourceUrl, f.jurisdiction, f.retrievedAtMillis)
        if (!check.valid) return check.problems.joinToString(". ")
        if (TravelEngine.isExcludedCountry(f.country)) return "Thailand is excluded"
        viewModelScope.launch { dao.saveFact(f.copy(sourceUrl = f.sourceUrl.trim(), jurisdiction = f.jurisdiction.trim())) }
        return null
    }

    fun deleteFact(f: SourcedFactEntity) = viewModelScope.launch { dao.deleteFact(f) }

    // ---- Readiness and reminders -------------------------------------------------

    fun saveReadiness(item: ReadinessItemEntity, requestConfirmed: Boolean): String? {
        if (item.title.isBlank()) return "Enter a title"
        val status = ComplianceEngine.effectiveStatus(if (requestConfirmed) BookingStatus.CONFIRMED else BookingStatus.PLANNED, item.confirmationRef)
        viewModelScope.launch {
            dao.saveReadiness(item.copy(status = status.name, confirmationRef = item.confirmationRef?.trim()?.ifBlank { null }))
            if (requestConfirmed && status != BookingStatus.CONFIRMED) say("Saved as not confirmed: a confirmation reference is required")
        }
        return null
    }

    fun deleteReadiness(item: ReadinessItemEntity) = viewModelScope.launch { dao.deleteReadiness(item) }

    fun addReminder(title: String, due: LocalDate): String? {
        if (title.isBlank()) return "Enter a title"
        viewModelScope.launch { dao.saveReminder(ReminderEntity(title = title.trim(), dueEpochDay = due.toEpochDay())) }
        return null
    }

    fun completeReminder(r: ReminderEntity) = viewModelScope.launch { dao.saveReminder(r.copy(done = true)) }
    fun deleteReminder(r: ReminderEntity) = viewModelScope.launch { dao.deleteReminder(r) }

    // ---- Vault ---------------------------------------------------------------------

    fun importDocument(uri: Uri, title: String, kind: String, expires: LocalDate?) = viewModelScope.launch {
        try {
            val imported = withContext(Dispatchers.IO) { vault.import(uri) }
            dao.saveDocument(
                DocumentEntity(
                    title = title.ifBlank { imported.displayName }, kind = kind.ifBlank { "Document" },
                    storedFileName = imported.storedFileName, mimeType = imported.mimeType, sizeBytes = imported.sizeBytes,
                    addedAtMillis = System.currentTimeMillis(), expiresEpochDay = expires?.toEpochDay()
                )
            )
            say("Encrypted and saved ${title.ifBlank { imported.displayName }}")
        } catch (e: Exception) {
            say("Could not add the document: ${e.message}")
        }
    }

    fun exportDocument(doc: DocumentEntity, target: Uri) = viewModelScope.launch {
        try {
            withContext(Dispatchers.IO) { vault.exportTo(doc.storedFileName, target) }
            say("Saved a decrypted copy of ${doc.title}")
        } catch (e: Exception) {
            say("Could not export: ${e.message}")
        }
    }

    fun toggleInPacket(doc: DocumentEntity) = viewModelScope.launch { dao.saveDocument(doc.copy(inEmergencyPacket = !doc.inEmergencyPacket)) }

    fun deleteDocument(doc: DocumentEntity) = viewModelScope.launch {
        withContext(Dispatchers.IO) { vault.delete(doc.storedFileName) }
        dao.deleteDocument(doc)
    }

    fun emergencyPacketText(): String {
        val s = state.value
        val finance = s.finance ?: return ""
        return EmergencyPacket.build(
            s.today, finance, s.profile.baseCurrency, s.readiness, s.documents, s.legs.map { it.leg },
            s.destinations.associateBy { it.id }
        )
    }

    // ---- Backup and restore --------------------------------------------------------

    fun exportBackup(target: Uri) = viewModelScope.launch {
        try {
            val json = BackupCodec.encode(repo.snapshot(), System.currentTimeMillis())
            withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(target, "wt")?.use { it.write(json.toByteArray()) }
                    ?: error("Could not open the file")
            }
            say("Backup saved")
        } catch (e: Exception) {
            say("Backup failed: ${e.message}")
        }
    }

    fun importBackup(source: Uri) = viewModelScope.launch {
        try {
            val text = withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openInputStream(source)?.use { input ->
                    BackupCodec.readLimited(input, MAX_BACKUP_BYTES).decodeToString()
                } ?: error("Could not open the file")
            }
            val decoded = try {
                BackupCodec.decode(text)
            } catch (e: IllegalArgumentException) {
                throw e
            } catch (e: Exception) {
                throw IllegalArgumentException("the file is damaged or not a NOMAD OS backup")
            }
            val check = BackupValidator.check(decoded)
            if (!check.ok) {
                say("Restore stopped, nothing was changed: " + check.problems.take(3).joinToString("; ") +
                    if (check.problems.size > 3) " (and ${check.problems.size - 3} more)" else "")
                return@launch
            }
            repo.restore(check.data)
            val missing = check.data.documents.count { !vault.exists(it.storedFileName) }
            val notes = buildList {
                addAll(check.fixes)
                if (missing > 0) add("$missing vault file(s) are not on this device")
            }
            say(if (notes.isEmpty()) "Backup restored" else "Backup restored. " + notes.joinToString(". ") + ".")
        } catch (e: Exception) {
            say("Restore failed: ${e.message}")
        }
    }

    private companion object {
        const val MAX_BACKUP_BYTES = 20 * 1024 * 1024
    }
}
