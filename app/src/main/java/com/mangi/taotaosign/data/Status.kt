package com.mangi.taotaosign.data

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.mangi.taotaosign.util.Files
import com.mangi.taotaosign.util.Log
import com.mangi.taotaosign.util.maps.UserMap
import java.util.Calendar

/** Account-scoped persistent daily task flags. */
@JsonIgnoreProperties(ignoreUnknown = true)
class Status {
    val flagList: MutableSet<String> = HashSet()
    var saveTime: Long = 0L

    companion object {
        @JvmStatic val INSTANCE = Status()
        private val store by lazy { AccountStatusStore(Files.CONFIG_DIR, INSTANCE) }

        @JvmStatic val currentDayTimestamp: Long
            get() = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis

        private fun account(): String {
            val uid = UserMap.currentUid?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Taobao account unavailable")
            check(com.mangi.taotaosign.task.TaskRunState.allowsAccount(uid)) { "Taobao account changed during task" }
            return uid
        }

        @Synchronized @JvmStatic fun load(currentUid: String?): Status = synchronized(UserMap) {
            val uid = currentUid?.takeIf { it.isNotBlank() && it == UserMap.currentUid }
                ?: throw IllegalStateException("Taobao account unavailable or changed")
            store.hasFlag(uid, "")
            INSTANCE
        }

        @Synchronized @JvmStatic fun unload() = store.unload()

        @Synchronized @JvmStatic fun save(nowCalendar: Calendar = Calendar.getInstance()) = synchronized(UserMap) {
            store.save(account())
        }

        @Synchronized @JvmStatic fun updateDay(nowCalendar: Calendar): Boolean = synchronized(UserMap) {
            val previous = INSTANCE.saveTime
            store.hasFlag(account(), "")
            previous != 0L && previous != INSTANCE.saveTime
        }

        @Synchronized @JvmStatic fun hasFlagToday(flag: String): Boolean = synchronized(UserMap) {
            try { store.hasFlag(account(), flag) } catch (_: Exception) {
                Log.record("Status", "状态读取失败，保守阻止重复执行")
                true
            }
        }

        @Synchronized fun readFlagToday(flag: String): Boolean? = synchronized(UserMap) {
            try { store.readFlag(account(), flag) } catch (_: Exception) { null }
        }

        @Synchronized @JvmStatic fun setFlagToday(flag: String) = synchronized(UserMap) {
            store.setFlag(account(), flag)
        }

        @Synchronized @JvmStatic fun removeFlagToday(flag: String) = synchronized(UserMap) {
            store.removeFlag(account(), flag)
        }

        @Synchronized fun removeFlagTodayVerified(flag: String, account: String): Boolean = synchronized(UserMap) {
            if (account.isBlank() || account != UserMap.currentUid || !com.mangi.taotaosign.task.TaskRunState.allowsAccount(account)) false
            else try { store.removeVerified(account, flag) } catch (_: Exception) { false }
        }

        @Synchronized @JvmStatic fun clearFlagsStartingWith(prefix: String) = synchronized(UserMap) {
            store.clearPrefix(account(), prefix)
        }
    }
}
