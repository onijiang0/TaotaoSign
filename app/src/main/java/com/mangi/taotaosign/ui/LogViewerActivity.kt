package com.mangi.taotaosign.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mangi.taotaosign.ui.screen.LogViewerScreen
import com.mangi.taotaosign.ui.theme.AppTheme
import com.mangi.taotaosign.ui.theme.ThemeManager

/**
 * 承载 Compose 日志查看器的 Activity
 */
class LogViewerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.data?.path ?: ""
        val title = intent.getStringExtra("title")
        setContent {
            val isDynamicColor by ThemeManager.isDynamicColor.collectAsStateWithLifecycle()
            AppTheme(
                dynamicColor = isDynamicColor,
            ) {
                LogViewerScreen(
                    filePath = path,
                    title = title,
                    onBackClick = {
                        finish()
                    }
                )
            }
        }
    }
}
