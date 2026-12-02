package com.mangi.taotaosign.task

/** Uses server completion evidence; button labels are display templates, not state. */
internal object CoinBonusEligibility {
    @JvmStatic
    fun canClaim(status: String, progressStatus: String, complete: Boolean, count: Int, threshold: Int): Boolean {
        if (threshold <= 0 || count < threshold) return false
        return status == "AWARDING" || status == "TO_AWARD" ||
            progressStatus == "CURRENT_COMPLETE" || progressStatus == "COMPLETE" || complete
    }
}
