package com.mangi.taotaosign.hook

/** Run-scoped circuit. A late success cannot reopen an already tripped circuit. */
class RequestFailureCircuit {
    private var count = 0
    private var open = false
    /** 网络类失败累计（ANDROID_SYS_NETWORK_*）：独立计数，不占用业务失败额度。 */
    private var networkCount = 0
    private var unsentNetworkCount = 0
    private var networkPaused = false

    @Synchronized fun allow(): Boolean = !open

    @Synchronized fun isNetworkPaused(): Boolean = networkPaused

    @Synchronized fun failure(threshold: Int): Int {
        if (!open) {
            count++
            if (count >= threshold.coerceAtLeast(1)) open = true
        }
        return count
    }

    /**
     * 网络层失败：请求没能离开客户端（retCode 为 ANDROID_SYS_NETWORK_* / body 为 null）。
     * 这类失败是设备网络问题，不是接口被拒，累计到业务失败额度里会让一次网络抖动
     * 直接把整轮任务判失败（日志表现：成功 0 / 失败 2，所有子项"开始请求未确认"）。
     * 这里单独计数，只在连续大量网络失败时才短暂熔断。
     */
    @Synchronized fun networkFailure(threshold: Int): Int {
        networkCount++
        val limit = (threshold * 3).coerceAtLeast(6)
        if (!open && networkCount >= limit) open = true
        return networkCount
    }

    /**
     * 客户端侧明确未发出的断网（ANDROID_SYS_NETWORK_ERROR / NO_NETWORK）：
     * 常见于淘宝切后台被系统省电策略切断网络，连续达到 [limit] 次（默认 3 次）即刻暂停本轮后续请求，
     * 避免继续空跑刷屏失败；不设冷却，切回前台可立即重跑。
     */
    @Synchronized fun unsentNetworkFailure(limit: Int = 3): Int {
        networkCount++
        if (!open) {
            unsentNetworkCount++
            if (unsentNetworkCount >= limit.coerceAtLeast(1)) {
                open = true
                networkPaused = true
            }
        }
        return unsentNetworkCount
    }

    @Synchronized fun success() {
        if (!open) {
            count = 0
            networkCount = 0
            unsentNetworkCount = 0
        }
    }

    @Synchronized fun reset() {
        count = 0
        networkCount = 0
        unsentNetworkCount = 0
        open = false
        networkPaused = false
    }
}
