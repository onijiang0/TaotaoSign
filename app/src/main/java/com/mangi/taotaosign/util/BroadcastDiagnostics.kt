package com.mangi.taotaosign.util

object BroadcastDiagnostics {
    const val EXTRA_ID = "taotaosign_diag_id"

    fun format(stage: String, action: String, id: String, code: Int, hasData: Boolean): String =
        "stage=$stage action=$action id=${if (id.matches(Regex("[A-Za-z0-9-]{1,36}"))) id else "invalid"} code=$code hasData=$hasData"

    fun log(stage: String, action: String?, id: String?, code: Int = 0, hasData: Boolean = false) {
        runCatching {
            android.util.Log.i("TTS-Broadcast", format(stage, action ?: "unknown", id ?: "none", code, hasData))
        }
    }
}
