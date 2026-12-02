package com.mangi.taotaosign.hook

/** The platform must still enforce the named signature permission on every broadcast. */
internal object PendingPermissionPolicy {
    data class Metadata(val owner: String, val signatureProtected: Boolean)

    fun allowRegistration(metadata: Metadata?): Boolean =
        metadata == null || (metadata.owner == "com.mangi.taotaosign" && metadata.signatureProtected)
}
