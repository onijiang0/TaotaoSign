package com.mangi.taotaosign.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoinBonusCounterTest {
    @Test fun triggersImmediatelyWhenCompletedCountReachesAnyUnclaimedThreshold() {
        val thresholds = listOf(5, 10, 20)
        assertFalse(CoinBonusCounter.shouldTriggerBonusCheck(4, thresholds))
        assertTrue(CoinBonusCounter.shouldTriggerBonusCheck(5, thresholds))
        assertEquals(listOf(10, 20), CoinBonusCounter.remainingAfterCheck(5, thresholds))

        assertFalse(CoinBonusCounter.shouldTriggerBonusCheck(19, listOf(20)))
        assertTrue(CoinBonusCounter.shouldTriggerBonusCheck(20, listOf(20)))
        assertEquals(emptyList<Int>(), CoinBonusCounter.remainingAfterCheck(20, listOf(20)))
    }
}
