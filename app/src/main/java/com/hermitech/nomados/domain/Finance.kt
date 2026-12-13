package com.hermitech.nomados.domain

import java.time.LocalDate
import java.time.YearMonth

enum class Direction { INCOME, EXPENSE }

/** An actual, recorded transaction. Estimates and forecasts never use this type (data rule 1). */
data class LedgerEntry(
    val amountMinor: Long,
    val currency: String,
    val direction: Direction,
    val category: String,
    val date: LocalDate
)

data class Budget(val category: String, val monthlyLimitMinor: Long)

data class BudgetStatus(val category: String, val limitMinor: Long, val spentMinor: Long) {
    val remainingMinor: Long get() = limitMinor - spentMinor
    val overBudget: Boolean get() = spentMinor > limitMinor
    val fraction: Float get() = if (limitMinor <= 0) 0f else (spentMinor.toFloat() / limitMinor).coerceIn(0f, 1f)
}

enum class BurnBasis { HISTORY, PLANNED_ESTIMATE, NONE }

data class FinanceSnapshot(
    val balanceMinor: Long,
    val reserveMinor: Long,
    val spendableMinor: Long,
    /** Entries in another currency than the base, left out because no FX rate is recorded. */
    val excludedForeignCount: Int,
    val monthIncomeMinor: Long,
    val monthExpenseMinor: Long,
    val recurringIncomeMinor: Long,
    val monthlyBurnMinor: Long,
    val burnBasis: BurnBasis,
    val netMonthlyBurnMinor: Long,
    /** Forecast. Null means recurring income covers the burn. */
    val runwayMonths: Double?,
    val reserveIntact: Boolean,
    /** Entries in another currency counted at an exchange rate you recorded. */
    val convertedForeignCount: Int = 0
)

/** Actual income and spending in one calendar month, in the base currency. */
data class MonthFlow(val month: YearMonth, val incomeMinor: Long, val expenseMinor: Long) {
    val netMinor: Long get() = incomeMinor - expenseMinor
}

sealed interface ReserveCheck {
    data object Allowed : ReserveCheck
    data class WouldBreach(val shortfallMinor: Long) : ReserveCheck
}

data class MilestoneProgress(val targetMinor: Long, val reached: Boolean, val fraction: Float)

object FinanceEngine {
    const val HISTORY_MONTHS = 3

    fun balance(startingCapitalMinor: Long, entries: List<LedgerEntry>, baseCurrency: String): Long =
        startingCapitalMinor + entries.filter { it.currency == baseCurrency }.sumOf { it.signed() }

    fun snapshot(
        startingCapitalMinor: Long,
        reserveMinor: Long,
        recurringIncomeMinor: Long,
        entries: List<LedgerEntry>,
        baseCurrency: String,
        today: LocalDate,
        plannedMonthlyCostMinor: Long? = null
    ): FinanceSnapshot {
        val base = entries.filter { it.currency == baseCurrency }
        val balance = balance(startingCapitalMinor, entries, baseCurrency)
        val spendable = balance - reserveMinor
        val thisMonth = YearMonth.from(today)
        val inMonth = base.filter { YearMonth.from(it.date) == thisMonth }

        val history = averageMonthlyExpense(base, thisMonth)
        val (burn, basis) = when {
            plannedMonthlyCostMinor != null && plannedMonthlyCostMinor > 0 -> plannedMonthlyCostMinor to BurnBasis.PLANNED_ESTIMATE
            history != null -> history to BurnBasis.HISTORY
            else -> 0L to BurnBasis.NONE
        }
        val net = burn - recurringIncomeMinor
        val runway = when {
            spendable <= 0 -> 0.0
            net <= 0 -> null
            else -> spendable.toDouble() / net
        }
        return FinanceSnapshot(
            balanceMinor = balance,
            reserveMinor = reserveMinor,
            spendableMinor = spendable,
            excludedForeignCount = entries.size - base.size,
            monthIncomeMinor = inMonth.filter { it.direction == Direction.INCOME }.sumOf { it.amountMinor },
            monthExpenseMinor = inMonth.filter { it.direction == Direction.EXPENSE }.sumOf { it.amountMinor },
            recurringIncomeMinor = recurringIncomeMinor,
            monthlyBurnMinor = burn,
            burnBasis = basis,
            netMonthlyBurnMinor = net,
            runwayMonths = runway,
            reserveIntact = balance >= reserveMinor
        )
    }

    /** Average expenses over the last [HISTORY_MONTHS] full months that have any activity. */
    fun averageMonthlyExpense(entries: List<LedgerEntry>, current: YearMonth): Long? {
        val months = (1..HISTORY_MONTHS).map { current.minusMonths(it.toLong()) }
        val active = months.filter { m -> entries.any { YearMonth.from(it.date) == m } }
        if (active.isEmpty()) return null
        val total = entries.filter { it.direction == Direction.EXPENSE && YearMonth.from(it.date) in active }
            .sumOf { it.amountMinor }
        return total / active.size
    }

    fun budgetStatuses(budgets: List<Budget>, entries: List<LedgerEntry>, baseCurrency: String, month: YearMonth): List<BudgetStatus> =
        budgets.map { b ->
            val spent = entries.filter {
                it.currency == baseCurrency && it.direction == Direction.EXPENSE &&
                    it.category.equals(b.category, ignoreCase = true) && YearMonth.from(it.date) == month
            }.sumOf { it.amountMinor }
            BudgetStatus(b.category, b.monthlyLimitMinor, spent)
        }

    /** Data rule 5: an expense may not dip into the protected reserve unless explicitly overridden. */
    fun reserveCheck(spendableMinor: Long, expenseMinor: Long): ReserveCheck {
        val after = spendableMinor - expenseMinor
        return if (after >= 0) ReserveCheck.Allowed else ReserveCheck.WouldBreach(-after)
    }

    fun milestoneProgress(monthlyIncomeMinor: Long, milestonesMinor: List<Long>): List<MilestoneProgress> =
        milestonesMinor.sorted().map {
            MilestoneProgress(it, monthlyIncomeMinor >= it, if (it <= 0) 1f else (monthlyIncomeMinor.toFloat() / it).coerceIn(0f, 1f))
        }

    /** The last [months] calendar months up to and including today's, oldest first. */
    fun monthlyFlows(entries: List<LedgerEntry>, baseCurrency: String, today: LocalDate, months: Int = 6): List<MonthFlow> {
        val current = YearMonth.from(today)
        val base = entries.filter { it.currency == baseCurrency }.groupBy { YearMonth.from(it.date) }
        return (months - 1 downTo 0).map { back ->
            val m = current.minusMonths(back.toLong())
            val inMonth = base[m].orEmpty()
            MonthFlow(
                m,
                inMonth.filter { it.direction == Direction.INCOME }.sumOf { it.amountMinor },
                inMonth.filter { it.direction == Direction.EXPENSE }.sumOf { it.amountMinor }
            )
        }
    }

    private fun LedgerEntry.signed() = if (direction == Direction.INCOME) amountMinor else -amountMinor
}
