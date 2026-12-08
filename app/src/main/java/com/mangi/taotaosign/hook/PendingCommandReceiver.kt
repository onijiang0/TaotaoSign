package com.mangi.taotaosign.hook

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.ResultReceiver
import com.mangi.taotaosign.task.PendingManagement
import com.mangi.taotaosign.util.HostCommandReply
import com.mangi.taotaosign.util.PendingCommand
import java.io.File
import org.json.JSONArray

/** Registered separately with a signature permission: never attach this to the public command filter. */
internal class PendingCommandReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        val reply = intent.getParcelableExtra<ResultReceiver>(HostCommandReply.RECEIVER) ?: return
        val id = intent.getStringExtra(HostCommandReply.REQUEST_ID) ?: return
        val operation = intent.getStringExtra(PendingCommand.OPERATION)
        if (operation == "fake-jump-test") {
            if (!fakeJumpTestBusy.compareAndSet(false, true)) {
                HostCommandReply.send(reply, id, Activity.RESULT_CANCELED, "已有虚假跳转测试正在进行")
                return
            }
            val pending = goAsync()
            val targetUri = intent.getStringExtra(PendingCommand.RECORD_ID).orEmpty()
                .ifBlank { "alipays://platformapi/startapp?appId=20000067" }
            try {
                Thread({
                    try {
                        val res = kotlinx.coroutines.runBlocking {
                            com.mangi.taotaosign.util.ActivityJumpHelper.runFakeJumpSelfTest(
                                targetUri = targetUri,
                                stayDurationMs = 1500L
                            )
                        }
                        HostCommandReply.send(
                            reply,
                            id,
                            if (res.ok) Activity.RESULT_OK else Activity.RESULT_CANCELED,
                            res.summary
                        )
                    } catch (t: Throwable) {
                        HostCommandReply.send(
                            reply,
                            id,
                            Activity.RESULT_CANCELED,
                            "测试失败：${t.message ?: t.javaClass.simpleName}"
                        )
                    } finally {
                        fakeJumpTestBusy.set(false)
                        pending.finish()
                    }
                }, "TTS-fake-jump-test").start()
            } catch (_: Throwable) {
                fakeJumpTestBusy.set(false)
                pending.finish()
                HostCommandReply.send(reply, id, Activity.RESULT_CANCELED, "测试失败：无法启动测试线程")
            }
            return
        }
        if (operation == "coin-list" || operation == "farm-list") {
            if (!listBusy.compareAndSet(false, true)) {
                HostCommandReply.send(reply, id, Activity.RESULT_CANCELED, "已有任务列表查询正在进行")
                return
            }
            val pending = goAsync()
            try {
                Thread({
                    try {
                        val result = ActivityTaskQueries.read(if (operation == "coin-list") "coin" else "farm")
                        HostCommandReply.send(reply, id, if (result.first) Activity.RESULT_OK else Activity.RESULT_CANCELED, result.second)
                    } catch (_: Throwable) {
                        HostCommandReply.send(reply, id, Activity.RESULT_CANCELED, "查询失败：宿主请求异常")
                    } finally { listBusy.set(false); pending.finish() }
                }, "TTS-activity-list").start()
            } catch (_: Throwable) {
                listBusy.set(false)
                pending.finish()
                HostCommandReply.send(reply, id, Activity.RESULT_CANCELED, "查询失败：无法启动查询")
            }
            return
        }
        var code = Activity.RESULT_CANCELED
        val data = try {
            val manager = PendingManagement(File(context.filesDir, "pending-settlements"))
            when (operation) {
                "list" -> {
                    val account = ApplicationHook.classLoader?.let { HookUtil.getUserId(it) }.orEmpty()
                    val bound = account.takeIf { it.isNotBlank() && it == com.mangi.taotaosign.util.maps.UserMap.currentUid }.orEmpty()
                    JSONArray(manager.listForAccount(bound)).toString().also { code = Activity.RESULT_OK }
                }
                "evidence" -> {
                    val loader = ApplicationHook.classLoader
                    val account = loader?.let { AccountProbe.consistentUser(it) }.orEmpty()
                    synchronized(com.mangi.taotaosign.util.maps.UserMap) {
                        val users = com.mangi.taotaosign.util.maps.UserMap
                        val generation = users.accountGeneration
                        if (account.isBlank() || account != users.currentUid) {
                            "账号未确认，请在淘宝打开当前账号后重试"
                        } else {
                            val store = com.mangi.taotaosign.task.SettlementEvidenceStore(File(context.filesDir, "settlement-evidence"))
                            val records = store.list(account).map { it.display() }
                            if (users.accountGeneration != generation || loader == null || AccountProbe.consistentUser(loader) != account)
                                "账号状态已变化，请重新查询"
                            else JSONArray(records).toString().also { code = Activity.RESULT_OK }
                        }
                    }
                }
                "release" -> {
                    val target = intent.getStringExtra(PendingCommand.RECORD_ID).orEmpty()
                    val account = ApplicationHook.classLoader?.let { HookUtil.getUserId(it) }.orEmpty()
                    if (account.isNotBlank() && account == com.mangi.taotaosign.util.maps.UserMap.currentUid) {
                        // 先删标记，再尽力清理关联的当日 flag。
                        // 旧实现把清 flag 当成删除的前置条件，带 coinFlag 的记录一旦清不掉 flag
                        // 就永远释放不了（表现为列表里点了"解除"但记录还在、任务继续被卡）。
                        val released = manager.releaseForBoundAccount(target, account) { flag ->
                            try { com.mangi.taotaosign.data.Status.removeFlagTodayVerified(flag, account) } catch (_: Throwable) { true }
                        }
                        if (released) {
                            code = Activity.RESULT_OK
                            "记录已解除；这不代表奖励未到账"
                        } else "未解除：任务运行中、账号归属无法确认，或记录已不存在"
                    } else "未解除：账号未确认，请在淘宝打开当前账号后重试"
                }
                else -> "未知操作"
            }
        } catch (_: Exception) { "待核实记录操作失败，请检查宿主存储" }
        HostCommandReply.send(reply, id, code, data)
    }

    companion object {
        private val listBusy = java.util.concurrent.atomic.AtomicBoolean(false)
        private val fakeJumpTestBusy = java.util.concurrent.atomic.AtomicBoolean(false)
    }
}
