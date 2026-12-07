package com.hermitech.nomados.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Warning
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
import com.hermitech.nomados.LegView
import com.hermitech.nomados.NomadViewModel
import com.hermitech.nomados.UiState
import com.hermitech.nomados.data.DestinationEntity
import com.hermitech.nomados.data.Seed
import com.hermitech.nomados.data.cost
import com.hermitech.nomados.domain.BookingStatus
import com.hermitech.nomados.domain.Money
import java.time.LocalDate

@Composable
fun TravelScreen(s: UiState, vm: NomadViewModel) {
    val cur = s.profile.baseCurrency
    var editDest by remember { mutableStateOf<DestinationEntity?>(null) }
    var newDest by remember { mutableStateOf(false) }
    var editLeg by remember { mutableStateOf<LegView?>(null) }
    var newLeg by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenTitle("TRAVEL", "Destinations and itinerary", "Georgia, China, Vietnam and Japan. Thailand is excluded.") }
        error?.let { e -> item { Text(e, color = Bad) } }

        item { SectionHeader("Itinerary") { AddButton("stay") { newLeg = true } } }
        if (s.itineraryIssues.isNotEmpty()) items(s.itineraryIssues.size) { i ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = "Problem", tint = Warn)
                Text(" " + s.itineraryIssues[i].message, color = Warn, fontSize = 13.sp)
            }
        }
        if (s.legs.isEmpty()) item { EmptyNote("No stays planned. Add one to see costs, stay limits and tax days.") }
        items(s.legs, key = { "l${it.leg.id}" }) { lv ->
            val booked = lv.leg.bookingStatus == BookingStatus.CONFIRMED.name
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${lv.destination?.city ?: "Removed destination"}, ${lv.destination?.country ?: ""}", fontWeight = FontWeight.SemiBold)
                        lv.stay?.let { Text("${it.arrive} to ${it.depart} • ${it.nights} nights", color = Muted, fontSize = 12.sp) }
                        if (lv.leg.transportMode.isNotBlank()) Text("Arriving by ${lv.leg.transportMode}", color = Muted, fontSize = 12.sp)
                        Text(
                            lv.estimatedCostMinor?.let { "Estimated ${Money.formatWhole(it, cur)}" } ?: "No cost estimate for this destination",
                            color = Muted, fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = { editLeg = lv }) { Icon(Icons.Default.Edit, contentDescription = "Edit stay", tint = Muted) }
                    DeleteButton("this stay") { vm.deleteLeg(lv.leg) }
                }
                Pill(if (booked) "BOOKED • REF ${lv.leg.confirmationRef}" else "PLANNED, NOT BOOKED", if (booked) Good else Warn)
            }
        }
        if (s.legs.isNotEmpty()) item {
            Panel {
                Label("Upcoming stays • estimate")
                Text(Money.formatWhole(s.itineraryCostMinor, cur), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (s.itineraryCostComplete) "From your monthly estimates, prorated by nights. Not actual spending."
                    else "Some destinations have no estimate, so this total is incomplete.",
                    color = if (s.itineraryCostComplete) Muted else Warn, fontSize = 12.sp
                )
            }
        }

        item { SectionHeader("Destinations") { AddButton("destination") { newDest = true } } }
        items(s.destinations, key = { "d${it.id}" }) { d ->
            val c = d.cost()
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(d.city, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text(d.country, color = Accent, fontSize = 12.sp)
                        if (d.note.isNotBlank()) Text(d.note, color = Muted, fontSize = 12.sp)
                        Text(
                            if (c.isSet) "Estimate ${Money.formatWhole(c.totalMonthlyMinor, d.costCurrency)}/month" +
                                (if (d.costSourceNote.isNotBlank()) " • ${d.costSourceNote}" else "")
                            else "No cost estimate yet",
                            color = Muted, fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = { editDest = d }) { Icon(Icons.Default.Edit, contentDescription = "Edit ${d.city}", tint = Muted) }
                    if (d.city !in Seed.requiredCities) DeleteButton(d.city) { error = vm.deleteDestination(d) }
                }
            }
        }
    }

    if (newDest) DestinationDialog(DestinationEntity(city = "", country = ""), vm) { newDest = false }
    editDest?.let { d -> DestinationDialog(d, vm) { editDest = null } }
    if (newLeg) LegDialog(null, s, vm) { newLeg = false }
    editLeg?.let { lv -> LegDialog(lv, s, vm) { editLeg = null } }
}

@Composable
private fun DestinationDialog(d: DestinationEntity, vm: NomadViewModel, onDismiss: () -> Unit) {
    var city by remember { mutableStateOf(d.city) }
    var country by remember { mutableStateOf(d.country) }
    var note by remember { mutableStateOf(d.note) }
    fun startText(v: Long) = if (v == 0L) "" else Money.toInput(v)
    var housing by remember { mutableStateOf(startText(d.accommodationMinor)) }
    var food by remember { mutableStateOf(startText(d.foodMinor)) }
    var transport by remember { mutableStateOf(startText(d.transportMinor)) }
    var connectivity by remember { mutableStateOf(startText(d.connectivityMinor)) }
    var other by remember { mutableStateOf(startText(d.otherMinor)) }
    var source by remember { mutableStateOf(d.costSourceNote) }
    FormDialog(if (d.id == 0L) "Add destination" else "Edit ${d.city}", onDismiss, onSave@{
        fun amt(t: String): Long? = if (t.isBlank()) 0L else Money.parseToMinor(t)
        val values = listOf(housing, food, transport, connectivity, other).map { amt(it) ?: return@onSave "Cost fields must be amounts" }
        val changed = values != listOf(d.accommodationMinor, d.foodMinor, d.transportMinor, d.connectivityMinor, d.otherMinor)
        vm.saveDestination(
            d.copy(
                city = city, country = country, note = note.trim(),
                accommodationMinor = values[0], foodMinor = values[1], transportMinor = values[2],
                connectivityMinor = values[3], otherMinor = values[4], costSourceNote = source.trim(),
                costUpdatedAtMillis = if (changed) System.currentTimeMillis() else d.costUpdatedAtMillis
            )
        )
    }) {
        Field("City", city, { city = it })
        Field("Country", country, { country = it })
        Field("Note", note, { note = it })
        Label("Monthly cost estimate (your own figures)")
        Field("Accommodation", housing, { housing = it }, number = true)
        Field("Food", food, { food = it }, number = true)
        Field("Local transport", transport, { transport = it }, number = true)
        Field("Connectivity", connectivity, { connectivity = it }, number = true)
        Field("Other", other, { other = it }, number = true)
        Field("Where the figures came from", source, { source = it }, hint = "e.g. listing site, Dec 2026")
    }
}

@Composable
private fun LegDialog(existing: LegView?, s: UiState, vm: NomadViewModel, onDismiss: () -> Unit) {
    val leg = existing?.leg
    var destId by remember { mutableStateOf(leg?.destinationId ?: s.destinations.firstOrNull()?.id ?: 0L) }
    var arrive by remember { mutableStateOf(leg?.let { LocalDate.ofEpochDay(it.arriveEpochDay).toString() } ?: "") }
    var depart by remember { mutableStateOf(leg?.let { LocalDate.ofEpochDay(it.departEpochDay).toString() } ?: "") }
    var mode by remember { mutableStateOf(leg?.transportMode ?: "") }
    var confirmed by remember { mutableStateOf(leg?.bookingStatus == BookingStatus.CONFIRMED.name) }
    var ref by remember { mutableStateOf(leg?.confirmationRef ?: "") }
    var note by remember { mutableStateOf(leg?.note ?: "") }
    FormDialog(if (existing == null) "Add a stay" else "Edit stay", onDismiss, onSave@{
        val a = parseDate(arrive) ?: return@onSave "Arrival must look like 2027-01-15"
        val d = parseDate(depart) ?: return@onSave "Departure must look like 2027-02-15"
        vm.saveLeg(leg?.id ?: 0, destId, a, d, mode, if (confirmed) BookingStatus.CONFIRMED else BookingStatus.PLANNED, ref, note)
    }) {
        Label("Destination")
        RadioGroup(s.destinations.map { it.id }, destId, { id -> s.destinations.first { it.id == id }.let { "${it.city}, ${it.country}" } }) { destId = it }
        Field("Arrive (YYYY-MM-DD)", arrive, { arrive = it })
        Field("Depart (YYYY-MM-DD)", depart, { depart = it })
        Field("Transport", mode, { mode = it }, hint = "Flight, train, bus")
        CheckRow("Booked", confirmed) { confirmed = it }
        if (confirmed) Field("Confirmation reference (required)", ref, { ref = it })
        Field("Note", note, { note = it })
    }
}
