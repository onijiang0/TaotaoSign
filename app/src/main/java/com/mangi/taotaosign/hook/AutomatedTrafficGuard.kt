package com.mangi.taotaosign.hook

import com.mangi.taotaosign.task.TaskRunState
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * 标记并识别由桃桃签自动任务发出的请求，供「完整手动抓包日志」严格排除自动任务流量，
 * 确保 manual_capture.log 中只保留用户纯手动操作淘宝产生的请求、响应与页面跳转数据。
 */
object AutomatedTrafficGuard {
    private val automatedDepth = ThreadLocal<Int>()
    private val inFlightApis = ConcurrentHashMap<String, AtomicInteger>()

    inline fun <T> runAutomated(api: String?, block: () -> T): T {
        enter(api)
        return try {
            block()
        } finally {
            exit(api)
        }
    }

    @PublishedApi
    internal fun enter(api: String?) {
        automatedDepth.set((automatedDepth.get() ?: 0) + 1)
        if (!api.isNullOrBlank()) {
            inFlightApis.computeIfAbsent(api) { AtomicInteger(0) }.incrementAndGet()
        }
    }

    @PublishedApi
    internal fun exit(api: String?) {
        val next = (automatedDepth.get() ?: 0) - 1
        if (next <= 0) automatedDepth.remove() else automatedDepth.set(next)
        if (!api.isNullOrBlank()) {
            inFlightApis[api]?.let { counter ->
                if (counter.decrementAndGet() <= 0) {
                    inFlightApis.remove(api, counter)
                }
            }
        }
    }

    fun isAutomatedTraffic(api: String? = null, activeRun: String? = TaskRunState.activeRun()): Boolean {
        if ((automatedDepth.get() ?: 0) > 0) return true
        if (!activeRun.isNullOrBlank()) return true
        if (!api.isNullOrBlank() && (inFlightApis[api]?.get() ?: 0) > 0) return true
        return false
    }
}
