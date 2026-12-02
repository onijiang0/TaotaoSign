package com.mangi.taotaosign.util

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.mangi.taotaosign.hook.Toast
import com.mangi.taotaosign.model.BaseModel
import kotlin.concurrent.Volatile

@SuppressLint("StaticFieldLeak")
object Notify {
    private val TAG: String = Notify::class.java.simpleName

    @SuppressLint("StaticFieldLeak")
    var context: Context? = null
    private const val NOTIFICATION_ID = 99
    private const val ERROR_NOTIFICATION_ID = 98
    private const val CHANNEL_ID = "com.mangi.taotaosign.NOTIFY_CHANNEL"
    private var mNotifyManager: NotificationManager? = null

    @SuppressLint("StaticFieldLeak")
    private var builder: NotificationCompat.Builder? = null

    @Volatile
    private var isNotificationStarted = false

    private var lastUpdateTime: Long = 0
    private var nextExecTimeCache: Long = 0
    private var titleText: String? = ""
    private var contentText = ""

    private fun checkPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                Log.error(TAG, "Missing POST_NOTIFICATIONS permission to send new notification: $context")
                Toast.show("请在系统设置中允许淘宝通知权限")
                return false
            }
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            Log.error(TAG, "Notifications are disabled for this app: $context")
            Toast.show("请在系统设置中允许淘宝通知权限")
            return false
        }
        return true
    }

    @JvmStatic
    fun init(ctx: Context) {
        context = ctx
    }

    /**
     * 实时更新正在执行的任务进度 (在通知栏动态体现正在运行的任务)
     */
    @JvmStatic
    fun updateTaskProgress(taskName: String, detail: String) {
        val ctx = context ?: return
        if (!BaseModel.enableNotify.value) return
        if (!isNotificationStarted) {
            start(ctx)
        }
        titleText = "🍑 桃桃签 · 正在执行 [$taskName]"
        contentText = detail
        sendText(true)
    }

    /**
     * 任务流程结束 (常驻关闭时自动取消通知，常驻开启时更新最终摘要)
     */
    @JvmStatic
    fun finishAllTasks(summary: String) {
        if (!isNotificationStarted || context == null) return
        if (!BaseModel.enableOnGoing.value) {
            // 常驻通知已关闭：执行完毕后自动移除通知，清爽不占通知栏
            stop()
        } else {
            titleText = "🍑 桃桃签 · 任务执行完毕"
            contentText = summary
            sendText(true)
        }
    }

    @JvmStatic
    fun start(context: Context) {
        try {
            if (!BaseModel.enableNotify.value) {
                return
            }
            if (checkPermission(context)) {
                Notify.context = context
                stop()
                titleText = "🍑 桃桃签"
                contentText = "任务服务启动中..."
                lastUpdateTime = System.currentTimeMillis()
                mNotifyManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager?
                val it = Intent(Intent.ACTION_VIEW)
                it.setData("taobao://".toUri())
                val pi = PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val notificationChannel = NotificationChannel(CHANNEL_ID, "🔔 桃桃签通知", NotificationManager.IMPORTANCE_LOW)
                    notificationChannel.enableLights(false)
                    notificationChannel.enableVibration(false)
                    notificationChannel.setShowBadge(false)
                    mNotifyManager?.createNotificationChannel(notificationChannel)
                }
                val isOngoing = BaseModel.enableOnGoing.value
                builder = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
                    .setSmallIcon(android.R.drawable.sym_def_app_icon)
                    .setLargeIcon(BitmapFactory.decodeResource(context.resources, android.R.drawable.sym_def_app_icon))
                    .setContentTitle(titleText)
                    .setContentText(contentText)
                    .setSubText("桃桃签")
                    .setOngoing(isOngoing)
                    .setAutoCancel(!isOngoing)
                    .setContentIntent(pi)
                NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder!!.build())
                isNotificationStarted = true
            }
        } catch (e: Exception) {
            Log.printStackTrace(e)
        }
    }

    /**
     * 停止通知。移除通知并停止前台服务。
     */
    @JvmStatic
    fun stop() {
        try {
            if (context == null) return
            if (context is Service) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    (context as Service).stopForeground(Service.STOP_FOREGROUND_REMOVE)
                } else {
                    (context as Service).stopSelf()
                }
            }
            NotificationManagerCompat.from(context!!).cancel(NOTIFICATION_ID)
            mNotifyManager = null
            isNotificationStarted = false
        } catch (e: Exception) {
            Log.printStackTrace(e)
        }
    }

    @JvmStatic
    fun updateStatusText(status: String?) {
        if (!isNotificationStarted || context == null || builder == null || mNotifyManager == null) return
        try {
            titleText = status
            sendText(true)
        } catch (e: Exception) {
            Log.printStackTrace(e)
        }
    }

    @JvmStatic
    fun updateNextExecText(nextExecTime: Long) {
        if (!isNotificationStarted || context == null || builder == null || mNotifyManager == null) return
        try {
            if (nextExecTime != -1L) {
                nextExecTimeCache = nextExecTime
            }
            titleText = if (nextExecTimeCache > 0) "⏰ 下次执行 " + TimeUtil.getTimeStr(nextExecTimeCache) else ""
            sendText(false)
        } catch (e: Exception) {
            Log.printStackTrace(e)
        }
    }

    @JvmStatic
    fun updateLastExecText(content: String?) {
        if (!isNotificationStarted || context == null || builder == null || mNotifyManager == null) return
        try {
            contentText = "📌 上次执行 " + TimeUtil.getTimeStr(System.currentTimeMillis()) + "\n🍑 " + content
            sendText(false)
        } catch (e: Exception) {
            Log.printStackTrace(e)
        }
    }

    @JvmStatic
    fun setStatusTextExec() {
        if (!isNotificationStarted || context == null || builder == null || mNotifyManager == null) return
        try {
            titleText = "🍑 桃桃签 · 任务执行中..."
            sendText(true)
        } catch (e: Exception) {
            Log.printStackTrace(e)
        }
    }

    @JvmStatic
    fun setStatusTextDisabled() {
        if (!isNotificationStarted || context == null || builder == null || mNotifyManager == null) return
        try {
            builder?.setContentTitle("🚫 桃桃签已暂停")
            if (!StringUtil.isEmpty(contentText)) {
                builder?.setContentText(contentText)
            }
            builder?.setProgress(0, 0, false)
            sendText(true)
        } catch (e: Exception) {
            Log.printStackTrace(e)
        }
    }

    @JvmStatic
    fun setStatusTextExec(content: String?) {
        titleText = "🍑 桃桃签 · 正在运行"
        contentText = "任务: $content"
        sendText(true)
    }

    private fun sendText(force: Boolean) {
        if (!isNotificationStarted || context == null || builder == null || mNotifyManager == null) return
        try {
            if (!force && System.currentTimeMillis() - lastUpdateTime < 500) {
                return
            }
            lastUpdateTime = System.currentTimeMillis()
            builder?.setContentTitle(titleText)
            if (!StringUtil.isEmpty(contentText)) {
                builder?.setContentText(contentText)
            }
            mNotifyManager?.notify(NOTIFICATION_ID, builder!!.build())
        } catch (e: Exception) {
            Log.printStackTrace(e)
        }
    }

    @SuppressLint("StaticFieldLeak")
    @JvmStatic
    fun sendNewNotification(title: String?, content: String?) {
        try {
            val ctx = context ?: run {
                Log.error(TAG, "Context is null in sendNewNotification, cannot proceed.")
                return
            }
            if (!checkPermission(ctx)) return
            mNotifyManager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager?
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val notificationChannel = NotificationChannel(CHANNEL_ID, "🔔 桃桃签异常通知", NotificationManager.IMPORTANCE_LOW)
                mNotifyManager?.createNotificationChannel(notificationChannel)
            }
            val errorBuilder = NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setCategory(NotificationCompat.CATEGORY_ERROR)
                .setSmallIcon(android.R.drawable.sym_def_app_icon)
                .setLargeIcon(BitmapFactory.decodeResource(ctx.resources, android.R.drawable.sym_def_app_icon))
                .setContentTitle(title)
                .setContentText(content)
                .setSubText("桃桃签")
                .setAutoCancel(true)
            if (ctx is Service) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    NotificationManagerCompat.from(ctx).notify(ERROR_NOTIFICATION_ID, errorBuilder.build())
                } else {
                    ctx.startForeground(ERROR_NOTIFICATION_ID, errorBuilder.build())
                }
            } else {
                NotificationManagerCompat.from(ctx).notify(ERROR_NOTIFICATION_ID, errorBuilder.build())
            }
        } catch (e: Exception) {
            Log.printStackTrace(e)
        }
    }
}
