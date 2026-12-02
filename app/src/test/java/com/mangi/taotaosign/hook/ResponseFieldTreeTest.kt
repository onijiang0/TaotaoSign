package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class ResponseFieldTreeTest {
    private fun tree(input: String): String {
        val type = try { Class.forName("com.mangi.taotaosign.hook.ResponseFieldTree") } catch (_: ClassNotFoundException) { null }
        assertNotNull("字段树提取器不存在", type)
        return type!!.getMethod("describe", String::class.java).invoke(type.getField("INSTANCE").get(null), input) as String
    }

    @Test fun recordsNestedKeysAndTypesWithoutValues() {
        val output = tree("""{"data":{"signed":true,"items":[{"status":"SIGNED","count":2}],"extra":"{\"checkIn\":false}","token":"privateSecret","123456789":"privateValue"}}""")
        assertTrue(output.contains("data.signed : boolean"))
        assertTrue(output.contains("data.items[0].status : string"))
        assertTrue(output.contains("data.items[0].count : number"))
        assertTrue(output.contains("data.extra.<json>.checkIn : boolean"))
        assertFalse(output.contains("SIGNED"))
        assertFalse(output.contains("privateSecret"))
        assertFalse(output.contains("123456789"))
    }

    @Test fun invalidJsonIsExplicitlyReported() {
        assertTrue(tree("not-json").contains("解析失败"))
    }
}
