package com.hermitech.nomados.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hermitech.nomados.UiState
import com.hermitech.nomados.domain.BurnBasis
import com.hermitech.nomados.domain.Money
import java.time.LocalDate
import java.util.Locale

@Composable
fun CommandScreen(s: UiState, onRecordIncome: () -> Unit) {
    val f = s.finance
    val cur = s.profile.baseCurrency
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { ScreenTitle("NOMAD OS", "Command center", "International lifestyle operations") }
        if (f != null) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard("Spendable", Money.formatWhole(f.spendableMinor, cur), Modifier.weight(1f),
                        caption = "Balance minus reserve", valueColor = if (f.spendableMinor < 0) Bad else androidx.compose.ui.graphics.Color.White)
                    MetricCard("Monthly income", Money.formatWhole(s.recurringTotalMinor, cur), Modifier.weight(1f), caption = "Active recurring")
                }
            }
            item {
                Panel {
                    Label("Protected reserve")
                    Text(Money.formatWhole(f.reserveMinor, cur), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    if (f.reserveIntact) {
                        Pill(if (s.profile.reserveLocked) "LOCKED • INTACT" else "UNLOCKED • INTACT", Good)
                    } else {
                        Pill("BREACHED BY ${Money.formatWhole(f.reserveMinor - f.balanceMinor, cur)}", Bad)
                    }
                    Text("Kept separate from spendable money. Expenses that would dip into it are blocked unless marked as an emergency withdrawal.", color = Muted, fontSize = 12.sp)
                }
            }
            item {
                Panel {
                    Label("Runway • forecast")
                    val runway = f.runwayMonths
                    Text(
                        when {
                            f.burnBasis == BurnBasis.NONE -> "No spending data yet"
                            runway == null -> "Income covers spending"
                            else -> String.format(Locale.US, "%.1f months", runway)
                        },
                        fontSize = 24.sp, fontWeight = FontWeight.Bold,
                        color = if (runway != null && runway < 3) Warn else androidx.compose.ui.graphics.Color.White
                    )
                    Text(
                        when (f.burnBasis) {
                            BurnBasis.PLANNED_ESTIMATE -> "Based on your cost estimate for your current or next stay: ${Money.formatWhole(f.monthlyBurnMinor, cur)}/month."
                            BurnBasis.HISTORY -> "Based on average spending over recent months: ${Money.formatWhole(f.monthlyBurnMinor, cur)}/month."
                            BurnBasis.NONE -> "Record expenses, or add a cost estimate to a destination in your itinerary."
                        },
                        color = Muted, fontSize = 12.sp
                    )
                    if (f.convertedForeignCount > 0) Text("${f.convertedForeignCount} other-currency transaction(s) counted at exchange rates you recorded.", color = Muted, fontSize = 12.sp)
                    if (f.excludedForeignCount > 0) Text("${f.excludedForeignCount} transaction(s) in other currencies are not counted: record an exchange rate in Finance.", color = Warn, fontSize = 12.sp)
                    val stale = s.fx.rates.count { com.hermitech.nomados.domain.Fx.isStale(it, s.today) }
                    if (stale > 0) Text("$stale exchange rate(s) are over ${com.hermitech.nomados.domain.Fx.STALE_AFTER_DAYS} days old.", color = Warn, fontSize = 12.sp)
                }
            }
            if (s.monthlyFlows.any { it.incomeMinor > 0 || it.expenseMinor > 0 }) item {
                Panel {
                    Label("Cash flow • last 6 months")
                    val net = s.monthlyFlows.last().netMinor
                    Text(
                        (if (net >= 0) "+" else "") + Money.formatWhole(net, cur) + " net this month",
                        fontWeight = FontWeight.SemiBold, color = if (net >= 0) Good else Warn
                    )
                    CashFlowChart(s.monthlyFlows, cur)
                }
            }
        }
        if (s.pendingRecurringCount > 0) {
            item {
                Panel {
                    Text("Recurring income for this month isn't recorded yet.", fontWeight = FontWeight.SemiBold)
                    Text("Record it once the money has actually arrived.", color = Muted, fontSize = 12.sp)
                    Button(onClick = onRecordIncome) { Text("Record this month's income") }
                }
            }
        }
        item { SectionHeader("Deadlines") }
        if (s.overdue.isEmpty() && s.upcoming.isEmpty()) item { EmptyNote("Nothing due. Stay limits, expiries and your reminders show here.") }
        items(s.overdue.size.coerceAtMost(5)) { i -> ReminderRow(s.overdue[i].title, s.overdue[i].due, s.today, overdue = true) }
        items(s.upcoming.size.coerceAtMost(6)) { i -> ReminderRow(s.upcoming[i].title, s.upcoming[i].due, s.today, overdue = false) }
        item { SectionHeader("Income milestones") }
        items(s.milestones.size) { i ->
            val m = s.milestones[i]
            Panel {
                Row {
                    Text(Money.formatWhole(m.targetMinor, cur) + "/month", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (m.reached) Pill("REACHED", Good) else Text("${(m.fraction * 100).toInt()}%", color = Muted)
                }
                Progress(m.fraction, "${(m.fraction * 100).toInt()} percent of ${Money.formatWhole(m.targetMinor, cur)} per month")
            }
        }
        val next = s.legs.filter { it.stay != null && !it.stay.depart.isBefore(s.today) }.minByOrNull { it.leg.arriveEpochDay }
        item { SectionHeader("Current or next stay") }
        item {
            val stay = next?.stay
            if (next == null || stay == null) {
                EmptyNote("No upcoming stays. Add one in Travel.")
            } else {
                val booked = next.leg.bookingStatus == "CONFIRMED"
                Panel {
                    Text("${stay.city}, ${stay.country}", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text("${stay.arrive} to ${stay.depart} • ${stay.daysPresent} days", color = Muted, fontSize = 13.sp)
                    Pill(if (booked) "BOOKED" else "PLANNED, NOT BOOKED", if (booked) Good else Warn)
                }
            }
        }
        item {
            Text(
                "Offline • local data only • immigration, tax and price facts are only as current as the sources you record",
                color = Muted, fontSize = 11.sp
            )
        }
    }
}

@Composable
fun ReminderRow(title: String, due: LocalDate, today: LocalDate, overdue: Boolean) {
    val days = due.toEpochDay() - today.toEpochDay()
    Panel {
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(
            when {
                overdue -> "Was due $due"
                days == 0L -> "Due today"
                days == 1L -> "Due tomorrow"
                else -> "Due $due, in $days days"
            },
            color = if (overdue) Bad else if (days <= 7) Warn else Muted, fontSize = 12.sp
        )
    }
}
