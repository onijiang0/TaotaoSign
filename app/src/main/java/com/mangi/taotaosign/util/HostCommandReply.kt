package com.mangi.taotaosign.util

import android.os.Bundle
import android.os.ResultReceiver

/** Independent response channel; ordered broadcast results remain for old senders. */
object HostCommandReply {
    const val RECEIVER = "taotaosign_reply_receiver"
    const val REQUEST_ID = "taotaosign_reply_id"
    const val DATA = "taotaosign_reply_data"

    fun send(receiver: ResultReceiver?, id: String?, code: Int, data: String) {
        if (receiver == null || id.isNullOrBlank()) return
        receiver.send(code, Bundle().apply {
            putString(REQUEST_ID, id)
            putString(DATA, data)
        })
    }
}
