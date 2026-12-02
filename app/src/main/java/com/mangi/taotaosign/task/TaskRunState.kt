package com.mangi.taotaosign.task

import org.json.JSONObject
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** A separately scoped task must finish its cancellation cleanup before admission is released. */
internal suspend fun awaitTaskCleanup(job: Job, stop: () -> Unit) {
    try {
        job.join()
    } catch (cancelled: CancellationException) {
        job.cancel()
        try {
            stop()
        } finally {
            withContext(NonCancellable) { job.join() }
        }
        throw cancelled
    }
}

/** Shared admission lock and last visible state for automatic and manual task entry points. */
object TaskRunState {
    private val admissionLock = Any()
    private var activeRunId: String? = null
    private var activeAccount: String? = null
    private var activeAccountGeneration: Long = -1
    private val states = ConcurrentHashMap<String, TaskRunStatus>()

    data class TaskRunStatus(val state: String, val message: String, val updatedAt: Long)

    fun tryStart(runId: String, message: String = "Starting"): Boolean = synchronized(admissionLock) {
        if (activeRunId != null) return false
        activeRunId = runId
        activeAccount = com.mangi.taotaosign.util.maps.UserMap.currentUid
        activeAccountGeneration = com.mangi.taotaosign.util.maps.UserMap.accountGeneration
        set(runId, "RUNNING", message)
        true
    }

    fun set(taskId: String, state: String, message: String) {
        states[taskId] = TaskRunStatus(state, message, System.currentTimeMillis())
    }

    /** A rejected duplicate must not hide the state of the task already running. */
    fun setUnlessRunning(taskId: String, state: String, message: String) {
        states.compute(taskId) { _, old ->
            if (old?.state == "RUNNING") old
            else TaskRunStatus(state, message, System.currentTimeMillis())
        }
    }

    fun setIfRunning(taskId: String, state: String, message: String) {
        states.computeIfPresent(taskId) { _, old ->
            if (old.state == "RUNNING") TaskRunStatus(state, message, System.currentTimeMillis()) else old
        }
    }

    /** Own the admission until the submitted job really completes, even if it never starts. */
    fun startJob(runId: String, message: String, onStopped: (Throwable) -> Unit = {}, submit: () -> Job): String? {
        if (!tryStart(runId, message)) return "Another task is already running (${activeRun()})"
        val job = try {
            submit()
        } catch (t: Throwable) {
            val reason = "Task submission failed: ${t.message ?: t.javaClass.simpleName}"
            try { onStopped(t) } finally { finishRun(runId, false, reason) }
            if (t is Error) throw t
            return reason
        }
        job.invokeOnCompletion { cause ->
            try {
                if (cause != null) onStopped(cause)
            } finally {
                finishRun(runId, cause == null, if (cause == null) "Task finished" else "Task stopped: ${cause.message ?: cause.javaClass.simpleName}")
            }
        }
        return if (job.isCancelled) "Task was cancelled" else null
    }

    /** Release the global lock without erasing a more specific failure/cooldown status. */
    fun finishRun(runId: String, succeeded: Boolean, message: String) = synchronized(admissionLock) {
        val current = states[runId]
        if (current?.state == "RUNNING") set(runId, if (succeeded) "IDLE" else "FAILED", message)
        if (activeRunId == runId) { activeRunId = null; activeAccount = null; activeAccountGeneration = -1 }
    }

    fun isRunning(): Boolean = synchronized(admissionLock) { activeRunId != null }

    /** Reserve the same admission slot used by tasks while maintenance runs. */
    fun runIfIdle(action: () -> Boolean): Boolean {
        val runId = "maintenance:${java.util.UUID.randomUUID()}"
        if (!tryStart(runId, "Pending-record maintenance")) return false
        return try { action() } finally { finishRun(runId, true, "Maintenance finished") }
    }

    fun activeRun(): String? = synchronized(admissionLock) { activeRunId }

    /** A running task must not write status into an account selected after it began. */
    fun allowsAccount(account: String): Boolean = synchronized(admissionLock) {
        activeRunId == null || (activeAccount != null && activeAccount == account &&
            activeAccountGeneration == com.mangi.taotaosign.util.maps.UserMap.accountGeneration)
    }

    fun snapshot(): Map<String, TaskRunStatus> = states.toMap()

    fun snapshotJson(): String = JSONObject().apply {
        snapshot().toSortedMap().forEach { (id, status) ->
            put(id, JSONObject()
                .put("state", status.state)
                .put("message", status.message)
                .put("updatedAt", status.updatedAt))
        }
    }.toString()
}
