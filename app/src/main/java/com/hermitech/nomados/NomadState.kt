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

import com.hermitech.nomados.data.NomadDao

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

/** Every table the screens and the API read, loaded together. */
data class Db(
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

/** Reads every table once, for the API (the screens observe them). */
suspend fun NomadDao.loadDb(): Db = Db(
    profile(), allTransactions(), allRecurring(), allBudgets(), allDestinations(), allLegs(),
    allFacts(), allDocuments(), allReadiness(), allReminders(), allFxRates()
)

/**
 * Turns the stored tables into everything the app shows: balances, runway, itinerary checks, stay
 * assessments, reminders. One function for the screens and the API, so both see the same numbers.
 */
fun deriveState(db: Db, today: LocalDate = LocalDate.now()): UiState {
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

