package com.mangi.taotaosign.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class D11SingleSelectionTest {
    private fun select(titles: List<String>, ids: List<String>): Int? {
        val type = try { Class.forName("com.mangi.taotaosign.task.D11SingleSelection") }
        catch (_: ClassNotFoundException) { throw AssertionError("single-item selection is missing") }
        val method = type.getMethod("findUnique", List::class.java, List::class.java, String::class.java)
        return method.invoke(type.getField("INSTANCE").get(null), titles, ids, "好物沉浸看") as Int?
    }

    @Test fun selectsOnlyExactUniqueTargetWithId() = assertEquals(1, select(listOf("其他", "好物沉浸看"), listOf("1", "2")))
    @Test fun missingTargetDoesNotFallBack() = assertNull(select(listOf("其他"), listOf("1")))
    @Test fun duplicateTitleDoesNotSelectEither() = assertNull(select(listOf("好物沉浸看", "好物沉浸看"), listOf("1", "2")))
    @Test fun missingIdentifierIsRejected() = assertNull(select(listOf("好物沉浸看"), listOf("")))
}
