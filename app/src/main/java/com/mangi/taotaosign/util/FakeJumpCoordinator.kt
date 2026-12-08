package com.mangi.taotaosign.util

import androidx.annotation.VisibleForTesting
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * 虚假跳转协调器：管理进程内一次性跳转令牌与截获状态，
 * 确保由自动化任务触发的伪跳转被 Activity/Instrumentation Hook 拦截而不切出前台。
 */
object FakeJumpCoordinator {
    const val EXTRA_FAKE_JUMP_TOKEN = "com.mangi.taotaosign.EXTRA_FAKE_JUMP_TOKEN"
    const val DEFAULT_TOKEN_TTL_MS = 3_000L

    private val BLOCKED_INTERNAL_SCHEMES = setOf(
        "http",
        "https",
        "tbopen",
        "taobao",
        "tmall",
        "file",
        "content",
        "javascript",
        "intent",
        "about",
        "data"
    )

    private val SCHEME_REGEX = Regex("[a-z][a-z0-9+.-]*")

    private data class ArmedJump(
        val token: String,
        val targetUri: String,
        val threadId: Long,
        val expiresAtMs: Long
    )

    private val hookInstalled = AtomicBoolean(false)
    private val activeJump = AtomicReference<ArmedJump?>(null)
    private val activeThreadToken = ThreadLocal<String?>()
    private val lastInterceptedToken = AtomicReference<String?>(null)

    fun markHookInstalled() {
        hookInstalled.set(true)
    }

    fun isHookInstalled(): Boolean = hookInstalled.get()

    fun arm(
        targetUri: String,
        threadId: Long = Thread.currentThread().id,
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = DEFAULT_TOKEN_TTL_MS
    ): String {
        val token = UUID.randomUUID().toString()
        val armed = ArmedJump(
            token = token,
            targetUri = targetUri,
            threadId = threadId,
            expiresAtMs = nowMs + ttlMs
        )
        activeJump.set(armed)
        if (threadId == Thread.currentThread().id) {
            activeThreadToken.set(token)
        }
        lastInterceptedToken.set(null)
        return token
    }

    fun disarm(token: String) {
        val current = activeJump.get()
        if (current != null && current.token == token) {
            activeJump.compareAndSet(current, null)
        }
        if (activeThreadToken.get() == token) {
            activeThreadToken.remove()
        }
    }

    fun shouldIntercept(
        tokenExtra: String?,
        intentUri: String?,
        currentThreadId: Long = Thread.currentThread().id,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val armed = activeJump.get() ?: return false
        if (nowMs > armed.expiresAtMs) {
            activeJump.compareAndSet(armed, null)
            return false
        }
        val matchedByExtra = !tokenExtra.isNullOrBlank() && tokenExtra == armed.token
        val matchedByThread = armed.threadId == currentThreadId && activeThreadToken.get() == armed.token
        if (matchedByExtra || matchedByThread) {
            lastInterceptedToken.set(armed.token)
            return true
        }
        return false
    }

    fun wasIntercepted(token: String): Boolean = lastInterceptedToken.get() == token

    fun isDispatchableExternalScheme(uri: String): Boolean {
        val trimmed = uri.trim()
        val idx = trimmed.indexOf(':')
        if (idx <= 0) return false
        val scheme = trimmed.substring(0, idx).lowercase(Locale.ROOT)
        if (!SCHEME_REGEX.matches(scheme)) return false
        if (scheme in BLOCKED_INTERNAL_SCHEMES) return false
        return trimmed.startsWith("$scheme://", ignoreCase = true)
    }

    fun describeTarget(resolvedAction: String, landingUrl: String): String {
        val trimmedAction = resolvedAction.trim()
        if (isDispatchableExternalScheme(trimmedAction)) {
            val scheme = trimmedAction.substring(0, trimmedAction.indexOf(':')).lowercase(Locale.ROOT)
            return "$scheme://"
        }
        if (trimmedAction.startsWith("http://", ignoreCase = true) ||
            trimmedAction.startsWith("https://", ignoreCase = true)
        ) {
            return "网页落地页"
        }
        if (landingUrl.isNotBlank()) {
            return "网页落地页"
        }
        return "跳转目标"
    }

    @VisibleForTesting
    internal fun resetForTest() {
        hookInstalled.set(false)
        activeJump.set(null)
        activeThreadToken.remove()
        lastInterceptedToken.set(null)
    }
}
