package com.mangi.taotaosign.task

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 单任务级交替执行门禁：
 *
 * 当「板块交替执行」开启时，多个板块协程可同时推进，但每个原子步骤（单个签到/查询/浏览/心跳+结算）
 * 都必须通过 [withTurn] 获取 FIFO 公平互斥锁并在释放后短暂让出调度权，从而实现：
 * - 视觉上农场与淘金币交替往前推进，互不干等整轮结束；
 * - 任意时刻严格只有 1 个任务在发请求或跑心跳，不叠加并发请求密度；
 * - 全部跑完即止，不依赖后台定时器。
 */
internal object TaskTurnGate {
    private val active = AtomicBoolean(false)
    private val mutex = Mutex()

    fun isActive(): Boolean = active.get()

    suspend fun <T> runInterleaved(block: suspend () -> T): T {
        active.set(true)
        return try {
            block()
        } finally {
            active.set(false)
        }
    }

    suspend fun <T> withTurn(
        owner: String,
        yieldDelayMs: Long = 50L,
        block: suspend () -> T
    ): T {
        if (!active.get()) return block()
        mutex.lock()
        val result = try {
            block()
        } finally {
            mutex.unlock()
        }
        // 释放锁后短暂让出调度，确保排队中的另一板块能公平接手下一拍
        if (active.get() && yieldDelayMs > 0L) {
            delay(yieldDelayMs)
        }
        return result
    }
}
