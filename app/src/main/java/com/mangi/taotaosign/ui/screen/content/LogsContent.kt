package com.mangi.taotaosign.ui.screen.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.mangi.taotaosign.util.Files
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mangi.taotaosign.ui.MainActivity
import com.mangi.taotaosign.ui.compose.CommonAlertDialog
import com.mangi.taotaosign.ui.screen.components.SettingsItem

private val captureHeader = Regex("""^\d{2}日 \d{2}:\d{2}:\d{2}\.\d+ \[SPY-(REQ|RESP)] """)

private fun captureFileSummary(file: File): String {
    return try {
        var requests = 0
        var responses = 0
        file.bufferedReader().useLines { lines ->
            for (line in lines) {
                when (captureHeader.find(line)?.groupValues?.get(1)) {
                    "REQ" -> requests++
                    "RESP" -> responses++
                }
            }
        }
        "当前日志文件 · 已记录请求 $requests 条，响应 $responses 条"
    } catch (e: IOException) {
        if (file.parentFile?.canRead() == true && !file.exists()) "尚无抓包文件" else "抓包日志读取失败"
    } catch (e: SecurityException) {
        "无权读取抓包日志"
    }
}

@Composable
fun LogsContent(
    onEvent: (MainActivity.MainUiEvent) -> Unit
) {
    val captureSummary by produceState("正在核对抓包文件…") {
        value = withContext(Dispatchers.IO) {
            captureFileSummary(File(Files.LOG_DIR, Files.getLogFile("capture")))
        }
    }
    var showClearDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "日志查看",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )

        SettingsItem(
            title = "运行日志",
            subtitle = "支持顶部按 全部 / 淘金币 / 农场 / 双11 / 错误 实时筛选",
            icon = Icons.Rounded.Description,
            onClick = { onEvent(MainActivity.MainUiEvent.OpenAllLog) }
        )

        SettingsItem(
            title = "SPY 抓包日志",
            subtitle = captureSummary,
            icon = Icons.Rounded.History,
            onClick = { onEvent(MainActivity.MainUiEvent.OpenCaptureLog) }
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = "日志清理",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )

        SettingsItem(
            title = "清空全部日志",
            subtitle = "一键清空运行日志、分类日志及抓包日志（保留备份）",
            icon = Icons.Default.CleaningServices,
            isDanger = true,
            onClick = { showClearDialog = true }
        )
    }

    if (showClearDialog) {
        CommonAlertDialog(
            showDialog = true,
            onDismissRequest = { showClearDialog = false },
            onConfirm = {
                showClearDialog = false
                onEvent(MainActivity.MainUiEvent.ClearLogs)
            },
            title = "清空全部日志？",
            text = "将清空所有当前日志文件，无法撤销；备份目录不会删除。",
            icon = Icons.Outlined.Warning,
            iconTint = MaterialTheme.colorScheme.error,
            confirmText = "确认清空",
            confirmButtonColor = MaterialTheme.colorScheme.error
        )
    }
}
