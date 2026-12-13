package com.hermitech.nomados.data

import com.hermitech.nomados.domain.CostEstimate
import com.hermitech.nomados.domain.Direction
import com.hermitech.nomados.domain.FxRate
import com.hermitech.nomados.domain.FxTable
import com.hermitech.nomados.domain.LedgerEntry
import com.hermitech.nomados.domain.Stay
import com.hermitech.nomados.domain.StayRule
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

fun Long.toLocalDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

fun LocalDate.toEpochMillis(zone: ZoneId = ZoneId.systemDefault()): Long = atStartOfDay(zone).toInstant().toEpochMilli()

fun TransactionEntity.toLedger(): LedgerEntry = LedgerEntry(
    amountMinor = amountMinor,
    currency = currency,
    direction = if (direction == Direction.INCOME.name) Direction.INCOME else Direction.EXPENSE,
    category = category,
    date = occurredAtEpochMillis.toLocalDate()
)

fun DestinationEntity.cost(): CostEstimate = CostEstimate(accommodationMinor, foodMinor, transportMinor, connectivityMinor, otherMinor)

fun ItineraryLegEntity.toStay(destinations: Map<Long, DestinationEntity>): Stay? {
    val d = destinations[destinationId] ?: return null
    return Stay(d.country, d.city, LocalDate.ofEpochDay(arriveEpochDay), LocalDate.ofEpochDay(departEpochDay))
}

fun SourcedFactEntity.toStayRule(): StayRule? {
    val max = maxStayDays ?: return null
    if (category != "IMMIGRATION" || max <= 0) return null
    return StayRule(country, max, windowDays ?: 0)
}

fun FxRateEntity.toFx(): FxRate = FxRate(currency, basePerUnitMicros, LocalDate.ofEpochDay(asOfEpochDay), sourceNote)

fun List<FxRateEntity>.toFxTable(baseCurrency: String): FxTable = FxTable(baseCurrency, map { it.toFx() })

fun PlanningProfileEntity.milestones(): List<Long> =
    milestonesCsv.split(',').mapNotNull { it.trim().toLongOrNull() }
