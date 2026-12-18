package com.hermitech.nomados.domain.arbitrage

import com.hermitech.nomados.data.ArbitrageOpportunityEntity
import kotlin.math.max
import kotlin.math.min

/** Pure, explainable ranking. Missing provider facts reduce confidence rather than being guessed. */
object ArbitrageDomain {
    fun score(
        priceMinor: Long?,
        estimatedResaleMinor: Long?,
        deliveryDays: Int?,
        ratingMicros: Long?,
        reviewCount: Int?,
        revisions: Int?,
        nowMillis: Long,
        retrievedAtMillis: Long,
        staleAfterMillis: Long
    ): Scores {
        val margin = if (priceMinor != null && estimatedResaleMinor != null && priceMinor > 0) {
            ((estimatedResaleMinor - priceMinor).toDouble() / priceMinor * 100).toInt().coerceIn(-100, 100)
        } else 0
        val marginScore = ((margin + 100) / 2).coerceIn(0, 100)
        val turnaroundScore = deliveryDays?.let { (100 - it * 5).coerceIn(0, 100) } ?: 0
        val qualityScore = if (ratingMicros != null && reviewCount != null) {
            ((ratingMicros / 10_000L).toInt().coerceIn(0, 100) * 7 / 10 + min(reviewCount, 100) * 3 / 10).coerceIn(0, 100)
        } else 0
        val stale = nowMillis - retrievedAtMillis > staleAfterMillis
        val missingFacts = listOf(priceMinor, estimatedResaleMinor, deliveryDays, ratingMicros, reviewCount).count { it == null }
        val riskScore = (missingFacts * 15 + if (stale) 30 else 0 + if (margin < 0) 20 else 0).coerceIn(0, 100)
        val composite = (marginScore * 40 + qualityScore * 30 + turnaroundScore * 20 + (100 - riskScore) * 10) / 100
        return Scores(marginScore, qualityScore, turnaroundScore, riskScore, composite)
    }

    fun withScores(item: ArbitrageOpportunityEntity, nowMillis: Long): ArbitrageOpportunityEntity {
        val s = score(item.priceMinor, item.estimatedResaleMinor, item.deliveryDays, item.ratingMicros,
            item.reviewCount, item.revisions, nowMillis, item.retrievedAtMillis, item.staleAfterMillis)
        return item.copy(marginScore = s.margin, qualityScore = s.quality, turnaroundScore = s.turnaround,
            riskScore = s.risk, compositeScore = s.composite,
            status = if (s.risk >= 60) "NEEDS_REVIEW" else item.status)
    }

    data class Scores(val margin: Int, val quality: Int, val turnaround: Int, val risk: Int, val composite: Int)
}
