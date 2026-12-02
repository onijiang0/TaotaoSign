package com.mangi.taotaosign.hook.rpc.intervallimit

class DefaultIntervalLimit(override val interval: Int?) : IntervalLimit {
    override var time: Long = 0
}