package com.mangi.taotaosign.task

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoinBonusEligibilityTest {
    private fun eligible(status: String, progress: String, complete: Boolean, count: Int, threshold: Int): Boolean {
        val type = try {
            Class.forName("com.mangi.taotaosign.task.CoinBonusEligibility")
        } catch (e: ClassNotFoundException) {
            throw AssertionError("Cumulative reward eligibility is not implemented", e)
        }
        val method = type.getDeclaredMethod("canClaim", String::class.java, String::class.java,
            Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        return method.invoke(null, status, progress, complete, count, threshold) as Boolean
    }

    @Test fun lockedThirdTierIsNotClaimableAtTenOfTwenty() {
        assertFalse(eligible("ACCEPTED", "ACCEPTED", false, 10, 20))
    }

    @Test fun completedTierAtThresholdIsClaimable() {
        assertTrue(eligible("CURRENT_COMPLETE", "CURRENT_COMPLETE", true, 20, 20))
    }

    @Test fun insufficientOrUnknownProgressIsNotClaimableEvenWhenStatusSaysComplete() {
        assertFalse(eligible("AWARDING", "CURRENT_COMPLETE", true, 10, 20))
        assertFalse(eligible("AWARDING", "CURRENT_COMPLETE", true, 20, 0))
    }
}
