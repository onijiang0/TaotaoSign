package com.mangi.taotaosign.ui.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class ModuleStatusPolicyTest {
    @Test fun selfHookConfirmsActivationWithoutFrameworkServiceOrHost() {
        val result = ModuleStatusPolicy.resolve(false, false, false, true)
        assertEquals(ModuleStatusPolicy.Framework.ACTIVE, result.framework)
        assertEquals(ModuleStatusPolicy.Host.UNVERIFIED, result.host)
    }
    @Test fun connectedFrameworkRemainsActivatedWithoutHostEvidence() {
        val result = ModuleStatusPolicy.resolve(true, false, false)
        assertEquals(ModuleStatusPolicy.Framework.ACTIVE, result.framework)
        assertEquals(ModuleStatusPolicy.Host.UNVERIFIED, result.host)
    }

    @Test fun validHostEvidenceWithoutFrameworkConnectionDoesNotProveCurrentEnablement() {
        val result = ModuleStatusPolicy.resolve(false, true, true)
        assertEquals(ModuleStatusPolicy.Framework.UNVERIFIED, result.framework)
        assertEquals(ModuleStatusPolicy.Host.REPORTED_ALIVE, result.host)
    }

    @Test fun inaccessibleHostProcessIsNotReportedAsRunningOrDisabled() {
        val result = ModuleStatusPolicy.resolve(false, true, false)
        assertEquals(ModuleStatusPolicy.Framework.UNVERIFIED, result.framework)
        assertEquals(ModuleStatusPolicy.Host.RECENT_REPORT, result.host)
    }

    @Test fun staleOrMissingHostEvidenceDoesNotProveDisabled() {
        val result = ModuleStatusPolicy.resolve(false, false, false)
        assertEquals(ModuleStatusPolicy.Framework.UNVERIFIED, result.framework)
        assertEquals(ModuleStatusPolicy.Host.UNVERIFIED, result.host)
    }
}
