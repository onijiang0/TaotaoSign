package com.mangi.taotaosign.hook

import org.junit.Assert.*
import org.junit.Test

class AriverDiagnosticTargetsTest {
    @Test fun selectsOnlyKnownRequestMethodsAndCallbackIndexes() {
        assertEquals(19, AriverDiagnosticTargets.callbackIndex("com.alibaba.ariver.jsapi.mtop.MtopBridgeExtention", "sendMtop", 20))
        assertEquals(14, AriverDiagnosticTargets.callbackIndex("com.alibaba.ariver.jsapi.rpc.RpcBridgeExtension", "rpc", 15))
        assertEquals(18, AriverDiagnosticTargets.callbackIndex("com.taobao.themis.open.ability.TMSSendMtopBridge", "sendMtop", 19))
        assertNull(AriverDiagnosticTargets.callbackIndex("com.alibaba.ariver.jsapi.mtop.MtopBridgeExtention", "sendMtop", 19))
        assertNull(AriverDiagnosticTargets.callbackIndex("unrelated.Class", "sendMtop", 20))
    }
}
