package com.mangi.taotaosign.task

import org.junit.Assert.assertEquals
import org.junit.Test

class BrowseHeartbeatTest {
    @Test fun emptyOrCircuitOpenOrNetworkRetCodeIsNetworkErrorNotRejected() {
        assertEquals(
            BrowseHeartbeat.HeartbeatOutcome.NETWORK_ERROR,
            BrowseHeartbeat.classifyBeatResponse("", circuitOpen = false, retCode = "ANDROID_SYS_NETWORK_ERROR")
        )
        assertEquals(
            BrowseHeartbeat.HeartbeatOutcome.NETWORK_ERROR,
            BrowseHeartbeat.classifyBeatResponse("{\"ret\":[\"SUCCESS\"]}", circuitOpen = true, retCode = null)
        )
        assertEquals(
            BrowseHeartbeat.HeartbeatOutcome.NETWORK_ERROR,
            BrowseHeartbeat.classifyBeatResponse("{\"ret\":[\"FAIL_SYS_NETWORK_ERROR\"]}", circuitOpen = false, retCode = "FAIL_SYS_NETWORK_ERROR")
        )
    }

    @Test fun explicitBusinessFailureIsRejectedAndSuccessIsOk() {
        assertEquals(
            BrowseHeartbeat.HeartbeatOutcome.REJECTED,
            BrowseHeartbeat.classifyBeatResponse("{\"ret\":[\"FAIL_BIZ_DENIED\"]}", circuitOpen = false, retCode = "FAIL_BIZ_DENIED")
        )
        assertEquals(
            BrowseHeartbeat.HeartbeatOutcome.OK,
            BrowseHeartbeat.classifyBeatResponse("{\"ret\":[\"SUCCESS::调用成功\"],\"data\":{}}", circuitOpen = false, retCode = "SUCCESS")
        )
    }
}
