package com.mangi.taotaosign.ui.screen.content

import SettingsSwitchItem
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mangi.taotaosign.entity.UserEntity
import com.mangi.taotaosign.ui.MainActivity
import com.mangi.taotaosign.ui.compose.CommonAlertDialog
import com.mangi.taotaosign.ui.screen.components.SettingsItem
import com.mangi.taotaosign.ui.screen.components.UserItemCard

@Composable
fun SettingsContent(
    userList: List<UserEntity>,
    isDynamicColor: Boolean,
    onToggleDynamicColor: (Boolean) -> Unit,
    onNavigateToSettings: (UserEntity) -> Unit,
    onEvent: (MainActivity.MainUiEvent) -> Unit
) {
    var showClearConfigDialog by remember { mutableStateOf(false) }
    var showClearLogsDialog by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. 任务与账号配置
            item {
                Text(
                    text = "任务与账号配置",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (userList.isEmpty()) {
                item {
                    SettingsItem(
                        title = "初始任务配置",
                        subtitle = "供首次识别账号时使用；已有账号请修改账号配置",
                        icon = Icons.Rounded.Tune,
                        onClick = { onEvent(MainActivity.MainUiEvent.OpenDefaultSettings) }
                    )
                }
            }

            if (userList.size == 1) {
                val onlyUser = userList.first()
                val maskedName = (onlyUser.showName ?: onlyUser.userId ?: "").replace(Regex("\\d{8,}")) {
                    it.value.take(3) + "****" + it.value.takeLast(4)
                }
                item {
                    SettingsItem(
                        title = "任务与调度设置",
                        subtitle = if (maskedName.isNotBlank()) "当前账号：$maskedName" else "配置任务开关与调度策略",
                        icon = Icons.Rounded.Tune,
                        onClick = { onNavigateToSettings(onlyUser) }
                    )
                }
            } else if (userList.size > 1) {
                items(userList) { user ->
                    UserItemCard(user = user, onClick = { onNavigateToSettings(user) })
                }
            }

            // 2. 运行与维护工具 (替代旧支付宝扩展/RPC调试)
            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "运行与维护",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            item {
                SettingsItem(
                    title = "导出日志",
                    subtitle = "复制或调起系统分享日志文本",
                    icon = Icons.Default.Share,
                    onClick = { onEvent(MainActivity.MainUiEvent.ExportLogs) }
                )
            }

            item {
                SettingsItem(
                    title = "清空日志",
                    subtitle = "删除当前分类日志文件，保留日志备份",
                    icon = Icons.Default.CleaningServices,
                    onClick = { showClearLogsDialog = true }
                )
            }

            // 3. 外观与系统
            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "外观与系统",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                item {
                    SettingsSwitchItem(
                        title = "动态取色",
                        subtitle = "跟随壁纸颜色 (Material You)",
                        icon = Icons.Rounded.Palette,
                        checked = isDynamicColor,
                        onCheckedChange = onToggleDynamicColor
                    )
                }
            }

            item {
                SettingsItem(
                    title = "清除所有配置",
                    subtitle = "重置所有模块数据",
                    icon = Icons.Rounded.DeleteForever,
                    isDanger = true,
                    onClick = { showClearConfigDialog = true }
                )
            }

            // 4. 关于与联系方式 (已移除旧版 Github/TG/QQ群，留空预留联系方式)
            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "关于",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            item {
                Text("桃桃签 · 淘金币、芭芭农场与双11", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp))
            }

            item { Spacer(Modifier.height(32.dp)) }
        }

        if (showClearLogsDialog) {
            CommonAlertDialog(
                showDialog = true,
                onDismissRequest = { showClearLogsDialog = false },
                onConfirm = {
                    showClearLogsDialog = false
                    onEvent(MainActivity.MainUiEvent.ClearLogs)
                },
                title = "清空当前日志？",
                text = "将删除当前分类日志文件，无法撤销；备份目录不会删除。",
                icon = Icons.Outlined.Warning,
                iconTint = MaterialTheme.colorScheme.error,
                confirmText = "确认清空",
                confirmButtonColor = MaterialTheme.colorScheme.error
            )
        }

        if (showClearConfigDialog) {
            CommonAlertDialog(
                showDialog = true,
                onDismissRequest = { showClearConfigDialog = false },
                onConfirm = {
                    showClearConfigDialog = false
                    onEvent(MainActivity.MainUiEvent.ClearConfig)
                },
                title = "⚠️ 警告",
                text = "🤔❗ 确认清除所有模块配置？\n此操作无法撤销❗❗❗",
                icon = Icons.Outlined.Warning,
                iconTint = MaterialTheme.colorScheme.error,
                confirmText = "确认清除",
                confirmButtonColor = MaterialTheme.colorScheme.error
            )
        }
    }
}
