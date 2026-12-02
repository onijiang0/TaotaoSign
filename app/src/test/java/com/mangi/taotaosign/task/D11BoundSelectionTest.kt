package com.mangi.taotaosign.task

import org.junit.Assert.*
import org.junit.Test

class D11BoundSelectionTest {
    @Test fun verifiedSnapshotMatchesRenamedUniqueIdButRejectsAmbiguity() {
        val method = D11SingleSelection::class.java.methods.firstOrNull { it.name == "findBoundVerified" }
        assertNotNull("verified selection must allow display name changes", method)
        fun select(titles: List<String>, ids: List<String>) = method!!.invoke(D11SingleSelection, titles, ids, "B") as Int?
        assertEquals(0, select(listOf("新名称"), listOf("B")))
        assertNull(select(listOf("新名称", "另一项"), listOf("B", "B")))
        assertNull(select(listOf(""), listOf("B")))
    }
    private fun select(titles: List<String>, ids: List<String>, title: String, id: String): Int? {
        val method = D11SingleSelection::class.java.methods.firstOrNull { it.name == "findBound" }
        assertNotNull("缺少按任务ID校验的选择器", method)
        return method!!.invoke(D11SingleSelection, titles, ids, title, id) as Int?
    }
    @Test fun selectsOnlySnapshotIdWithSameTitle() {
        assertEquals(1, select(listOf("别的", "好物随心逛"), listOf("A", "B"), "好物随心逛", "B"))
        assertNull(select(listOf("好物随心逛"), listOf("C"), "好物随心逛", "B"))
        assertNull(select(listOf("别的"), listOf("B"), "好物随心逛", "B"))
    }
    @Test fun rejectsDuplicateIdsAndMissingId() {
        assertNull(select(listOf("好物随心逛", "别的"), listOf("B", "B"), "好物随心逛", "B"))
        assertNull(select(listOf("好物随心逛"), listOf(""), "好物随心逛", ""))
    }
}
