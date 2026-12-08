package com.mangi.taotaosign.ui.screen.content

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.mangi.taotaosign.ui.MainActivity
import com.mangi.taotaosign.ui.compose.CommonAlertDialog
import com.mangi.taotaosign.util.FakeJumpAuditStore
import com.mangi.taotaosign.util.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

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
        "已记录请求 $requests 条 · 响应 $responses 条"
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
    var refreshKey by remember { mutableIntStateOf(0) }
    val captureSummary by produceState("正在核对抓包文件…", refreshKey) {
        value = withContext(Dispatchers.IO) {
            captureFileSummary(File(Files.LOG_DIR, Files.getLogFile("capture")))
        }
    }
    val manualCaptureSummary by produceState("正在核对纯手动抓包…", refreshKey) {
        value = withContext(Dispatchers.IO) {
            val file = File(Files.LOG_DIR, Files.getLogFile("manual_capture"))
            if (!file.exists()) {
                "纯手动抓包（不含自动任务）· 需开启完整本地抓包"
            } else {
                "纯手动 · ${captureFileSummary(file)}"
            }
        }
    }
    val fakeJumpSummary by produceState("正在核对虚假跳转审计…", refreshKey) {
        value = withContext(Dispatchers.IO) {
            val file = File(Files.LOG_DIR, Files.getLogFile("fake_jump"))
            val summary = FakeJumpAuditStore.summarize(file)
            if (summary.total == 0) {
                "尚无虚假跳转落盘记录 · 测试或运行跳转任务后写入"
            } else {
                "已落盘 ${summary.total} 条 · 拦截 ${summary.interceptedCount} · 未切出 ${summary.fgUnchangedCount}"
            }
        }
    }
    var showClearDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            LogSectionCard(title = "日志查看") {
                LogGroupRow(
                    title = "运行日志",
                    subtitle = "默认淘金币 · 支持 淘金币 / 农场 / 双11 / 全部 / 错误 切换",
                    icon = Icons.Rounded.Description,
                    onClick = { onEvent(MainActivity.MainUiEvent.OpenAllLog) }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                LogGroupRow(
                    title = "SPY 抓包日志",
                    subtitle = captureSummary,
                    icon = Icons.Rounded.History,
                    onClick = { onEvent(MainActivity.MainUiEvent.OpenCaptureLog) }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                LogGroupRow(
                    title = "完整手动抓包日志",
                    subtitle = manualCaptureSummary,
                    icon = Icons.Rounded.TouchApp,
                    onClick = { onEvent(MainActivity.MainUiEvent.OpenManualCaptureLog) }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                LogGroupRow(
                    title = "虚假跳转落盘日志",
                    subtitle = fakeJumpSummary,
                    icon = Icons.Rounded.SwapHoriz,
                    onClick = { onEvent(MainActivity.MainUiEvent.OpenFakeJumpLog) }
                )
            }
        }

        item {
            LogSectionCard(title = "日志维护") {
                LogGroupRow(
                    title = "导出运行日志",
                    subtitle = "异步导出 record.log（已脱敏）至 Download/桃桃签",
                    icon = Icons.Default.Share,
                    onClick = { onEvent(MainActivity.MainUiEvent.ExportLogs) }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                LogGroupRow(
                    title = "清空全部日志",
                    subtitle = "清空当前运行日志与抓包日志，保留备份目录",
                    icon = Icons.Default.CleaningServices,
                    isDanger = true,
                    onClick = { showClearDialog = true }
                )
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        text = "自动轮转与防卡顿策略",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "单文件上限 2MB · 查看器仅加载最新 512KB / 3000 行",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showClearDialog) {
        CommonAlertDialog(
            showDialog = true,
            onDismissRequest = { showClearDialog = false },
            onConfirm = {
                showClearDialog = false
                onEvent(MainActivity.MainUiEvent.ClearLogs)
                refreshKey++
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

@Composable
private fun LogSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun LogGroupRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isDanger: Boolean = false,
    onClick: () -> Unit
) {
    val contentTint = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val iconTint = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = contentTint
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}
