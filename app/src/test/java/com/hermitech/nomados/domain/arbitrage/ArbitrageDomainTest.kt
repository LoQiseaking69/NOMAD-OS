package com.hermitech.nomados.domain.arbitrage

import org.junit.Assert.assertTrue
import org.junit.Test

class ArbitrageDomainTest {
    @Test fun missing_provider_facts_raise_risk_instead_of_being_guessed() {
        val score = ArbitrageDomain.score(null, 100_00, null, null, null, null, 1000, 1000, 10_000)
        assertTrue(score.risk >= 60)
        assertTrue(score.quality == 0)
    }

    @Test fun positive_margin_fast_delivery_and_reviews_rank_well() {
        val score = ArbitrageDomain.score(100_00, 180_00, 2, 4_800_000, 250, 2, 1000, 1000, 10_000)
        assertTrue(score.margin > 50)
        assertTrue(score.quality > 50)
        assertTrue(score.composite > 50)
    }
}
