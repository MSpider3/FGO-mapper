package io.github.fgomapper.mapper

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ForegroundRecheckGateTest {
    @Test
    fun coalescesUntilCompletedThenEnforcesCooldown() {
        val gate = ForegroundRecheckGate(cooldownMs = 250L)

        assertTrue(gate.request(0L))
        assertFalse(gate.request(10L))
        assertFalse(gate.request(300L))

        gate.completed(300L)
        assertFalse(gate.request(300L))
        assertFalse(gate.request(549L))
        assertTrue(gate.request(550L))
    }

    @Test
    fun resetClearsPendingWithoutClearingCooldown() {
        val gate = ForegroundRecheckGate(cooldownMs = 250L)

        assertTrue(gate.request(100L))
        gate.completed(120L)
        assertTrue(gate.request(400L))
        gate.reset()

        assertTrue(gate.request(410L))
    }
}
