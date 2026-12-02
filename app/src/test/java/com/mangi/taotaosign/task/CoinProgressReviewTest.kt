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
}
