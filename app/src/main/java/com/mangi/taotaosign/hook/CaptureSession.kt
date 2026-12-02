package com.mangi.taotaosign.hook

import com.mangi.taotaosign.util.Log

/** Marks changes in the host's loaded capture configuration. */
object CaptureSession {
    private var active = false

    @Synchronized fun sync(enabled: Boolean) {
        if (active == enabled) return
        active = enabled
        Log.capture(if (enabled) "========== [CAPTURE START] 抓包开始（自动脱敏） ==========" else "========== [CAPTURE END] 抓包结束 ==========")
    }
}
