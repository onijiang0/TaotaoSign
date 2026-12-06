package com.mangi.taotaosign.task

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class TaskTurnGateTest {
    @Test fun interleavesTwoCategoriesWithoutEverOverlappingActiveExecution() = runBlocking {
        val activeNow = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val order = mutableListOf<String>()

        TaskTurnGate.runInterleaved {
            assertTrue(TaskTurnGate.isActive())
            val farm = async {
                repeat(3) { i ->
                    TaskTurnGate.withTurn("farm", yieldDelayMs = 20L) {
                        val cur = activeNow.incrementAndGet()
                        maxConcurrent.accumulateAndGet(cur, ::maxOf)
                        synchronized(order) { order += "F$i" }
                        delay(15L)
                        activeNow.decrementAndGet()
                    }
                }
            }
            val coin = async {
                delay(5L)
                repeat(3) { i ->
                    TaskTurnGate.withTurn("coin", yieldDelayMs = 20L) {
                        val cur = activeNow.incrementAndGet()
                        maxConcurrent.accumulateAndGet(cur, ::maxOf)
                        synchronized(order) { order += "C$i" }
                        delay(15L)
                        activeNow.decrementAndGet()
                    }
                }
            }
            listOf(farm, coin).awaitAll()
        }

        assertFalse(TaskTurnGate.isActive())
        assertEquals("At most one task step may run at any instant", 1, maxConcurrent.get())
        assertEquals(listOf("F0", "C0", "F1", "C1", "F2", "C2"), order)
    }

    @Test fun passesThroughWhenInactive() = runBlocking {
        assertFalse(TaskTurnGate.isActive())
        val value = TaskTurnGate.withTurn("farm") { 42 }
        assertEquals(42, value)
    }
}
