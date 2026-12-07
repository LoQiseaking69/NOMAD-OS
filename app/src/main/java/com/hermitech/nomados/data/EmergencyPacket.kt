package com.hermitech.nomados.data

import com.hermitech.nomados.domain.FinanceSnapshot
import com.hermitech.nomados.domain.Money
import java.time.LocalDate

/** Plain-text summary for sharing with a trusted person or keeping offline. */
object EmergencyPacket {
    fun build(
        today: LocalDate,
        finance: FinanceSnapshot,
        baseCurrency: String,
        readiness: List<ReadinessItemEntity>,
        documents: List<DocumentEntity>,
        legs: List<ItineraryLegEntity>,
        destinations: Map<Long, DestinationEntity>
    ): String = buildString {
        appendLine("NOMAD OS EMERGENCY PACKET")
        appendLine("Prepared $today. Contains only what the owner entered; nothing here is verified by the app.")
        appendLine()
        val contacts = readiness.filter { it.kind == "CONTACT" }
        appendLine("EMERGENCY CONTACTS")
        if (contacts.isEmpty()) appendLine("- none recorded")
        contacts.forEach { appendLine("- ${it.title}${it.provider.prefixed(", ")}${it.phone.prefixed(", phone ")}${it.notes.prefixed(" — ")}") }
        appendLine()
        appendLine("INSURANCE AND HEALTH")
        val cover = readiness.filter { it.kind == "INSURANCE" || it.kind == "HEALTH" }
        if (cover.isEmpty()) appendLine("- none recorded")
        cover.forEach {
            val status = if (it.status == "CONFIRMED") "confirmed, ref ${it.confirmationRef}" else "NOT CONFIRMED"
            appendLine("- ${it.title}${it.provider.prefixed(", ")}${it.reference.prefixed(", policy ")}${it.phone.prefixed(", phone ")} ($status)" +
                (it.expiresEpochDay?.let { d -> ", expires ${LocalDate.ofEpochDay(d)}" } ?: ""))
        }
        appendLine()
        appendLine("CURRENT AND NEXT LOCATION")
        val relevant = legs.filter { it.departEpochDay >= today.toEpochDay() }.sortedBy { it.arriveEpochDay }.take(3)
        if (relevant.isEmpty()) appendLine("- no itinerary recorded")
        relevant.forEach { l ->
            val d = destinations[l.destinationId]
            appendLine("- ${d?.city ?: "Unknown"}, ${d?.country ?: ""}: ${LocalDate.ofEpochDay(l.arriveEpochDay)} to ${LocalDate.ofEpochDay(l.departEpochDay)}" +
                (if (l.bookingStatus == "CONFIRMED") " (booked, ref ${l.confirmationRef})" else " (planned)"))
        }
        appendLine()
        appendLine("DOCUMENTS HELD IN THE ENCRYPTED VAULT")
        val docs = documents.filter { it.inEmergencyPacket }
        if (docs.isEmpty()) appendLine("- none")
        docs.forEach { appendLine("- ${it.title} (${it.kind})" + (it.expiresEpochDay?.let { d -> ", expires ${LocalDate.ofEpochDay(d)}" } ?: "")) }
        appendLine()
        appendLine("FUNDS")
        appendLine("- Protected emergency reserve: ${Money.formatWhole(finance.reserveMinor, baseCurrency)}")
    }

    private fun String.prefixed(prefix: String) = if (isBlank()) "" else prefix + this
}
