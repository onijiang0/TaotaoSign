package com.mangi.taotaosign.hook

/** Maximum logged response characters; the observer accepts at most 300000 bytes. */
object SpyResponseCapture {
    fun limit(api: String): Int = when {
        api == "mtop.coingame.town.task2" || api == "mtop.taobao.pentaprism.scene.award" -> 300000
        api.contains("scene.query") || api.contains("task2") || api.contains("queryTouchPoint") -> 4000
        else -> 400
    }
}
