package com.mangi.taotaosign.task;

import java.util.Arrays;
import java.util.List;

import com.mangi.taotaosign.model.BaseModel;
import com.mangi.taotaosign.model.Model;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.CoroutineContext;
import kotlin.coroutines.EmptyCoroutineContext;
import kotlinx.coroutines.BuildersKt;
import kotlinx.coroutines.CoroutineScope;
import kotlinx.coroutines.CoroutineStart;
import kotlinx.coroutines.Dispatchers;
import kotlinx.coroutines.GlobalScope;
import kotlinx.coroutines.Job;

/**
 * TaskRunner适配器类
 * <p>
 * 为Java代码提供更友好的CoroutineTaskRunner调用方式
 * 适配了新的 suspend run 方法和 Job 管理机制
 */
public class TaskRunnerAdapter {

    private final CoroutineTaskRunner coroutineTaskRunner;

    // 用于追踪当前运行的任务 Job，以便执行 stop()
    private Job currentJob = null;

    /**
     * 全局唯一执行 Job。
     * 旧实现每次 {@code new TaskRunnerAdapter()} 都各自持有一个 currentJob，
     * 而调用点（冷启动延迟 / 前台唤醒 / 手动触发 / 定时调度 / 广播）全是新实例，
     * stop() 只能取消自己那把 → 多个 Runner 并发跑同一批任务（重复请求、被风控）。
     */
    private static volatile Job sGlobalJob = null;
    private static final Object GLOBAL_LOCK = new Object();

    /**
     * 构造函数 - 使用所有已注册的模型
     */
    public TaskRunnerAdapter() {
        List<Model> modelList = Arrays.asList(Model.getModelArray());
        this.coroutineTaskRunner = new CoroutineTaskRunner(modelList);
    }

    /**
     * 构造函数 - 使用指定的模型列表
     */
    public TaskRunnerAdapter(List<Model> models) {
        this.coroutineTaskRunner = new CoroutineTaskRunner(models);
    }

    /**
     * 执行任务 - 简化版本
     */
    public void run() {
        // Mode参数现在已废弃，新版Runner内部自动处理并发
        run(true, null);
    }

    /**
     * 执行任务 - 兼容旧接口
     * @param mode 该参数已被忽略，新版Runner使用内部并发控制
     */
    public void run(boolean isFirst, ModelTask.TaskExecutionMode mode) {
        run(isFirst, mode, BaseModel.Companion.getTaskExecutionRounds().getValue());
    }

    /**
     * 执行任务 - 包含轮数参数（主方法）
     */
    public void run(boolean isFirst, ModelTask.TaskExecutionMode mode, int rounds) {
        String reason = requestRun(isFirst, mode, rounds);
        if (reason != null) com.mangi.taotaosign.util.Log.record("TaskRunnerAdapter", "Task start rejected: " + reason);
    }

    public boolean tryRun(boolean isFirst, ModelTask.TaskExecutionMode mode, int rounds) {
        return requestRun(isFirst, mode, rounds) == null;
    }

    /** Return null when admitted, otherwise the concrete reason for rejection. */
    public String requestRun(boolean isFirst, ModelTask.TaskExecutionMode mode, int rounds) {
        synchronized (GLOBAL_LOCK) {
            // 全局互斥：已经有一轮在跑就直接放弃本次触发（不打断进行中的任务）
            if (sGlobalJob != null && sGlobalJob.isActive()) {
                com.mangi.taotaosign.util.Log.record(
                        "TaskRunnerAdapter",
                        "⏸ 已有任务流程在执行中，忽略本次触发 (" + System.identityHashCode(this) + ")");
                return "Another task is already running";
            }
            if (TaskRunState.INSTANCE.isRunning()) {
                return "Another task is already running (" + TaskRunState.INSTANCE.activeRun() + ")";
            }
            String preflight = CoroutineTaskRunner.Companion.startRejection();
            if (preflight != null) {
                String state = System.currentTimeMillis() < CoroutineTaskRunner.Companion.getCooldownUntil() ? "COOLDOWN" : "FAILED";
                TaskRunState.INSTANCE.setUnlessRunning("ALL_TASKS", state, preflight);
                return preflight;
            }
            if (!TaskRunState.INSTANCE.tryStart("ALL_TASKS", "Automatic task sequence started")) {
                com.mangi.taotaosign.util.Log.record("TaskRunnerAdapter", "Task start rejected: another manual or automatic run is active");
                return "Another task is already running (" + TaskRunState.INSTANCE.activeRun() + ")";
            }
            com.mangi.taotaosign.hook.RequestManager.INSTANCE.resetOffline();
            // 使用 Kotlin 的 BuildersKt 在 Java 中启动协程
            // 相当于 Kotlin 的: currentJob = GlobalScope.launch(Dispatchers.Default) { runner.run(...) }
            try {
                this.currentJob = BuildersKt.launch(
                        GlobalScope.INSTANCE,
                        Dispatchers.getDefault(),
                        CoroutineStart.DEFAULT,
                        (scope, continuation) -> coroutineTaskRunner.run(isFirst, rounds, continuation)
                );
            } catch (Throwable failure) {
                String reason = "Task submission failed: " + failure.getMessage();
                TaskRunState.INSTANCE.finishRun("ALL_TASKS", false, reason);
                if (failure instanceof Error) throw (Error) failure;
                return reason;
            }
            sGlobalJob = this.currentJob;
            final Job launchedJob = this.currentJob;
            launchedJob.invokeOnCompletion(cause -> {
                TaskRunState.INSTANCE.finishRun(
                        "ALL_TASKS",
                        cause == null,
                        cause == null ? "Automatic task sequence finished" : "Automatic task sequence failed: " + cause.getMessage()
                );
                synchronized (GLOBAL_LOCK) {
                    if (sGlobalJob == launchedJob) sGlobalJob = null;
                }
                return Unit.INSTANCE;
            });
            return null;
        }
    }

    public String requestRun(boolean isFirst, ModelTask.TaskExecutionMode mode) {
        return requestRun(isFirst, mode, BaseModel.Companion.getTaskExecutionRounds().getValue());
    }

    public boolean tryRun(boolean isFirst, ModelTask.TaskExecutionMode mode) {
        return tryRun(isFirst, mode, BaseModel.Companion.getTaskExecutionRounds().getValue());
    }

    public static boolean isRunning() {
        return TaskRunState.INSTANCE.isRunning();
    }

    /**
     * 停止任务执行器
     */
    public void stop() {
        synchronized (GLOBAL_LOCK) {
            Job job = sGlobalJob != null ? sGlobalJob : currentJob;
            if (job != null && job.isActive()) {
                job.cancel(null); // 取消协程
            }
            if (sGlobalJob == job) sGlobalJob = null;
            currentJob = null;
        }
    }

    /**
     * 静态方法：快速执行所有任务
     */
    public static void runAllTasks() {
        runAllTasks(null);
    }

    /**
     * 静态方法：使用指定模式执行所有任务
     */
    public static void runAllTasks(ModelTask.TaskExecutionMode mode) {
        new TaskRunnerAdapter().run(true, mode);
    }
}
