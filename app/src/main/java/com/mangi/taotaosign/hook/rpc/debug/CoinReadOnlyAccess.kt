package com.mangi.taotaosign.hook.rpc.debug

import java.io.File
import java.security.MessageDigest

/** A credential kept in the host's private code cache authorizes one query only. */
internal object CoinReadOnlyAccess {
    private val tokenPattern = Regex("[0-9a-f]{64}")

    @Synchronized
    fun consume(file: File, supplied: String?): Boolean {
        if (supplied == null || !tokenPattern.matches(supplied)) return false
        return try {
            if (!file.isFile || file.length() != 64L) return false
            val expected = file.readText(Charsets.US_ASCII)
            if (!tokenPattern.matches(expected) || !MessageDigest.isEqual(
                    expected.toByteArray(Charsets.US_ASCII), supplied.toByteArray(Charsets.US_ASCII))) return false
            file.delete()
        } catch (_: Exception) {
            false
        }
    }
}
