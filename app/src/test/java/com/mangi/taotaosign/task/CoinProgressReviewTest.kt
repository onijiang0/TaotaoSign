package com.mangi.taotaosign.task

import org.junit.Assert.assertEquals
import org.junit.Test

class CoinProgressReviewTest {
    private fun review(response: String, before: Int?): String {
        return CoinProgressReview.classify(response, "42", before).toString()
    }

    private fun response(id: String = "42", times: Int = 2, extra: String = "") =
        """{"ret":["SUCCESS::ok"],"data":{"model":{"taskParams":{"deliveryId":"$id"},"progress":{"times":$times$extra}}}}"""

    @Test fun progressIncreaseConfirmsServerProgress() {
        assertEquals("ADVANCED", review(response(times = 2), 1))
    }

    @Test fun unchangedOrMissingBaselineIsNotConfirmed() {
        assertEquals("UNCONFIRMED", review(response(times = 1), 1))
        assertEquals("UNCONFIRMED", review(response(times = 2), null))
    }

    @Test fun taskIdentityAndGatewayStatusMustMatch() {
        assertEquals("UNCONFIRMED", review(response(id = "43"), 1))
        assertEquals("UNCONFIRMED", review(response().replace("SUCCESS::ok", "FAIL::denied"), 1))
        assertEquals("UNCONFIRMED", review("not-json", 1))
    }

    @Test fun explicitLimitConfirmsCompletion() {
        assertEquals("COMPLETE", review(response(times = 2, extra = ",\"reachLimit\":true"), 1))
    }

    @Test fun completeFlagAndCurrentCompleteStatusConfirmCompletion() {
        val boolComplete = """{"ret":["SUCCESS::ok"],"data":{"model":{"complete":true,"taskParams":{"deliveryId":"42"},"progress":{"times":1}}}}"""
        val strComplete = """{"ret":["SUCCESS::ok"],"data":{"model":{"complete":"true","taskParams":{"deliveryId":"42"},"progress":{"times":1}}}}"""
        val statusComplete = response(times = 1, extra = ""","status":"CURRENT_COMPLETE"""")
        assertEquals("COMPLETE", review(boolComplete, 0))
        assertEquals("COMPLETE", review(strComplete, 0))
        assertEquals("COMPLETE", review(statusComplete, 0))
    }

    @Test fun multiRoundCurrentCompleteWithRemainingRoundsReturnsAdvanced() {
        val midRound = """{"ret":["SUCCESS::ok"],"data":{"errorCode":"success","model":{"complete":"true","taskParams":{"deliveryId":"79084"},"progress":{"times":"1","maxTimes":"10","needTimes":"9","reachLimit":"false","status":"CURRENT_COMPLETE"}}}}"""
        assertEquals("ADVANCED", CoinProgressReview.classify(midRound, "79084", before = 0).toString())

        val finalRound = """{"ret":["SUCCESS::ok"],"data":{"errorCode":"success","model":{"complete":"true","taskParams":{"deliveryId":"79084"},"progress":{"times":"10","maxTimes":"10","needTimes":"0","reachLimit":"true","status":"COMPLETE"}}}}"""
        assertEquals("COMPLETE", CoinProgressReview.classify(finalRound, "79084", before = 9).toString())
    }

    @Test fun finalRoundListRemovalConfirmsCompletionOnlyWhenSceneListIsValid() {
        val listWithout42 = """{"ret":["SUCCESS::ok"],"data":{"model":[{"taskParams":{"deliveryId":"99"},"progress":{"times":0}}]}}"""
        val emptyList = """{"ret":["SUCCESS::ok"],"data":{"model":[]}}"""
        val singleWrongObj = response(id = "43", times = 1)
        val failedList = listWithout42.replace("SUCCESS::ok", "FAIL::denied")

        assertEquals("COMPLETE", CoinProgressReview.classifyWithListRemoval(listWithout42, "42", before = 0, maxTimes = 1).toString())
        assertEquals("COMPLETE", CoinProgressReview.classifyWithListRemoval(listWithout42, "42", before = 2, maxTimes = 3).toString())

        assertEquals("UNCONFIRMED", CoinProgressReview.classifyWithListRemoval(listWithout42, "42", before = 0, maxTimes = 3).toString())
        assertEquals("UNCONFIRMED", CoinProgressReview.classifyWithListRemoval(listWithout42, "42", before = null, maxTimes = 1).toString())
        assertEquals("UNCONFIRMED", CoinProgressReview.classifyWithListRemoval(emptyList, "42", before = 0, maxTimes = 1).toString())
        assertEquals("UNCONFIRMED", CoinProgressReview.classifyWithListRemoval(singleWrongObj, "42", before = 0, maxTimes = 1).toString())
        assertEquals("UNCONFIRMED", CoinProgressReview.classifyWithListRemoval(failedList, "42", before = 0, maxTimes = 1).toString())
    }
}
