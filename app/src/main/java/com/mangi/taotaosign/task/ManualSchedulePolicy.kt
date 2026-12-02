package com.mangi.taotaosign.task

/** A selected item must not create an unrelated later automatic run. */
internal object ManualSchedulePolicy {
    fun maySchedule(task: String?): Boolean = task != "COIN_SINGLE_SELECTED" && task != "FARM_SINGLE_SELECTED"
}
