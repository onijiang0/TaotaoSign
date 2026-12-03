package com.mangi.taotaosign.task

import java.time.Instant
import java.time.Month
import java.time.ZoneId

internal object D11Season {
    private val zone = ZoneId.of("Asia/Shanghai")
    const val OUTSIDE_WINDOW = "双11活动仅在北京时间10月至11月开放，已跳过"

    fun isOpen(now: Instant = Instant.now()): Boolean =
        now.atZone(zone).month in Month.OCTOBER..Month.NOVEMBER
}
