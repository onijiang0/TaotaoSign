package com.mangi.taotaosign.util

import java.io.File

/**
 * 宿主进程上报的运行时状态。
 *
 * 【字段语义】
 *  - framework / version / api：框架自报身份（可能为空，不能单独作为激活依据）
 *  - timestamp：写入时刻（毫秒），用于判断证据是否过期
 *  - pid：写入该状态时的宿主进程 pid
 *  - startElapsedRealtime：宿主进程的启动时刻（SystemClock.elapsedRealtime 基准）
 *  - moduleVersionCode：写入该状态的模块版本号
 *
 * 【为什么要 pid + 启动时刻 + 版本号】
 *  之前只靠 timestamp 的 15 分钟窗口判断，导致：
 *    1) 模块已失效 / 淘宝进程被重启，但旧状态文件还在窗口内 → UI 仍显示「已激活」；
 *    2) 升级模块后旧证据仍被采信。
 *  加入 pid 与进程启动时刻后，可以验证「写状态的那个进程，是否还是现在活着的同一个进程」。
 */
data class ModuleRuntimeStatus(
    val framework: String = "",
    val timestamp: Long = 0L,
    val packageName: String = "com.taobao.taobao",
    val version: String = "",
    val api: Int = -1,
    val pid: Int = -1,
    val startElapsedRealtime: Long = -1L,
    val moduleVersionCode: Int = -1
)

object StatusManager {
    private const val TAG = "StatusManager"
    private const val STATUS_FILE_NAME = "ModuleStatus.json"

    /** 证据最长有效期：超过这个时间且无法校验进程存活，就认为证据过期。 */
    private const val MAX_EVIDENCE_AGE_MS = 15 * 60 * 1000L

    private fun getStatusFile(): File {
        return File(Files.CONFIG_DIR.parentFile, STATUS_FILE_NAME)
    }

    /**
     * [Hook 端调用] 写入当前真实状态。
     *
     * 只在模块真正在宿主进程内执行到这里时才会被调用，
     * 因此这份文件本身就是「框架确实加载了本模块并执行了入口」的证明。
     */
    fun updateStatus(
        framework: String,
        packageName: String,
        version: String = "",
        api: Int = -1,
        pid: Int = android.os.Process.myPid(),
        startElapsedRealtime: Long = android.os.SystemClock.elapsedRealtime(),
        moduleVersionCode: Int = -1
    ) {
        try {
            val status = ModuleRuntimeStatus(
                framework = framework,
                timestamp = System.currentTimeMillis(),
                packageName = packageName,
                version = version,
                api = api,
                pid = pid,
                startElapsedRealtime = startElapsedRealtime,
                moduleVersionCode = moduleVersionCode
            )
            Files.write2File(JsonHelper.toJson(status), getStatusFile())
            Log.d(TAG, "Status updated: $framework ($packageName) pid=$pid")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to write status", e)
        }
    }

    /** [UI 端调用] 读取原始状态（不做有效性判断）。 */
    fun readStatus(): ModuleRuntimeStatus? {
        return try {
            val file = getStatusFile()
            if (!file.exists()) return null
            JsonHelper.fromJson<ModuleRuntimeStatus>(Files.readFromFile(file))
        } catch (e: Exception) {
            null
        }
    }

    /** 证据是否已过期（仅按时间判断）。 */
    fun isStale(status: ModuleRuntimeStatus, now: Long = System.currentTimeMillis()): Boolean {
        if (status.timestamp <= 0L) return true
        // 未来时间戳（用户改过系统时间）也视为不可信
        if (status.timestamp > now + 60_000L) return true
        return now - status.timestamp > MAX_EVIDENCE_AGE_MS
    }

    /**
     * 判断证据对应的宿主进程是否仍然存活。
     *
     * 【重要】不能把「读不到」当成「死了」。
     * Android 10+ 的 procfs 隔离（hidepid / SELinux）会让普通应用无法读取
     * 其它应用的 /proc/<pid>/cmdline，这里会抛异常或读到空。
     * 之前直接把异常当成 false，导致模块明明激活也显示「未激活」。
     *
     * 因此改为三态：
     *   ALIVE   —— 明确读到是淘宝进程
     *   DEAD    —— 明确读到不是淘宝进程（pid 已被其它进程复用）
     *   UNKNOWN —— 无权读取 / 读取异常，不能作为否决依据
     */
    enum class ProcessLiveness { ALIVE, DEAD, UNKNOWN }

    fun checkHostProcess(pid: Int): ProcessLiveness {
        if (pid <= 0) return ProcessLiveness.UNKNOWN
        return try {
            val f = File("/proc/$pid/cmdline")
            if (!f.exists()) return ProcessLiveness.UNKNOWN
            val name = f.readText().trim().trimEnd('\u0000')
            if (name.isEmpty()) return ProcessLiveness.UNKNOWN
            if (name.contains("com.taobao.taobao")) ProcessLiveness.ALIVE else ProcessLiveness.DEAD
        } catch (_: Throwable) {
            // 无权限读取：不知道，不能据此判定未激活
            ProcessLiveness.UNKNOWN
        }
    }

    /** 兼容旧调用：仅当能确定存活时返回 true，无法确定时返回 true（不作为否决）。 */
    fun isHostProcessAlive(pid: Int): Boolean {
        return checkHostProcess(pid) != ProcessLiveness.DEAD
    }

    /**
     * 综合判定：是否存在「当前仍然有效」的激活证据。
     *
     * 返回 null 表示没有可用证据；返回状态对象表示证据可用。
     * 判定条件：
     *   1) 文件存在且可解析
     *   2) timestamp 未过期、非未来时间
     *   3) 记录的 pid 不能明确是别的进程（pid 被复用）；
     *      读不到 /proc 时视为未知，不作为否决条件
     *   4) 若记录里带了模块版本号，必须与当前安装版本一致（避免升级后沿用旧证据）
     */
    fun readValidStatus(currentModuleVersionCode: Int = -1): ModuleRuntimeStatus? {
        val status = readStatus() ?: return null
        if (isStale(status)) return null
        // 只在「明确发现 pid 已被其它进程复用」时否决；读不到不代表已死
        if (checkHostProcess(status.pid) == ProcessLiveness.DEAD) return null
        if (status.moduleVersionCode > 0 && currentModuleVersionCode > 0 &&
            status.moduleVersionCode != currentModuleVersionCode
        ) {
            return null
        }
        return status
    }
}
