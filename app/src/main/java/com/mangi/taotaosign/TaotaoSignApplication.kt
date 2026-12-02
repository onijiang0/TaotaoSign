package com.mangi.taotaosign

import android.app.Application
import android.content.Intent
import com.mangi.taotaosign.service.CommandService
import com.mangi.taotaosign.ui.theme.ThemeManager
import com.mangi.taotaosign.util.Log
import com.mangi.taotaosign.util.ToastUtil

/**
 * 桃桃签应用主类
 *
 * 负责应用初始化
 */
class TaotaoSignApplication : Application() {

    companion object {
        private const val TAG = "TaotaoSignApplication"
        public const val PREFERENCES_KEY = "taotaosign"
        var hasPermissions: Boolean = false

    }

    override fun onCreate() {
        super.onCreate()
        ToastUtil.init(this) // 初始化全局 Context
        Log.init(this)
        ThemeManager.init(this)
        startCommandService()
    }

    /**
     * 启动 CommandService
     */
    private fun startCommandService() {
        try {
            val intent = Intent(this, CommandService::class.java)
            startService(intent)
            Log.record(TAG, "✅ CommandService 已启动")
        } catch (e: Exception) {
            Log.printStackTrace(TAG, "❌ CommandService 启动失败:", e)
        }
    }

}
