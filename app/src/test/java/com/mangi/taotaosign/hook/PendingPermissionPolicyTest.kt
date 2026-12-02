package com.mangi.taotaosign.hook

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingPermissionPolicyTest {
    @Test fun unavailableMetadataStillRequiresSignaturePermissionAtRegistration() {
        assertTrue(PendingPermissionPolicy.allowRegistration(null))
    }

    @Test fun knownMetadataMustBelongToModuleAndBeSignatureProtected() {
        assertTrue(PendingPermissionPolicy.allowRegistration(PendingPermissionPolicy.Metadata("com.mangi.taotaosign", true)))
        assertFalse(PendingPermissionPolicy.allowRegistration(PendingPermissionPolicy.Metadata("other.app", true)))
        assertFalse(PendingPermissionPolicy.allowRegistration(PendingPermissionPolicy.Metadata("com.mangi.taotaosign", false)))
    }
}
