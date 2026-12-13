package com.hermitech.nomados.data

import com.hermitech.nomados.domain.ComplianceEngine
import com.hermitech.nomados.domain.Reminder
import com.hermitech.nomados.domain.ReminderEngine
import com.hermitech.nomados.domain.ReminderSource
import com.hermitech.nomados.domain.StayAssessment
import java.time.LocalDate

/**
 * Builds every reminder from stored records. Shared by the screen state and by the
 * receivers that re-register notifications after a reboot, an app update or a time-zone
 * change, so both always agree.
 */
object ReminderPlanner {
    fun assessments(
        legs: List<ItineraryLegEntity>,
        destinations: List<DestinationEntity>,
        facts: List<SourcedFactEntity>
    ): List<StayAssessment> {
        val byId = destinations.associateBy { it.id }
        return ComplianceEngine.assess(legs.mapNotNull { it.toStay(byId) }, facts.mapNotNull { it.toStayRule() })
    }

    fun build(
        assessments: List<StayAssessment>,
        facts: List<SourcedFactEntity>,
        documents: List<DocumentEntity>,
        readiness: List<ReadinessItemEntity>,
        userReminders: List<ReminderEntity>,
        today: LocalDate
    ): List<Reminder> = buildList {
        addAll(ReminderEngine.fromStays(assessments))
        documents.forEach { d -> d.expiresEpochDay?.let { add(ReminderEngine.fromExpiry(d.title, LocalDate.ofEpochDay(it), ReminderSource.DOCUMENT)) } }
        readiness.forEach { r -> r.expiresEpochDay?.let { add(ReminderEngine.fromExpiry(r.title, LocalDate.ofEpochDay(it), ReminderSource.READINESS)) } }
        facts.forEach { f ->
            f.expiresEpochDay?.let { add(ReminderEngine.fromExpiry("${f.country}: ${f.title}", LocalDate.ofEpochDay(it), ReminderSource.FACT)) }
            if (ComplianceEngine.needsReverify(f.retrievedAtMillis.toLocalDate(), today)) {
                add(Reminder("Re-verify ${f.country}: ${f.title}", today, ReminderSource.FACT))
            }
        }
        userReminders.filter { !it.done }.forEach { add(Reminder(it.title, LocalDate.ofEpochDay(it.dueEpochDay), ReminderSource.USER)) }
    }
}
