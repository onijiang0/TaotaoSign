package com.mangi.taotaosign.hook

import android.os.SystemClock
import java.util.concurrent.atomic.AtomicBoolean

/** Debug-only, bounded observation; never logs values or sends requests. */
internal object AccountProbe {
    private val running = AtomicBoolean(false)

    /** Read live session sources without using HookUtil's cached user ID. */
    fun consistentUser(loader: ClassLoader): String? {
        val login = readLogin(loader)?.takeIf { it.isNotBlank() } ?: return null
        val mtop = readMtop(loader)?.takeIf { it.isNotBlank() } ?: return null
        return login.takeIf { it == mtop }
    }

    fun start(loader: ClassLoader) {
        if (!running.compareAndSet(false, true)) {
            android.util.Log.i("TTS-AccountProbe", "already_running")
            return
        }
        Thread({
            val comparison = AccountComparison(SystemClock.elapsedRealtime())
            try {
                android.util.Log.i("TTS-AccountProbe", "started")
                var previous: String? = null
                while (true) {
                    val login = readLogin(loader)
                    val mtop = readMtop(loader)
                    val result = comparison.sample(SystemClock.elapsedRealtime(), login, mtop)
                    if (result != previous) android.util.Log.i("TTS-AccountProbe", result)
                    previous = result
                    if (result == "expired") break
                    Thread.sleep(2_000L)
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                android.util.Log.i("TTS-AccountProbe", "interrupted")
            } catch (_: Throwable) {
                android.util.Log.i("TTS-AccountProbe", "unavailable")
            } finally {
                running.set(false)
            }
        }, "TTS-AccountProbe").apply { isDaemon = true }.start()
    }

    private fun readLogin(loader: ClassLoader): String? {
      return try {
        val type = Class.forName("com.taobao.login4android.Login", false, loader)
        val session = type.getDeclaredField("session").apply { isAccessible = true }.get(null)
            ?: return null
        var current: Class<*>? = session.javaClass
        var result: String? = null
        while (current != null) {
            val field = current.declaredFields.firstOrNull { it.name == "mUserId" }
            if (field != null) {
                field.isAccessible = true
                result = field.get(session) as? String
                break
            }
            current = current.superclass
        }
        result
      } catch (_: Throwable) { null }
    }

    private fun readMtop(loader: ClassLoader): String? {
      return try {
        val type = Class.forName("mtopsdk.mtop.intf.Mtop", false, loader)
        val instances = type.getDeclaredField("instanceMap").apply { isAccessible = true }.get(null) as? Map<*, *>
        val existing = instances?.get("INNER") ?: return null
        type.getMethod("getUserId").invoke(existing) as? String
      } catch (_: Throwable) { null }
    }
}
