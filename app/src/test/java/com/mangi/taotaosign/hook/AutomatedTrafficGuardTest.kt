package com.mangi.taotaosign.hook

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomatedTrafficGuardTest {
    @Test
    fun marksAutomatedThreadAndInFlightApiAndResetsOnExit() {
        assertFalse(AutomatedTrafficGuard.isAutomatedTraffic("mtop.coingame.town.task2", activeRun = null))

        AutomatedTrafficGuard.runAutomated("mtop.coingame.town.task2") {
            assertTrue(AutomatedTrafficGuard.isAutomatedTraffic("mtop.coingame.town.task2", activeRun = null))
            assertTrue(AutomatedTrafficGuard.isAutomatedTraffic("mtop.other.api", activeRun = null))
        }

        assertFalse(AutomatedTrafficGuard.isAutomatedTraffic("mtop.coingame.town.task2", activeRun = null))
    }

    @Test
    fun treatsActiveTaskRunAsAutomatedTraffic() {
        assertTrue(AutomatedTrafficGuard.isAutomatedTraffic("mtop.manual.api", activeRun = "ALL_TASKS"))
        assertTrue(AutomatedTrafficGuard.isAutomatedTraffic("mtop.manual.api", activeRun = "MANUAL_TASKS"))
        assertFalse(AutomatedTrafficGuard.isAutomatedTraffic("mtop.manual.api", activeRun = ""))
    }
}
