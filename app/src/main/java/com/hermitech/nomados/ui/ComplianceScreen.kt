package com.hermitech.nomados.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.hermitech.nomados.data.SourcedFactEntity
import com.hermitech.nomados.data.toEpochMillis
import com.hermitech.nomados.data.toLocalDate
import com.hermitech.nomados.domain.ComplianceEngine
import com.hermitech.nomados.domain.Verification
import com.hermitech.nomados.domain.WorkPermission
import java.time.LocalDate

@Composable
fun ComplianceScreen(s: UiState, vm: NomadViewModel) {
    var editFact by remember { mutableStateOf<SourcedFactEntity?>(null) }
    var newFact by remember { mutableStateOf<String?>(null) }
    var newReminder by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            ScreenTitle("COMPLY", "Immigration and tax", "Every rule here comes from a source you record. The app never assumes permission to work.")
        }

        item { SectionHeader("Stay limits on your itinerary") }
        if (s.assessments.isEmpty()) item {
            EmptyNote("Add an immigration rule with a maximum stay below and the app will check your planned stays against it.")
        }
        items(s.assessments.size) { i ->
            val a = s.assessments[i]
            Panel {
                Text("${a.country}: ${a.city}", fontWeight = FontWeight.SemiBold)
                Text("${a.arrive} to ${a.depart} • ${a.daysUsed} of ${a.limitDays} days used", color = Muted, fontSize = 12.sp)
                Text("Last allowed day under this rule: ${a.lastAllowedDay}", fontSize = 13.sp)
                Pill(if (a.overstay) "EXCEEDS LIMIT" else "WITHIN LIMIT", if (a.overstay) Bad else Good)
            }
        }

        item { SectionHeader("Immigration rules") { AddButton("immigration rule") { newFact = "IMMIGRATION" } } }
        val immigration = s.facts.filter { it.category == "IMMIGRATION" }
        if (immigration.isEmpty()) item { EmptyNote("None recorded. Add visa or entry rules from official sources, with the link.") }
        items(immigration, key = { "f${it.id}" }) { f -> FactCard(f, s.today, { editFact = f }) { vm.deleteFact(f) } }

        item { SectionHeader("Tax residency days in ${s.today.year}") }
        item {
            Panel {
                if (s.taxDays.isEmpty()) EmptyNote("No stays this year.")
                s.taxDays.forEach { (country, days) ->
                    Row {
                        Text(country, modifier = Modifier.weight(1f))
                        Text("$days days", fontWeight = FontWeight.SemiBold, color = if (days >= 183) Warn else androidx.compose.ui.graphics.Color.White)
                    }
                }
                Text(
                    "Day counts from your itinerary, arrival and departure days included. This is a count, not a residency determination: " +
                        "each country uses its own tests. Record the rules below.",
                    color = Muted, fontSize = 12.sp
                )
            }
        }
        item { SectionHeader("Tax rules") { AddButton("tax rule") { newFact = "TAX" } } }
        val tax = s.facts.filter { it.category == "TAX" }
        if (tax.isEmpty()) item { EmptyNote("None recorded.") }
        items(tax, key = { "f${it.id}" }) { f -> FactCard(f, s.today, { editFact = f }) { vm.deleteFact(f) } }

        item { SectionHeader("Your reminders") { AddButton("reminder") { newReminder = true } } }
        val open = s.userReminders.filter { !it.done }
        if (open.isEmpty()) item { EmptyNote("No reminders. Stay limits and expiry dates are added automatically.") }
        items(open, key = { "m${it.id}" }) { r ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.title, fontWeight = FontWeight.SemiBold)
                        Text("Due ${LocalDate.ofEpochDay(r.dueEpochDay)}", color = Muted, fontSize = 12.sp)
                    }
                    IconButton(onClick = { vm.completeReminder(r) }) { Icon(Icons.Default.CheckCircle, contentDescription = "Mark ${r.title} done", tint = Good) }
                    DeleteButton(r.title) { vm.deleteReminder(r) }
                }
            }
        }
    }

    newFact?.let { cat -> FactDialog(null, cat, vm) { newFact = null } }
    editFact?.let { f -> FactDialog(f, f.category, vm) { editFact = null } }
    if (newReminder) {
        var title by remember { mutableStateOf("") }
        var due by remember { mutableStateOf("") }
        FormDialog("Add a reminder", { newReminder = false }, onSave@{
            val d = parseDate(due) ?: return@onSave "Date must look like 2027-01-15"
            vm.addReminder(title, d)
        }) {
            Field("Title", title, { title = it }, hint = "Apply for visa extension")
            Field("Due (YYYY-MM-DD)", due, { due = it })
        }
    }
}

@Composable
private fun FactCard(f: SourcedFactEntity, today: LocalDate, onEdit: () -> Unit, onDelete: () -> Unit) {
    val retrieved = f.retrievedAtMillis.toLocalDate()
    val stale = ComplianceEngine.needsReverify(retrieved, today)
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${f.country}: ${f.title}", fontWeight = FontWeight.SemiBold)
                if (f.detail.isNotBlank()) Text(f.detail, fontSize = 13.sp)
            }
            IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, contentDescription = "Edit ${f.title}", tint = Muted) }
            DeleteButton(f.title, onDelete)
        }
        if (f.maxStayDays != null) {
            Text(
                "Max stay ${f.maxStayDays} days " + if ((f.windowDays ?: 0) > 0) "in any ${f.windowDays} days" else "per entry",
                fontSize = 13.sp
            )
        }
        if (f.category == "IMMIGRATION") {
            Text(
                when (WorkPermission.valueOf(f.workPermission)) {
                    WorkPermission.UNKNOWN -> "Work permission: not established. Do not assume you may work."
                    WorkPermission.NOT_PERMITTED -> "Work permission: not permitted under this status."
                    WorkPermission.PERMITTED -> "Work permission: permitted, per the source below."
                },
                color = if (f.workPermission == WorkPermission.PERMITTED.name) Good else Warn, fontSize = 12.sp
            )
        }
        Text("Source: ${f.sourceUrl}", color = Muted, fontSize = 11.sp)
        Text(
            "Jurisdiction ${f.jurisdiction} • retrieved $retrieved" +
                (f.effectiveEpochDay?.let { " • effective ${LocalDate.ofEpochDay(it)}" } ?: "") +
                (f.expiresEpochDay?.let { " • expires ${LocalDate.ofEpochDay(it)}" } ?: ""),
            color = Muted, fontSize = 11.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill(f.verification, if (f.verification == Verification.VERIFIED.name) Good else Warn)
            if (stale) Pill("RE-VERIFY", Bad)
        }
    }
}

@Composable
private fun FactDialog(existing: SourcedFactEntity?, category: String, vm: NomadViewModel, onDismiss: () -> Unit) {
    var country by remember { mutableStateOf(existing?.country ?: "") }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var detail by remember { mutableStateOf(existing?.detail ?: "") }
    var maxStay by remember { mutableStateOf(existing?.maxStayDays?.toString() ?: "") }
    var window by remember { mutableStateOf(existing?.windowDays?.toString() ?: "") }
    var work by remember { mutableStateOf(existing?.workPermission?.let { WorkPermission.valueOf(it) } ?: WorkPermission.UNKNOWN) }
    var url by remember { mutableStateOf(existing?.sourceUrl ?: "https://") }
    var jurisdiction by remember { mutableStateOf(existing?.jurisdiction ?: "") }
    var retrieved by remember { mutableStateOf((existing?.retrievedAtMillis?.toLocalDate() ?: LocalDate.now()).toString()) }
    var effective by remember { mutableStateOf(existing?.effectiveEpochDay?.let { LocalDate.ofEpochDay(it).toString() } ?: "") }
    var expires by remember { mutableStateOf(existing?.expiresEpochDay?.let { LocalDate.ofEpochDay(it).toString() } ?: "") }
    var verification by remember { mutableStateOf(existing?.verification?.let { Verification.valueOf(it) } ?: Verification.UNVERIFIED) }
    val immigration = category == "IMMIGRATION"

    FormDialog(if (existing == null) (if (immigration) "Add immigration rule" else "Add tax rule") else "Edit rule", onDismiss, onSave@{
        val r = parseDate(retrieved) ?: return@onSave "Retrieved date must look like 2026-12-07"
        val eff = if (effective.isBlank()) null else parseDate(effective) ?: return@onSave "Effective date must look like 2027-01-01"
        val exp = if (expires.isBlank()) null else parseDate(expires) ?: return@onSave "Expiry date must look like 2027-06-30"
        val max = if (maxStay.isBlank()) null else maxStay.trim().toIntOrNull() ?: return@onSave "Max stay must be a number of days"
        val win = if (window.isBlank()) null else window.trim().toIntOrNull() ?: return@onSave "Window must be a number of days"
        vm.saveFact(
            SourcedFactEntity(
                id = existing?.id ?: 0, category = category, country = country.trim(), title = title.trim(),
                detail = detail.trim(), maxStayDays = max, windowDays = win, workPermission = work.name,
                sourceUrl = url, jurisdiction = jurisdiction, retrievedAtMillis = r.toEpochMillis(),
                effectiveEpochDay = eff?.toEpochDay(), expiresEpochDay = exp?.toEpochDay(), verification = verification.name
            )
        )
    }) {
        Field("Country", country, { country = it })
        Field("Title", title, { title = it }, hint = if (immigration) "Visa-free entry" else "Residency test")
        Field("Details", detail, { detail = it })
        if (immigration) {
            Field("Max stay in days (optional)", maxStay, { maxStay = it }, number = true)
            Field("Rolling window in days (blank = per entry)", window, { window = it }, number = true)
            Label("Work permission, as the source states it")
            RadioGroup(WorkPermission.entries.toList(), work, {
                when (it) {
                    WorkPermission.UNKNOWN -> "Not stated / unknown"
                    WorkPermission.NOT_PERMITTED -> "Not permitted"
                    WorkPermission.PERMITTED -> "Permitted"
                }
            }) { work = it }
        }
        Field("Source URL (https)", url, { url = it })
        Field("Jurisdiction", jurisdiction, { jurisdiction = it }, hint = "e.g. Japan, national")
        Field("Retrieved on (YYYY-MM-DD)", retrieved, { retrieved = it })
        Field("Effective from (optional)", effective, { effective = it })
        Field("Expires or review by (optional)", expires, { expires = it })
        Label("Verification")
        RadioGroup(Verification.entries.toList(), verification, { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } }) { verification = it }
    }
}
