package com.mangi.taotaosign.hook.rpc.debug

/** Once enabled, redact these API responses on all threads until this process exits. */
internal object CoinSensitiveCaptureGuard {
    private val active = java.util.concurrent.atomic.AtomicBoolean(false)
    private val protectedApis = listOf("mtop.coingame.town.coin.bill.summary", "mtop.matrixexchange.user.detail.list")

    @JvmStatic fun enter() { active.set(true) }
    @JvmStatic fun leave() { /* Keep protection for delayed callbacks until process exit. */ }
    @JvmStatic fun shouldSuppress(message: String): Boolean =
        active.get() && protectedApis.any { message.startsWith("[SPY-RESP] $it ", ignoreCase = true) }
    @JvmStatic fun shouldSuppressError(tag: String, message: String): Boolean =
        active.get() && tag in setOf("MtopBridge", "RequestManager") && protectedApis.any { message.contains(it, ignoreCase = true) }
}
