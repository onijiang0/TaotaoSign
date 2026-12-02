package com.mangi.taotaosign.ui

/** UI representation of simple lane layouts; unfamiliar layouts stay untouched. */
object ParallelLaneSelection {
    private val names = listOf("农场", "双11", "金币")

    fun encode(selected: BooleanArray): String {
        require(selected.size == names.size)
        return names.filterIndexed { index, _ -> selected[index] }.plus("其他").joinToString("|")
    }

    fun decode(raw: String): BooleanArray? {
        val lanes = raw.split('|').map { it.trim() }
        if (lanes.any { it !in names && it != "其他" } || lanes.distinct().size != lanes.size) return null
        if ("其他" in lanes && lanes.last() != "其他") return null
        return BooleanArray(names.size) { names[it] in lanes }
    }
}
