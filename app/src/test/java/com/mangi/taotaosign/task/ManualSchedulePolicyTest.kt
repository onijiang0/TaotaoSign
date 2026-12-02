package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class ManualSchedulePolicyTest {
    @Test fun selectedCoinAndFarmNeverCreateFollowupAutomaticSchedules() {
        assertFalse(ManualSchedulePolicy.maySchedule("COIN_SINGLE_SELECTED"))
        assertFalse(ManualSchedulePolicy.maySchedule("FARM_SINGLE_SELECTED"))
        assertTrue(ManualSchedulePolicy.maySchedule("ALL_TASKS"))
        assertTrue(ManualSchedulePolicy.maySchedule(null))
    }
}
