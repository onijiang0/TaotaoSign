package com.mangi.taotaosign.hook

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestManagerUnsentNetworkTest {
    @Test fun onlyProvablyUnsentClientNetworkCodesAllowMarkerRollback() {
        assertTrue(RequestManager.isUnsentClientNetworkRetCode("ANDROID_SYS_NETWORK_ERROR"))
        assertTrue(RequestManager.isUnsentClientNetworkRetCode("ANDROID_SYS_NO_NETWORK"))
        assertTrue(RequestManager.isUnsentClientNetworkRetCode("FAIL_SYS_NO_NETWORK"))

        assertFalse(RequestManager.isUnsentClientNetworkRetCode("ANDROID_SYS_NETWORK_TIMEOUT"))
        assertFalse(RequestManager.isUnsentClientNetworkRetCode("FAIL_SYS_NETWORK_TIMEOUT"))
        assertFalse(RequestManager.isUnsentClientNetworkRetCode("FAIL_BIZ_ERROR"))
        assertFalse(RequestManager.isUnsentClientNetworkRetCode(null))
        assertFalse(RequestManager.isUnsentClientNetworkRetCode(""))
    }
}
