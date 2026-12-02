package com.mangi.taotaosign.ui.screen.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangi.taotaosign.ui.MainActivity
import com.mangi.taotaosign.ui.RunConfirmation
import com.mangi.taotaosign.ui.screen.card.ModuleStatusCard
import com.mangi.taotaosign.ui.screen.card.OneWordCard
import com.mangi.taotaosign.ui.viewmodel.MainViewModel
import com.mangi.taotaosign.util.ToastUtil

@Composable
fun HomeContent(
    moduleStatus: MainViewModel.ModuleStatus,
    oneWord: String,
    isOneWordLoading: Boolean,
    onOneWordClick: () -> Unit,
    onEvent: (MainActivity.MainUiEvent) -> Unit
) {
    val context = LocalContext.current
    val runConfirmation = androidx.compose.runtime.remember { RunConfirmation() }
    var isStatusCardExpanded by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(false)
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 16.dp)
    ) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("开源免费 · 请勿倒卖", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "如在二手平台发现售卖，欢迎反馈",
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
        }
        // 1. 模块状态
        item {
            ModuleStatusCard(
                status = moduleStatus,
                expanded = isStatusCardExpanded,
                onClick = {
                    // 未激活与未验证两种状态都展开排查说明
                    if (moduleStatus is MainViewModel.ModuleStatus.NotActivated ||
                        moduleStatus is MainViewModel.ModuleStatus.Unknown
                    ) {
                        isStatusCardExpanded = !isStatusCardExpanded//此处不可省略
                    }
                }
            )
        }

        // 快捷执行卡片
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("快捷操作", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "建议先打开淘宝活动页，让模块学习当前会话凭据",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { onEvent(MainActivity.MainUiEvent.OpenManualTask) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Outlined.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("单项调试", modifier = Modifier.padding(start = 6.dp), fontSize = 13.sp)
                        }

                        Button(
                            onClick = { runConfirmation.request() },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("运行一轮", modifier = Modifier.padding(start = 6.dp), fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        // 4. 一言
        item {
            OneWordCard( // 提取出的一言卡片组件
                oneWord = oneWord,
                isLoading = isOneWordLoading,
                onClick = onOneWordClick,
                onLongClick = {
                    onEvent(MainActivity.MainUiEvent.OpenDebugLog)
                    ToastUtil.showToast(context, "准备起飞🛫")
                }
            )
        }


    }
    if (runConfirmation.isVisible) {
        AlertDialog(
            onDismissRequest = { runConfirmation.cancel() },
            title = { Text("运行一轮任务？") },
            text = { Text("将运行当前配置中启用的任务，可能包含多个活动。") },
            confirmButton = {
                TextButton(onClick = {
                    if (runConfirmation.confirm()) onEvent(MainActivity.MainUiEvent.ManualTrigger)
                }) { Text("确认运行") }
            },
            dismissButton = { TextButton(onClick = { runConfirmation.cancel() }) { Text("取消") } }
        )
    }
}
