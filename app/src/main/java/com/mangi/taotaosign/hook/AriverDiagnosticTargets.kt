package com.mangi.taotaosign.hook

internal object AriverDiagnosticTargets {
    val classes = setOf(
        "com.alibaba.ariver.jsapi.mtop.MtopBridgeExtention",
        "com.alibaba.ariver.jsapi.rpc.RpcBridgeExtension",
        "com.taobao.themis.open.ability.TMSSendMtopBridge"
    )

    fun callbackIndex(owner: String, method: String, count: Int): Int? = when (Triple(owner, method, count)) {
        Triple("com.alibaba.ariver.jsapi.mtop.MtopBridgeExtention", "sendMtop", 20) -> 19
        Triple("com.alibaba.ariver.jsapi.rpc.RpcBridgeExtension", "rpc", 15) -> 14
        Triple("com.taobao.themis.open.ability.TMSSendMtopBridge", "sendMtop", 19) -> 18
        else -> null
    }
}
