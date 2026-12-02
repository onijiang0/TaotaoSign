package com.mangi.taotaosign.task

import org.junit.Assert.assertEquals
import org.junit.Test

class D11SnapshotDiagnosisTest {
    private fun classify(titles: List<String>, ids: List<String>, title: String = "selected", id: String = "id"): String {
        val type = Class.forName("com.mangi.taotaosign.task.D11SnapshotDiagnosis")
        return type.getMethod("classify", List::class.java, List::class.java, String::class.java, String::class.java)
            .invoke(type.getField("INSTANCE").get(null), titles, ids, title, id) as String
    }

    @Test fun uniqueIdentityAndTitle() = assertEquals("MATCH", classify(listOf("selected"), listOf("id")))
    @Test fun missingId() = assertEquals("ID_MISSING", classify(listOf("selected"), listOf("other")))
    @Test fun duplicateId() = assertEquals("ID_DUPLICATE", classify(listOf("selected", "other"), listOf("id", "id")))
    @Test fun changedTitle() = assertEquals("TITLE_CHANGED", classify(listOf("other"), listOf("id")))
    @Test fun invalidInputFailsClosed() = assertEquals("INVALID", classify(listOf("selected"), emptyList()))

    private fun details(vararg fields: String): List<*> {
        val type = Class.forName("com.mangi.taotaosign.task.D11SnapshotDiagnosis")
        val method = type.methods.firstOrNull { it.name == "compareDetails" }
            ?: throw AssertionError("field-level diagnostic is missing")
        return method.invoke(type.getField("INSTANCE").get(null), *fields) as List<*>
    }

    @Test fun separatesParametersFromAddress() {
        assertEquals(listOf("SAME", "SAME", "SAME", "SAME", "CHANGED", "MISSING"),
            details("browse", "mode", "visit", "https://example.test/path?token=one",
                    "browse", "mode", "visit", "https://example.test/path?token=two"))
    }

    @Test fun distinguishesTypeModeActionTypeAndAddress() {
        assertEquals(listOf("CHANGED", "CHANGED", "CHANGED", "CHANGED", "MISSING", "MISSING"),
            details("one", "one", "one", "https://example.test/one",
                    "two", "two", "two", "https://example.test/two"))
    }

    @Test fun absentValuesAreNotReportedAsEqual() {
        assertEquals(listOf("MISSING", "MISSING", "MISSING", "MISSING", "MISSING", "MISSING"),
            details("", "", "", "", "", "", "", ""))
    }

    @Test fun fragmentChangesAreNotMisclassifiedAsQuery() {
        assertEquals(listOf("SAME", "SAME", "SAME", "SAME", "SAME", "CHANGED"),
            details("a", "b", "c", "https://example.test/path?q=1#one",
                    "a", "b", "c", "https://example.test/path?q=1#two"))
    }

    private fun keyChanges(first: String, second: String): String {
        val type = Class.forName("com.mangi.taotaosign.task.D11SnapshotDiagnosis")
        val method = type.methods.firstOrNull { it.name == "changedQueryKeys" }
            ?: throw AssertionError("safe query key diagnostic is missing")
        return method.invoke(type.getField("INSTANCE").get(null), first, second) as String
    }

    @Test fun reportsKeyNamesButNeverParameterValues() {
        assertEquals("sceneId,secretKey", keyChanges("https://host/path?sceneId=1&secretKey=privateA", "https://host/path?sceneId=2&secretKey=privateB"))
    }

    @Test fun rejectsMalformedKeyNamesWithoutEchoingThem() {
        assertEquals("UNSAFE_KEY=1", keyChanges("https://host/path?ab%40private=1", "https://host/path?ab%40private=2"))
    }

    @Test fun comparesEmbeddedUrlComponentsWithoutEmittingValues() {
        val a = "https://host/path?eurl=https%3A%2F%2Fexample.test%2Fpage%3FitemId%3D1&shortTfs=secretA"
        val b = "https://host/path?eurl=https%3A%2F%2Fexample.test%2Fpage%3FitemId%3D2&shortTfs=secretB"
        val result = keyChanges(a, b)
        assertEquals("eurl,shortTfs;eurl_base=SAME;eurl_query=CHANGED;eurl_keys=itemId", result)
        org.junit.Assert.assertFalse(result.contains("secretA"))
        org.junit.Assert.assertFalse(result.contains("example.test"))
    }

    @Test fun comparesQueryAfterFragment() {
        assertEquals("shortTfs", keyChanges("https://host/path#route?shortTfs=one", "https://host/path#route?shortTfs=two"))
    }

    @Test fun noticesDuplicateParameterValuesChange() {
        assertEquals("spm", keyChanges("https://host/path?spm=one&spm=two", "https://host/path?spm=one&spm=three"))
    }

    @Test fun orderingIsNotAssumedIrrelevant() {
        assertEquals("ORDER_OR_ENCODING_CHANGED", keyChanges("https://host/path?sceneId=1&spm=2", "https://host/path?spm=2&sceneId=1"))
    }

    @Test fun malformedEscapesAreRejectedWithoutExposingContent() {
        assertEquals("PARSE_ERROR", keyChanges("https://host/path?secret=%GG", "https://host/path?secret=other"))
    }

    @Test fun missingActionIsNotEquivalentToEmptyQuery() {
        assertEquals("UNAVAILABLE", keyChanges("", "https://host/path"))
    }
}
