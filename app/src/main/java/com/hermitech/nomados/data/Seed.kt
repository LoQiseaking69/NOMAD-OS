package com.hermitech.nomados.data

/**
 * First-run data from docs/PRODUCT_SCOPE.md. Destination cost estimates start
 * empty: the app does not invent prices.
 */
object Seed {
    val profile = PlanningProfileEntity()

    val recurringIncome = listOf(RecurringIncomeEntity(label = "Recurring income", amountMinor = 90_000))

    val destinations = listOf(
        DestinationEntity(city = "Kutaisi", country = "Georgia", note = "Primary low-cost base"),
        DestinationEntity(city = "Tbilisi", country = "Georgia", note = "Services and urban hub"),
        DestinationEntity(city = "Zhengzhou", country = "China", note = "Required China destination"),
        DestinationEntity(city = "Kunming", country = "China", note = "Southwest China option"),
        DestinationEntity(city = "Hue", country = "Vietnam", note = "Lower-cost extended stay"),
        DestinationEntity(city = "Da Nang", country = "Vietnam", note = "Coastal city base"),
        DestinationEntity(city = "Fukuoka", country = "Japan", note = "Primary Japan city option"),
        DestinationEntity(city = "Kumamoto", country = "Japan", note = "Regional alternative")
    )

    val readiness = listOf(
        ReadinessItemEntity(kind = "INSURANCE", title = "Travel medical insurance"),
        ReadinessItemEntity(kind = "HEALTH", title = "Vaccination and prescription record"),
        ReadinessItemEntity(kind = "CONNECTIVITY", title = "eSIM or roaming plan"),
        ReadinessItemEntity(kind = "CONTACT", title = "Emergency contact")
    )

    /** Destinations that must stay in the set (data rules). */
    val requiredCities = setOf("Zhengzhou")
}
