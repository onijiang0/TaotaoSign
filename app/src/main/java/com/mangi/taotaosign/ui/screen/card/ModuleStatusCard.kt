package com.mangi.taotaosign.ui.screen.card

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mangi.taotaosign.BuildConfig
import com.mangi.taotaosign.ui.screen.components.HtmlText
import com.mangi.taotaosign.ui.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModuleStatusCard(
    status: MainViewModel.ModuleStatus,
    expanded: Boolean,
    onClick: () -> Unit
) {
    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor =
                when (status) {
                    is MainViewModel.ModuleStatus.Activated -> MaterialTheme.colorScheme.primaryContainer
                    is MainViewModel.ModuleStatus.NotActivated -> MaterialTheme.colorScheme.errorContainer
                    is MainViewModel.ModuleStatus.Unknown -> MaterialTheme.colorScheme.surfaceContainer
                    is MainViewModel.ModuleStatus.Loading -> MaterialTheme.colorScheme.surfaceContainer
                },
            contentColor = when (status) {
                is MainViewModel.ModuleStatus.Activated -> MaterialTheme.colorScheme.onPrimaryContainer
                is MainViewModel.ModuleStatus.NotActivated -> MaterialTheme.colorScheme.onErrorContainer
                is MainViewModel.ModuleStatus.Unknown -> MaterialTheme.colorScheme.onSurface
                is MainViewModel.ModuleStatus.Loading -> MaterialTheme.colorScheme.onSurface
            }
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (status) {
                    is MainViewModel.ModuleStatus.Activated -> {
                        Icon(Icons.Outlined.CheckCircle, "已激活", modifier = Modifier.size(28.dp))
                        Column(Modifier.padding(start = 16.dp)) {
                            Text(text = "模块已激活", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(text = "版本 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(4.dp))
                            // 框架名/版本/API 可能都取不到（不同框架暴露方式不同）。
                            // 取不到就只显示能确认的部分，不输出 "Unknown Activated · API -1" 这种噪声。
                            val fwLine = buildList {
                                if (status.frameworkName.isNotBlank()) add(status.frameworkName)
                                if (status.frameworkVersion.isNotBlank()) add(status.frameworkVersion)
                                if (status.apiVersion > 0) add("API ${status.apiVersion}")
                            }.joinToString(" · ")
                            if (fwLine.isNotBlank()) {
                                Text(text = fwLine, style = MaterialTheme.typography.bodySmall)
                            } else {
                                Text(
                                    text = "已连接模块框架服务",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }

                    is MainViewModel.ModuleStatus.NotActivated -> {
                        Icon(Icons.Outlined.Warning, "未激活")
                        Column(Modifier.padding(start = 20.dp)) {
                            Text(text = "模块未激活", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(text = "请在 LSPosed / Xposed 中激活", style = MaterialTheme.typography.bodyMedium)
                            Text(text = "点击展开帮助", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    is MainViewModel.ModuleStatus.Unknown -> {
                        Icon(Icons.Outlined.Warning, "未验证")
                        Column(Modifier.padding(start = 20.dp)) {
                            Text(text = "模块状态未验证", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(text = "尚未连接可验证启用状态的框架服务。", style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    is MainViewModel.ModuleStatus.Loading -> {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Column(Modifier.padding(start = 20.dp)) {
                            Text(text = "正在检查模块状态...", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = tween(300)),
                exit = shrinkVertically(animationSpec = tween(300))
            ) {
                Column(modifier = Modifier.padding(top = 16.dp)) {
                    Text(text = "故障排查指南", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    HtmlText(
                        html = "查看帮助：<b>免Root使用指南</b> —— 请确认已激活模块并在 LSPosed 中对手机淘宝启用作用域"
                    )
                    Text(text = "Lspatch/Npatch/FPA/Opatch 请忽略此状态", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}
