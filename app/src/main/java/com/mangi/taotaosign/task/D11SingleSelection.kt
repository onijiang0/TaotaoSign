package com.mangi.taotaosign.task

/** Refuse ambiguous names and missing identifiers; never fall back to another item. */
object D11SingleSelection {
    const val SNAPSHOT_STALE = "D11_SNAPSHOT_STALE"
    /** Only usable when the caller also revalidates the bound target fingerprint. */
    fun findBoundVerified(titles: List<String>, ids: List<String>, expectedId: String): Int? {
        if (expectedId.isBlank() || titles.size != ids.size) return null
        return ids.indices.filter { ids[it] == expectedId }.singleOrNull()?.takeIf { titles[it].isNotBlank() }
    }
    fun findBound(titles: List<String>, ids: List<String>, target: String, expectedId: String): Int? {
        if (target.isBlank() || expectedId.isBlank() || titles.size != ids.size) return null
        val matches = ids.indices.filter { ids[it] == expectedId }
        return matches.singleOrNull()?.takeIf { titles[it] == target }
    }
    fun findUnique(titles: List<String>, ids: List<String>, target: String): Int? {
        if (target.isBlank() || titles.size != ids.size) return null
        val matches = titles.indices.filter { titles[it] == target }
        return matches.singleOrNull()?.takeIf { ids[it].isNotBlank() }
    }
}
