package com.mangi.taotaosign.ui

import org.junit.Assert.*
import org.junit.Test

class PendingRecordPresentationTest {
    private val id = "a".repeat(64) + ".pending"

    @Test fun verifiedOwnerStillHasNoEvidenceOfSuccessProgressOrCredit() {
        val row = PendingRecordPresentation.parse("$id|coin|2141|123|1000|owned")!!
        assertEquals("等待服务端确认", row.status)
        assertTrue(row.canRelease)
        assertEquals("待确认", row.request)
        assertEquals("待确认", row.progress)
        assertEquals("待确认", row.credit)
    }

    @Test fun historicalOrOtherAccountIsNotPresentedAsReleasable() {
        for (entry in listOf("$id|coin|2141|123|1000|unknown", "$id|历史记录|未知|未知|0")) {
            val row = PendingRecordPresentation.parse(entry)!!
            assertEquals("需人工处理", row.status)
            assertFalse(row.canRelease)
            assertEquals("待确认", row.credit)
        }
    }

    @Test fun malformedIdCannotOfferRelease() {
        val row = PendingRecordPresentation.parse("bad|coin|2141|123|1000|owned")!!
        assertFalse(row.canRelease)
        assertEquals("需人工处理", row.status)
    }
}
