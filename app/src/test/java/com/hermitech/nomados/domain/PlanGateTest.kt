package com.hermitech.nomados.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlanGateTest {
    @Test
    fun snapshotAppliesWhenNothingLandedWhileReading() {
        val gate = PlanGate()
        val ticket = gate.ticket()
        assertEquals("db", gate.applyIfCurrent(ticket) { "db" })
    }

    @Test
    fun staleSnapshotGivesWayToANewerLivePlan() {
        val gate = PlanGate()
        val applied = mutableListOf<String>()
        val ticket = gate.ticket()          // receiver starts reading the database
        gate.apply { applied += "live" }    // the app plans from newer state meanwhile
        assertNull(gate.applyIfCurrent(ticket) { applied += "db" })
        assertEquals(listOf("live"), applied)
    }

    @Test
    fun twoSnapshotsOnlyTheFirstToFinishApplies() {
        val gate = PlanGate()
        val a = gate.ticket()
        val b = gate.ticket()
        assertEquals("a", gate.applyIfCurrent(a) { "a" })
        assertNull(gate.applyIfCurrent(b) { "b" })
    }

    @Test
    fun lockedWorkDoesNotInvalidateATicket() {
        val gate = PlanGate()
        val ticket = gate.ticket()
        gate.locked { }
        assertEquals("db", gate.applyIfCurrent(ticket) { "db" })
    }
}
