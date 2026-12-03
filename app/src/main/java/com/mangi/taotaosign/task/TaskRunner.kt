package com.mangi.taotaosign.task

import android.annotation.SuppressLint
import com.mangi.taotaosign.data.Status
import com.mangi.taotaosign.hook.ApplicationHook
import com.mangi.taotaosign.hook.AsacManager
import com.mangi.taotaosign.hook.HookUtil
import com.mangi.taotaosign.model.BaseModel
import com.mangi.taotaosign.model.CustomSettings
import com.mangi.taotaosign.model.Model
import com.mangi.taotaosign.util.Log
import com.mangi.taotaosign.util.Notify
import com.mangi.taotaosign.util.TimeUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * 协程任务执行器
 */
class CoroutineTaskRunner(allModels: List<Model>) {

    companion object {
        private const val TAG = "CoroutineTaskRunner"
        // 轮次单任务超时时间提升至 25 分钟，避免心跳中段被硬中断
        private const val DEFAULT_TASK_TIMEOUT = 25 * 60 * 1000L

        // 异常/取消后的全局冷却时间戳
        @Volatile
        var cooldownUntil: Long = 0L

        /** Admission checks shared by manual, timer and alarm entry points. */
        fun sessionRejection(): String? {
            val cl = ApplicationHook.classLoader ?: ApplicationHook.appContext?.classLoader ?: CoroutineTaskRunner::class.java.classLoader
            val currentUid = if (cl != null) HookUtil.getUserId(cl) else null
            if (currentUid.isNullOrBlank() || currentUid == "default_tb_user") return "Taobao account/session is not ready"
            if (AsacManager.latestAsac.isBlank()) return "Taobao activity credential ASAC is missing; open the relevant activity page first"
            return null
        }

        fun startRejection(): String? {
            sessionRejection()?.let { return it }
            if (System.currentTimeMillis() < cooldownUntil) return "Cooling down until $cooldownUntil; please retry later"
            return null
        }
    }

    private val taskList: List<ModelTask> = allModels.filterIsInstance<ModelTask>()

    // 统计数据
    private val successCount = AtomicInteger(0)
    private val failureCount = AtomicInteger(0)
    private val cancelledCount = AtomicInteger(0)
    private val skippedCount = AtomicInteger(0)
    private val taskExecutionTimes = ConcurrentHashMap<String, Long>()

    /**
     * 启动任务执行流程
     */
    suspend fun run(
        isFirst: Boolean = true,
        rounds: Int = BaseModel.taskExecutionRounds.value
    ) = coroutineScope {
        val cl = ApplicationHook.classLoader ?: ApplicationHook.appContext?.classLoader ?: javaClass.classLoader
        val currentUid = if (cl != null) HookUtil.getUserId(cl) else null
        if (currentUid.isNullOrBlank() || currentUid == "default_tb_user") {
            TaskRunState.set("ALL_TASKS", "FAILED", "Taobao account/session is not ready")
            Log.record(TAG, "⚠️ 淘宝未登录或尚未建立会话 (userId为空)，跳过本轮任务流程")
            return@coroutineScope
        }

        // ASAC 必须由淘宝原生请求学习得到。没有真实会话凭据时主动发活动请求，
        // 服务端会把链路识别为无来源请求，可能出现 REQUEST_SOURCE_REJECT 或异常结算。
        if (AsacManager.latestAsac.isBlank()) {
            TaskRunState.set("ALL_TASKS", "FAILED", "Taobao activity credential ASAC is missing")
            Log.record(TAG, "⚠️ 尚未捕获淘宝活动会话凭据 ASAC；请先打开一次对应活动页，本轮不发送任务请求")
            return@coroutineScope
        }

        // B2. 检查安全冷却时间
        val now = System.currentTimeMillis()
        if (now < cooldownUntil) {
            val remainSec = (cooldownUntil - now) / 1000
            TaskRunState.set("ALL_TASKS", "COOLDOWN", "Cooling down for ${remainSec}s")
            Log.record(TAG, "⏳ 上次运行异常或超时取消，安全冷却中 (剩余 ${remainSec}秒)，跳过重复触发")
            return@coroutineScope
        }

        val startTime = System.currentTimeMillis()

        if (isFirst) {
            ApplicationHook.updateDay()
            resetCounters()
        }
        val initialFailures = failureCount.get()
        val initialCancellations = cancelledCount.get()

        try {
            Log.record(TAG, "🚀 开始执行任务流程；每轮按当前调度设置选择串行或并发")
            Notify.updateTaskProgress("调度器", "任务流程启动，共 ${taskList.size} 项")

            CustomSettings.loadForTaskRunner()
            val status = CustomSettings.getOnceDailyStatus(enableLog = true)

            // 执行多轮任务
            repeat(rounds) { roundIndex ->
                val round = roundIndex + 1
                executeRound(round, rounds, status)
            }

            if (CustomSettings.onlyOnceDaily.value) {
                TaskCommon.update()
                currentCoroutineContext().ensureActive()
                if (TaskCommon.IS_MODULE_SLEEP_TIME) {
                    Log.record(TAG, "💤 当前处于模块休眠时间，不设置 OnceDaily::Finished 标记")
                }
                val failures = failureCount.get() - initialFailures
                val cancellations = cancelledCount.get() - initialCancellations
                val marked = OnceDailyCompletion.markIfComplete(true, TaskCommon.IS_MODULE_SLEEP_TIME, failures, cancellations, com.mangi.taotaosign.hook.RequestManager.isCircuitOpen()) {
                    Status.setFlagToday("OnceDaily::Finished")
                }
                if (!marked && !TaskCommon.IS_MODULE_SLEEP_TIME) {
                    Log.record(TAG, "⚠️ 本轮有 ${failures} 项失败、${cancellations} 项取消或超时，不设置 OnceDaily::Finished 标记")
                }
            }

        } catch (e: CancellationException) {
            cancelledCount.incrementAndGet()
            cooldownUntil = System.currentTimeMillis() + 5 * 60 * 1000L // 异常取消冷却5分钟
            TaskRunState.set("ALL_TASKS", "COOLDOWN", "Cancelled; cooling down for 5 minutes")
            Log.record(TAG, "🚫 任务流程被取消，已开启 5 分钟冷却以保护账号")
            throw e
        } catch (e: Exception) {
            failureCount.incrementAndGet()
            cooldownUntil = System.currentTimeMillis() + 5 * 60 * 1000L // 异常冷却5分钟
            TaskRunState.set("ALL_TASKS", "COOLDOWN", "Execution failed; cooling down for 5 minutes")
            Log.printStackTrace(TAG, "任务流程异常，已开启 5 分钟冷却", e)
        } finally {
            printExecutionSummary(startTime, System.currentTimeMillis())
            val durSec = (System.currentTimeMillis() - startTime) / 1000
            val summaryText = "完成: ${successCount.get()} 成功, ${failureCount.get()} 失败, ${cancelledCount.get()} 取消, ${skippedCount.get()} 跳过 (耗时: ${durSec}秒)"
            Notify.finishAllTasks(summaryText)
            scheduleNext()
        }
    }

    /**
     * 执行一轮任务。默认串行；仅当用户开启并发时使用并发车道。
     */
    private suspend fun executeRound(round: Int, totalRounds: Int, status: CustomSettings.OnceDailyStatus) = coroutineScope {
        val roundStartTime = System.currentTimeMillis()

        // 1. 筛选本轮可用任务
        val d11Open = D11Season.isOpen()
        val enabledTasks = taskList.filter { task ->
            if (task.isEnable && task is D11Task && (!d11Open || !D11Task.hasEnabledOperation())) {
                Log.record(TAG, if (!d11Open) D11Season.OUTSIDE_WINDOW else D11Task.NO_OPERATIONS)
                return@filter false
            }
            task.isEnable && !CustomSettings.isOnceDailyBlackListed(task.getName(), status)
        }

        val excludedCount = taskList.count { it.isEnable } - enabledTasks.size
        if (excludedCount > 0) skippedCount.addAndGet(excludedCount)

        // 2. 排序：农场优先 -> 双11 -> 淘金币 -> 其他
        val sortedTasks = enabledTasks.sortedBy { task ->
            val name = task.getName() ?: ""
            when {
                name.contains("农场") || name.contains("Farm") -> 1
                name.contains("双11") || name.contains("D11") -> 2
                name.contains("金币") || name.contains("Coin") -> 3
                else -> 4
            }
        }

        Log.record(TAG, "🔄 [第 $round/$totalRounds 轮] 开始，共 ${sortedTasks.size} 个任务大类")

        // 3. 并发调度：按车道拆分，每个车道内部串行，车道之间同时进行
        if (BaseModel.enableParallelScheduling.value) {
            val lanes = splitIntoParallelLanes(sortedTasks)
            if (lanes.size > 1) {
                Log.record(TAG, "🔀 并发调度已开启：共 ${lanes.size} 条车道同时进行")
                lanes.forEachIndexed { idx, lane ->
                    Log.record(TAG, "   车道 ${idx + 1}: ${lane.joinToString(" → ") { it.getName() ?: "未知" }}")
                }
                // 车道属于本轮 coroutineScope；未处理异常或取消会传播给同轮车道。
                val laneJobs = lanes.mapIndexed { idx, lane ->
                    async {
                        runLane(idx + 1, lane, round)
                    }
                }
                laneJobs.awaitAll()

                val roundTime = System.currentTimeMillis() - roundStartTime
                Log.record(TAG, "✅ [第 $round/$totalRounds 轮] 结束(并发)，耗时: ${roundTime}ms")
                return@coroutineScope
            }
            Log.record(TAG, "⚠️ 并发车道只解析出 1 条，回退为串行执行")
        }

        // 4. 默认路径：严格串行执行各任务大类
        for ((idx, task) in sortedTasks.withIndex()) {
            if (com.mangi.taotaosign.hook.RequestManager.isCircuitOpen()) break
            val completed = executeSingleTask(task, round)

            // B3 & B4. 任务大类切换间增加 10~25 秒随机停顿，消除并发拥堵与风控集中度
            if (TaskDelayPolicy.shouldWaitAfter(completed, idx < sortedTasks.size - 1)) {
                TaskDelays.waitBetween(category = true, minimumMs = 10_000L)
            }
        }

        val roundTime = System.currentTimeMillis() - roundStartTime
        Log.record(TAG, "✅ [第 $round/$totalRounds 轮] 结束，耗时: ${roundTime}ms")
    }

    /**
     * 按「并发车道划分」把任务大类拆成多条车道。
     *
     * 配置格式：用 | 分隔车道，车道内用 , 分隔板块关键词（农场 / 双11 / 金币 / 其他）。
     * 未在配置里出现的板块自动归入「其他」车道，因此不会漏跑。
     */
    private fun splitIntoParallelLanes(tasks: List<ModelTask>): List<List<ModelTask>> {
        val raw = BaseModel.parallelLanes.value ?: ""
        val laneDefs = raw.split('|')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (laneDefs.isEmpty()) return listOf(tasks) // 配置为空 → 不并发

        // 每个板块归到第一个匹配的车道；没匹配到的进「其他」车道
        val laneBuckets = LinkedHashMap<Int, MutableList<ModelTask>>()
        val overflow = mutableListOf<ModelTask>()

        for (task in tasks) {
            val name = task.getName() ?: ""
            var assigned = -1
            for ((idx, def) in laneDefs.withIndex()) {
                val keys = def.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                val hit = keys.any { key ->
                    when (key.lowercase()) {
                        "农场", "farm" -> name.contains("农场") || name.contains("Farm")
                        "双11", "d11" -> name.contains("双11") || name.contains("D11")
                        "金币", "coin" -> name.contains("金币") || name.contains("Coin")
                        "其他", "other" -> true
                        else -> name.contains(key, ignoreCase = true)
                    }
                }
                if (hit) {
                    assigned = idx
                    break
                }
            }
            if (assigned >= 0) {
                laneBuckets.getOrPut(assigned) { mutableListOf() }.add(task)
            } else {
                overflow.add(task)
            }
        }

        // 保持车道顺序；未分配的板块追加到末尾的车道（与「其他」串行，不另开一条）
        val result = laneBuckets.toSortedMap().values.map { it.toList() }.toMutableList()
        if (overflow.isNotEmpty()) {
            if (result.isEmpty()) result.add(overflow) else result[result.size - 1] = result[result.size - 1] + overflow
        }
        return result.filter { it.isNotEmpty() }
    }

    /** 在一条车道内串行执行任务（一个做完再下一个） */
    private suspend fun runLane(laneIndex: Int, laneTasks: List<ModelTask>, round: Int) {
        for ((idx, task) in laneTasks.withIndex()) {
            if (com.mangi.taotaosign.hook.RequestManager.isCircuitOpen()) return
            if (AsacManager.latestAsac.isBlank()) {
                Log.record(TAG, "⚠️ [车道$laneIndex] ASAC 失效，跳过剩余任务")
                return
            }
            val completed = executeSingleTask(task, round)
            if (TaskDelayPolicy.shouldWaitAfter(completed, idx < laneTasks.size - 1)) {
                TaskDelays.waitBetween(category = true, minimumMs = 8_000L)
            }
        }
    }

    /**
     * 执行单个任务并等待结束
     */
    private suspend fun executeSingleTask(task: ModelTask, round: Int): Boolean {
        val stateId = taskStateId(task.getName() ?: "")
        TaskRunState.set(stateId, "RUNNING", "Task starting")
        val taskName = task.getName() ?: "未知任务"
        val taskId = "$taskName-R$round"
        val startTime = System.currentTimeMillis()

        if (AsacManager.latestAsac.isBlank()) {
            failureCount.incrementAndGet()
            TaskRunState.set(stateId, "FAILED", "ASAC missing; task not sent")
            Log.record(TAG, "⚠️ ASAC 在任务大类切换前失效，$taskId 未执行（计入失败）；请重新打开淘宝活动页以恢复真实会话")
            return false
        }

        var completed = false
        try {
            Log.record(TAG, "▶️ 启动: $taskId")
            Notify.updateTaskProgress(taskName, "第 $round 轮运行中...")

            val result = withTimeout(DEFAULT_TASK_TIMEOUT) {
                val job = task.startTaskWithResult(force = false, rounds = 1)
                awaitTaskCleanup(job) { task.stopTask() }
                job.await()
            }

            val time = System.currentTimeMillis() - startTime
            if (com.mangi.taotaosign.hook.RequestManager.isCircuitOpen()) {
                failureCount.incrementAndGet()
                TaskRunState.set(stateId, "FAILED", "Request failure circuit open")
                Log.error(TAG, "Task stopped after consecutive request failures: $taskId")
                return false
            }
            // join() 不会抛任务内异常（已在 ModelTask 内吞掉），必须读任务自身状态，
            // 否则"被跳过"和"内部全失败"都会被记成成功。
            when (result) {
                ModelTask.StartResult.SKIPPED -> {
                    skippedCount.incrementAndGet()
                    TaskRunState.set(stateId, "IDLE", task.lastSkipReason)
                    Log.record(TAG, "跳过: $taskId (${task.lastSkipReason})")
                }
                ModelTask.StartResult.DISABLED -> {
                    skippedCount.incrementAndGet()
                    TaskRunState.set(stateId, "IDLE", "Task disabled")
                    Log.record(TAG, "⏭️ 跳过: $taskId (用户已关闭)")
                }
                ModelTask.StartResult.CONDITIONS_UNMET, ModelTask.StartResult.ALREADY_RUNNING, ModelTask.StartResult.CANCELLED -> {
                    failureCount.incrementAndGet()
                    val reason = when (result) {
                        ModelTask.StartResult.CONDITIONS_UNMET -> "条件不满足"
                        ModelTask.StartResult.ALREADY_RUNNING -> "任务已在运行"
                        else -> "任务已取消"
                    }
                    TaskRunState.set(stateId, "FAILED", reason)
                    Log.record(TAG, "⚠️ 未执行: $taskId ($reason)，计入失败")
                }
                ModelTask.StartResult.FAILED -> {
                    failureCount.incrementAndGet()
                    TaskRunState.set(stateId, "FAILED", "Task failed: ${task.lastRunError?.message}")
                    Log.error(TAG, "❌ 失败: $taskId (${task.lastRunError?.message})")
                }
                ModelTask.StartResult.COMPLETED -> {
                    completed = true
                    successCount.incrementAndGet()
                    taskExecutionTimes[taskId] = time
                    TaskRunState.set(stateId, "IDLE", "Task finished")
                    Log.record(TAG, "✅ 完成: $taskId (耗时: ${time}ms)")
                }
            }

        } catch (e: TimeoutCancellationException) {
            val time = System.currentTimeMillis() - startTime
            cancelledCount.incrementAndGet()
            cooldownUntil = System.currentTimeMillis() + 5 * 60 * 1000L
            TaskRunState.set(stateId, "COOLDOWN", "Timed out; cooling down for 5 minutes")
            Log.error(TAG, "⏰ 超时取消: $taskId (${time}ms > ${DEFAULT_TASK_TIMEOUT}ms)，已设置5分钟冷却")
        } catch (e: CancellationException) {
            TaskRunState.set(stateId, "COOLDOWN", "Cancelled; cooling down for 5 minutes")
            throw e
        } catch (e: Exception) {
            val time = System.currentTimeMillis() - startTime
            failureCount.incrementAndGet()
            TaskRunState.set(stateId, "FAILED", "Task failed: ${e.message}")
            Log.error(TAG, "❌ 失败: $taskId (${e.message})")
        }
        return completed
    }

    private fun scheduleNext() {
        try {
            ApplicationHook.scheduleNextExecutionInternal(ApplicationHook.lastExecTime)
            Log.record(TAG, "ℹ️ 旧间隔调度已移除，本次未安排下一次间隔执行")
        } catch (e: Exception) {
            Log.printStackTrace(TAG, "调度失败", e)
        }
    }

    private fun taskStateId(taskName: String): String = when {
        taskName.contains("farm", ignoreCase = true) || taskName.contains("农场") -> "FARM_TASK"
        taskName.contains("coin", ignoreCase = true) || taskName.contains("金币") -> "COIN_TASK"
        taskName.contains("d11", ignoreCase = true) || taskName.contains("双11") -> "D11_TASK"
        else -> taskName
    }

    private fun resetCounters() {
        successCount.set(0)
        failureCount.set(0)
        cancelledCount.set(0)
        skippedCount.set(0)
        taskExecutionTimes.clear()
    }

    @SuppressLint("DefaultLocale")
    private fun printExecutionSummary(startTime: Long, endTime: Long) {
        val totalTime = endTime - startTime
        val avgTime = if (taskExecutionTimes.isNotEmpty()) taskExecutionTimes.values.average() else 0.0

        Log.record(TAG, "📈 === 执行统计 ===")
        Log.record(TAG, "⏱️ 总耗时: ${totalTime}ms")
        Log.record(TAG, "✅ 成功: ${successCount.get()} | ❌ 失败: ${failureCount.get()} | 🚫 取消/超时: ${cancelledCount.get()} | ⏭️ 跳过: ${skippedCount.get()}")
        if (taskExecutionTimes.isNotEmpty()) {
            Log.record(TAG, "⚡ 平均耗时: %.0fms".format(avgTime))
        }

        val nextTime = ApplicationHook.nextExecutionTime
        if (nextTime > 0) {
            Log.record(TAG, "📅 下次: ${TimeUtil.getCommonDate(nextTime)}")
        }
        Log.record(TAG, "============================")
    }
}
