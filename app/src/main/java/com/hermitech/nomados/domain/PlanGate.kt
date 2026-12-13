package com.hermitech.nomados.domain

/**
 * Orders the two ways reminder alarms get planned: the app's live state, and a fresh read of
 * the database after a reboot, an update or a clock change.
 *
 * A database read takes a [ticket] before it starts. If any plan was applied while it read,
 * [applyIfCurrent] drops its now-older snapshot instead of overwriting the newer alarms.
 * Every apply runs under this object's lock, so two plans never interleave.
 */
class PlanGate {
    private var generation = 0L

    @Synchronized
    fun ticket(): Long = generation

    /** Applies a plan built from current state. */
    @Synchronized
    fun <T> apply(block: () -> T): T {
        generation++
        return block()
    }

    /** Applies a plan built from a snapshot read after [ticket], or returns null if a newer plan landed first. */
    @Synchronized
    fun <T> applyIfCurrent(ticket: Long, block: () -> T): T? {
        if (generation != ticket) return null
        generation++
        return block()
    }

    /** Runs [block] under the same lock without counting as a plan. */
    @Synchronized
    fun <T> locked(block: () -> T): T = block()
}
