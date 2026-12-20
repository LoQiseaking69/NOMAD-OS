package com.hermitech.nomados.data

/**
 * First-run data from docs/PRODUCT_SCOPE.md. Destination cost estimates start
 * empty: the app does not invent prices.
 */
object Seed {
    val profile = PlanningProfileEntity()

    val recurringIncome = emptyList<RecurringIncomeEntity>()

    val destinations = emptyList<DestinationEntity>()

    val readiness = emptyList<ReadinessItemEntity>()

    /** Destinations that must stay in the set (data rules). */
    val requiredCities = setOf("Zhengzhou")
}
