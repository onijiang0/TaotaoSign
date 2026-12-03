package com.mangi.taotaosign.hook

import com.mangi.taotaosign.util.Log

/** Marks changes in the host's loaded capture configuration. */
object CaptureSession {
    private var active = false
    private var requests = 0
    private var responses = 0
    private var startedAt = 0L

    @Synchronized fun countRequest() {
        if (active) requests++
    }

    @Synchronized fun countResponse() {
        if (active) responses++
    }

    @Synchronized fun sync(enabled: Boolean) {
        if (active == enabled) return
        if (enabled) {
            requests = 0
            responses = 0
            startedAt = System.currentTimeMillis()
            active = true
            Log.capture("========== [CAPTURE START] 本地抓包开始（自动脱敏） ==========")
        } else {
            active = false
            val seconds = ((System.currentTimeMillis() - startedAt) / 1000).coerceAtLeast(0)
            Log.capture("========== [CAPTURE END] 本地抓包结束：请求 $requests 条，响应 $responses 条，用时 ${seconds}s ==========")
        }
    }
}
