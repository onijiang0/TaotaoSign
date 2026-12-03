package com.mangi.taotaosign.task.customTasks

import com.mangi.taotaosign.task.CoinTask
import com.mangi.taotaosign.task.CoroutineTaskRunner
import com.mangi.taotaosign.task.D11Task
import com.mangi.taotaosign.task.D11BoundTask
import com.mangi.taotaosign.task.FarmTask
import com.mangi.taotaosign.task.TaskRunState
import com.mangi.taotaosign.task.TaskRunnerAdapter
import com.mangi.taotaosign.task.SelectedActivityRunner
import com.mangi.taotaosign.hook.RequestManager
import com.mangi.taotaosign.util.GlobalThreadPools
import com.mangi.taotaosign.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/** One-shot task entry point. Manual runs bypass automatic enable switches, but share admission/cooldown. */
object ManualTask {
    private const val TAG = "ManualTask"

    val isManualRunning: Boolean
        get() = TaskRunState.activeRun() == "MANUAL_TASKS"

    /** Start a single manual request and return null only after it has been admitted. */
    @JvmStatic
    fun start(tasks: List<CustomTask>, bound: D11BoundTask? = null): String? {
        if (tasks.any { it == CustomTask.D11_SINGLE_GOODS || it == CustomTask.D11_SINGLE_WANDER || it == CustomTask.D11_SINGLE_SELECTED || it == CustomTask.COIN_SINGLE_SELECTED || it == CustomTask.FARM_SINGLE_SELECTED } && (bound == null || tasks.size != 1))
            return reject(tasks, "FAILED", "请重新查询任务后从列表启动")
        val rejection = validate(tasks)
        if (rejection != null) return reject(tasks, "FAILED", rejection)

        if (System.currentTimeMillis() < CoroutineTaskRunner.cooldownUntil) {
            return reject(tasks, "COOLDOWN", "Cooling down until ${CoroutineTaskRunner.cooldownUntil}; please retry later")
        }
        if (tasks == listOf(CustomTask.ALL_TASKS)) {
            val reason = TaskRunnerAdapter().requestRun(true, null)
            return if (reason == null) null else reject(tasks, "FAILED", reason)
        }
        val startError = TaskRunState.startJob("MANUAL_TASKS", "Manual task sequence starting", onStopped = { cause ->
            tasks.forEach { TaskRunState.setIfRunning(it.name, "FAILED", "Task stopped: ${cause.message ?: cause.javaClass.simpleName}") }
        }) {
            RequestManager.resetOffline()
            tasks.forEach { TaskRunState.set(it.name, "RUNNING", "Starting: ${it.displayName}") }
            GlobalThreadPools.execute { executeReserved(tasks, bound) }
        }
        return if (startError == null) null else reject(tasks, "FAILED", startError)
    }

    private fun reject(tasks: List<CustomTask>, state: String, message: String): String {
        tasks.forEach { TaskRunState.setUnlessRunning(it.name, state, message) }
        return message
    }

    @JvmStatic
    @JvmOverloads
    fun runSingle(task: CustomTask, extraParams: Map<String, Any> = emptyMap()) {
        GlobalThreadPools.execute { run(listOf(task), extraParams) }
    }

    @JvmStatic
    fun runSingleSync(tasks: List<CustomTask>, extraParams: Map<String, Any> = emptyMap()) {
        runBlocking { run(tasks, extraParams) }
    }

    suspend fun run(tasks: List<CustomTask>, extraParams: Map<String, Any> = emptyMap()) {
        val rejection = validate(tasks)
        if (rejection != null) {
            tasks.forEach { TaskRunState.setUnlessRunning(it.name, "FAILED", rejection) }
            Log.record(TAG, rejection)
            return
        }
        if (tasks == listOf(CustomTask.ALL_TASKS)) {
            TaskRunnerAdapter().requestRun(true, null)?.let { Log.record(TAG, it) }
            return
        }
        if (System.currentTimeMillis() < CoroutineTaskRunner.cooldownUntil) {
            val message = "Cooling down until ${CoroutineTaskRunner.cooldownUntil}; please retry later"
            tasks.forEach { TaskRunState.setUnlessRunning(it.name, "COOLDOWN", message) }
            Log.record(TAG, message)
            return
        }
        if (!TaskRunState.tryStart("MANUAL_TASKS", "Manual task sequence starting")) {
            val message = "Another task is already running (${TaskRunState.activeRun()})"
            tasks.forEach { TaskRunState.setUnlessRunning(it.name, "COOLDOWN", message) }
            Log.record(TAG, message)
            return
        }
        try {
            RequestManager.resetOffline()
            executeReserved(tasks, null)
        } finally {
            TaskRunState.finishRun("MANUAL_TASKS", true, "Manual task sequence finished")
        }
    }

    private suspend fun D11Task.runEnabledManual() {
        enableField.setObjectValue(true)
        run()
    }

    private suspend fun executeReserved(tasks: List<CustomTask>, bound: D11BoundTask?) {
        var failed = false
        try {
            withContext(Dispatchers.IO) {
                Log.record(TAG, "Starting manual task sequence (${tasks.size} items)")
                for (task in tasks) {
                    if (RequestManager.isCircuitOpen()) {
                        failed = true
                        TaskRunState.setIfRunning(task.name, "FAILED", "Request failure circuit open")
                        break
                    }
                    val isD11 = task in setOf(CustomTask.D11_TASK, CustomTask.D11_SINGLE_GOODS,
                        CustomTask.D11_SINGLE_WANDER, CustomTask.D11_SINGLE_SELECTED)
                    if (isD11) {
                        val reason = when {
                            !com.mangi.taotaosign.task.D11Season.isOpen() -> com.mangi.taotaosign.task.D11Season.OUTSIDE_WINDOW
                            com.mangi.taotaosign.model.Model.getModel(D11Task::class.java)?.isEnable != true -> "双11总开关已关闭，已跳过"
                            !D11Task.hasEnabledOperation() -> D11Task.NO_OPERATIONS
                            task != CustomTask.D11_TASK && !D11Task.d11Do.value -> "双11仅盘点，已跳过单项执行"
                            else -> null
                        }
                        if (reason != null) {
                            TaskRunState.set(task.name, "IDLE", reason)
                            Log.record(TAG, reason)
                            continue
                        }
                    }
                    TaskRunState.set(task.name, "RUNNING", "Running: ${task.displayName}")
                    try {
                        when (task) {
                            CustomTask.FARM_RABBIT -> FarmTask().execRabbitReward()
                            CustomTask.FARM_NOVEL -> FarmTask().execNovelTask()
                            CustomTask.FARM_TASK -> FarmTask().run()
                            CustomTask.COIN_TASK -> CoinTask().run()
                            CustomTask.D11_TASK -> D11Task().runEnabledManual()
                            CustomTask.D11_SINGLE_GOODS -> D11Task(singleTitle = "好物沉浸看", bound = requireNotNull(bound)).runEnabledManual()
                            CustomTask.D11_SINGLE_WANDER -> D11Task(singleTitle = "好物随心逛", bound = requireNotNull(bound)).runEnabledManual()
                            CustomTask.D11_SINGLE_SELECTED -> D11Task(singleTitle = requireNotNull(bound).title, bound = bound).runEnabledManual()
                            CustomTask.COIN_SINGLE_SELECTED -> SelectedActivityRunner.run("coin", requireNotNull(bound))
                            CustomTask.FARM_SINGLE_SELECTED -> SelectedActivityRunner.run("farm", requireNotNull(bound))
                            CustomTask.ALL_TASKS -> error("ALL_TASKS must use TaskRunnerAdapter")
                        }
                        if (RequestManager.isCircuitOpen()) {
                            failed = true
                            tasks.forEach { TaskRunState.setIfRunning(it.name, "FAILED", "Request failure circuit open") }
                            Log.record(TAG, "Stopped after consecutive request failures: ${task.displayName}")
                            break
                        }
                        TaskRunState.set(task.name, "IDLE", "Finished: ${task.displayName}")
                        Log.record(TAG, "Finished: ${task.displayName}")
                    } catch (e: D11Task.NoActivity) {
                        TaskRunState.set(task.name, "IDLE", e.message.orEmpty())
                        Log.record(TAG, e.message.orEmpty())
                    } catch (e: CancellationException) {
                        TaskRunState.set(task.name, "FAILED", "Task cancelled")
                        throw e
                    } catch (t: Throwable) {
                        failed = true
                        TaskRunState.set(task.name, "FAILED", "Failed: ${t.message ?: t.javaClass.simpleName}")
                        Log.record(TAG, "Failed: ${task.displayName}: ${t.message}")
                        Log.printStackTrace(TAG, t)
                    }
                }
                Log.record(TAG, "Manual task sequence finished")
            }
            if (failed) TaskRunState.set("MANUAL_TASKS", "FAILED", "Manual task sequence failed")
        } catch (t: Throwable) {
            tasks.forEach { TaskRunState.setIfRunning(it.name, "FAILED", "Task stopped: ${t.message ?: t.javaClass.simpleName}") }
            TaskRunState.set("MANUAL_TASKS", "FAILED", "Manual task sequence stopped: ${t.message ?: t.javaClass.simpleName}")
            throw t
        }
    }

    private fun validate(tasks: List<CustomTask>): String? {
        if (tasks.isEmpty()) return "No task selected"
        return CoroutineTaskRunner.sessionRejection()
    }
}
