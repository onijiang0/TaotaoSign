package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class RequestFailureCircuitTest {
    @Test fun reachingThresholdBlocksFurtherRequestsUntilNewRun() {
        val type = Class.forName("com.mangi.taotaosign.hook.RequestFailureCircuit")
        val circuit = type.getDeclaredConstructor().newInstance()
        val allow = type.getMethod("allow")
        val failed = type.getMethod("failure", Int::class.javaPrimitiveType)
        val success = type.getMethod("success")
        val reset = type.getMethod("reset")
        assertEquals(true, allow.invoke(circuit))
        repeat(2) { failed.invoke(circuit, 3) }
        assertEquals(true, allow.invoke(circuit))
        failed.invoke(circuit, 3)
        assertEquals(false, allow.invoke(circuit))
        success.invoke(circuit) // late successful in-flight request must not reopen the circuit
        assertEquals(false, allow.invoke(circuit))
        reset.invoke(circuit)
        assertEquals(true, allow.invoke(circuit))
    }

    @Test fun successBeforeThresholdResetsConsecutiveFailureCount() {
        val type = Class.forName("com.mangi.taotaosign.hook.RequestFailureCircuit")
        val circuit = type.getDeclaredConstructor().newInstance()
        val failure = type.getMethod("failure", Int::class.javaPrimitiveType)
        val success = type.getMethod("success")
        val allow = type.getMethod("allow")
        failure.invoke(circuit, 2)
        success.invoke(circuit)
        failure.invoke(circuit, 2)
        assertEquals(true, allow.invoke(circuit))
        failure.invoke(circuit, 2)
        assertEquals(false, allow.invoke(circuit))
    }

    @Test fun threeUnsentNetworkFailuresPauseRoundUntilResetOrSuccessBeforeLimit() {
        val circuit = RequestFailureCircuit()
        assertTrue(circuit.allow())
        assertFalse(circuit.isNetworkPaused())

        assertEquals(1, circuit.unsentNetworkFailure(3))
        assertEquals(2, circuit.unsentNetworkFailure(3))
        assertTrue(circuit.allow())
        assertFalse(circuit.isNetworkPaused())

        // Success before hitting 3 resets the consecutive counter
        circuit.success()
        assertEquals(1, circuit.unsentNetworkFailure(3))
        assertEquals(2, circuit.unsentNetworkFailure(3))
        assertTrue(circuit.allow())

        // 3rd consecutive unsent network error pauses the round
        assertEquals(3, circuit.unsentNetworkFailure(3))
        assertFalse(circuit.allow())
        assertTrue(circuit.isNetworkPaused())

        circuit.reset()
        assertTrue(circuit.allow())
        assertFalse(circuit.isNetworkPaused())
    }
}
