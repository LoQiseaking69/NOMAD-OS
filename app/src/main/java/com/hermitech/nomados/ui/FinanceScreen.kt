package com.hermitech.nomados.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hermitech.nomados.NomadViewModel
import com.hermitech.nomados.UiState
import com.hermitech.nomados.data.RecurringIncomeEntity
import com.hermitech.nomados.data.toLocalDate
import com.hermitech.nomados.domain.Direction
import com.hermitech.nomados.domain.Money
import java.time.LocalDate

@Composable
fun FinanceScreen(s: UiState, vm: NomadViewModel) {
    val cur = s.profile.baseCurrency
    var addTx by remember { mutableStateOf(false) }
    var editRecurring by remember { mutableStateOf<RecurringIncomeEntity?>(null) }
    var newRecurring by remember { mutableStateOf(false) }
    var addBudget by remember { mutableStateOf(false) }
    var editProfile by remember { mutableStateOf(false) }
    val f = s.finance

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenTitle("FINANCE", "Ledger and runway", "Actual transactions only. Plans live in budgets and destination estimates.") }
        if (f != null) item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard("Balance", Money.formatWhole(f.balanceMinor, cur), Modifier.weight(1f))
                MetricCard("This month", "-" + Money.formatWhole(f.monthExpenseMinor, cur), Modifier.weight(1f),
                    caption = "+" + Money.formatWhole(f.monthIncomeMinor, cur) + " in")
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { addTx = true }) { Text("Add transaction") }
                OutlinedButton(onClick = { vm.recordRecurringIncome() }, enabled = s.pendingRecurringCount > 0) { Text("Record income") }
            }
        }

        item { SectionHeader("Recurring income") { AddButton("recurring income") { newRecurring = true } } }
        if (s.recurring.isEmpty()) item { EmptyNote("No recurring income.") }
        items(s.recurring, key = { "r${it.id}" }) { r ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.label, fontWeight = FontWeight.SemiBold)
                        Text(Money.format(r.amountMinor, r.currency) + "/month" + if (r.active) "" else " • paused", color = Muted, fontSize = 12.sp)
                        r.lastPostedMonth?.let { Text("Last recorded $it", color = Muted, fontSize = 11.sp) }
                    }
                    IconButton(onClick = { editRecurring = r }) { Icon(Icons.Default.Edit, contentDescription = "Edit ${r.label}", tint = Muted) }
                    DeleteButton(r.label) { vm.deleteRecurring(r) }
                }
            }
        }

        item { SectionHeader("Monthly budgets") { AddButton("budget") { addBudget = true } } }
        if (s.budgetStatuses.isEmpty()) item { EmptyNote("No budgets yet. Add one per spending category, such as Housing or Food.") }
        items(s.budgetStatuses, key = { "b${it.category}" }) { b ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(b.category, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${Money.format(b.spentMinor, cur)} of ${Money.format(b.limitMinor, cur)}" +
                                if (b.overBudget) " • over by ${Money.format(-b.remainingMinor, cur)}" else " • ${Money.format(b.remainingMinor, cur)} left",
                            color = if (b.overBudget) Bad else Muted, fontSize = 12.sp
                        )
                    }
                    s.budgets.firstOrNull { it.category == b.category }?.let { entity -> DeleteButton("${b.category} budget") { vm.deleteBudget(entity) } }
                }
                Progress(b.fraction, "${b.category}: ${(b.fraction * 100).toInt()} percent of budget used", if (b.overBudget) Bad else Accent)
            }
        }

        item { SectionHeader("Transactions") }
        if (s.transactions.isEmpty()) item { EmptyNote("No transactions recorded yet.") }
        items(s.transactions, key = { "t${it.id}" }) { t ->
            val income = t.direction == Direction.INCOME.name
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.category, fontWeight = FontWeight.SemiBold)
                        Text(t.occurredAtEpochMillis.toLocalDate().toString() + (t.note?.let { " • $it" } ?: ""), color = Muted, fontSize = 12.sp)
                        if (t.reserveOverride) Pill("EMERGENCY WITHDRAWAL", Warn)
                    }
                    Text((if (income) "+" else "-") + Money.format(t.amountMinor, t.currency), color = if (income) Good else androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.SemiBold)
                    DeleteButton("this transaction") { vm.deleteTransaction(t) }
                }
            }
        }

        item { SectionHeader("Planning baseline") { IconButton(onClick = { editProfile = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit planning baseline", tint = Muted) } } }
        item {
            Panel {
                Text("Starting capital: ${Money.format(s.profile.startingCapitalMinor, cur)}")
                Text("Protected reserve: ${Money.format(s.profile.protectedReserveMinor, cur)} • ${if (s.profile.reserveLocked) "locked" else "unlocked"}")
                Text("Base currency: $cur. Transactions in other currencies are kept but not counted.", color = Muted, fontSize = 12.sp)
            }
        }
    }

    if (addTx) TransactionDialog(vm) { addTx = false }
    if (newRecurring) RecurringDialog(null, vm) { newRecurring = false }
    editRecurring?.let { r -> RecurringDialog(r, vm) { editRecurring = null } }
    if (addBudget) {
        var category by remember { mutableStateOf("") }
        var limit by remember { mutableStateOf("") }
        FormDialog("Monthly budget", { addBudget = false }, { vm.saveBudget(category, limit) }) {
            Field("Category", category, { category = it }, hint = "Housing")
            Field("Monthly limit ($cur)", limit, { limit = it }, number = true)
            Text("Spending is matched to budgets by category name.", color = Muted, fontSize = 12.sp)
        }
    }
    if (editProfile) {
        var start by remember { mutableStateOf(Money.toInput(s.profile.startingCapitalMinor)) }
        var reserve by remember { mutableStateOf(Money.toInput(s.profile.protectedReserveMinor)) }
        var locked by remember { mutableStateOf(s.profile.reserveLocked) }
        var milestones by remember {
            mutableStateOf(s.profile.milestonesCsv.split(',').mapNotNull { it.trim().toLongOrNull() }.joinToString(", ") { Money.toInput(it) })
        }
        FormDialog("Planning baseline", { editProfile = false }, { vm.saveProfile(start, reserve, locked, milestones) }) {
            Field("Starting capital ($cur)", start, { start = it }, number = true)
            Field("Protected reserve ($cur)", reserve, { reserve = it }, number = true)
            CheckRow("Lock the reserve", locked) { locked = it }
            Field("Income milestones per month", milestones, { milestones = it }, hint = "1200, 1800, 2500")
        }
    }
}

@Composable
fun AddButton(what: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(Icons.Default.Add, contentDescription = "Add $what", tint = Accent) }
}

@Composable
private fun TransactionDialog(vm: NomadViewModel, onDismiss: () -> Unit) {
    var direction by remember { mutableStateOf(Direction.EXPENSE) }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var note by remember { mutableStateOf("") }
    var emergency by remember { mutableStateOf(false) }
    FormDialog("Record a transaction", onDismiss, onSave@{
        val d = parseDate(date) ?: return@onSave "Date must look like 2026-12-07"
        vm.addTransaction(amount, direction, category, d, note, emergency)
    }) {
        RadioGroup(listOf(Direction.EXPENSE, Direction.INCOME), direction, { if (it == Direction.EXPENSE) "Expense" else "Income" }) { direction = it }
        Field("Amount", amount, { amount = it }, number = true)
        Field("Category", category, { category = it }, hint = "Food")
        Field("Date (YYYY-MM-DD)", date, { date = it })
        Field("Note (optional)", note, { note = it })
        if (direction == Direction.EXPENSE) CheckRow("Emergency withdrawal (may use the reserve)", emergency) { emergency = it }
    }
}

@Composable
private fun RecurringDialog(existing: RecurringIncomeEntity?, vm: NomadViewModel, onDismiss: () -> Unit) {
    var label by remember { mutableStateOf(existing?.label ?: "") }
    var amount by remember { mutableStateOf(existing?.let { Money.toInput(it.amountMinor) } ?: "") }
    var active by remember { mutableStateOf(existing?.active ?: true) }
    FormDialog(if (existing == null) "Add recurring income" else "Edit recurring income", onDismiss, {
        vm.saveRecurring(existing?.id ?: 0, label, amount, active)
    }) {
        Field("Label", label, { label = it }, hint = "Freelance retainer")
        Field("Amount per month", amount, { amount = it }, number = true)
        CheckRow("Active", active) { active = it }
    }
}
