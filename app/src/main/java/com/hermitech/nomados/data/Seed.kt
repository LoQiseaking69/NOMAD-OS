package com.hermitech.nomados.data

/**
 * First-run data from docs/PRODUCT_SCOPE.md. Destination cost estimates start
 * empty: the app does not invent prices.
 */
object Seed {
    val profile = PlanningProfileEntity()

    val recurringIncome = emptyList<RecurringIncomeEntity>()

    /**
     * Destinations that must always be in the set (data rule: Zhengzhou stays). They start with no
     * cost estimate: the app never invents prices.
     */
    val requiredDestinations = listOf(DestinationEntity(city = "Zhengzhou", country = "China", note = "Must stay in the destination set"))

    /** First run starts with the required destinations only. */
    val destinations = requiredDestinations

    val readiness = emptyList<ReadinessItemEntity>()

    /** Destinations that must stay in the set (data rules). */
    val requiredCities = requiredDestinations.map { it.city }.toSet()
}
