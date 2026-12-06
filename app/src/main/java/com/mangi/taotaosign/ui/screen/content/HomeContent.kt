package com.mangi.taotaosign.ui.screen.content

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.Grass
import androidx.compose.material.icons.outlined.MonetizationOn
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangi.taotaosign.task.D11Season
import com.mangi.taotaosign.task.customTasks.CustomTask
import com.mangi.taotaosign.ui.MainActivity
import com.mangi.taotaosign.ui.RunConfirmation
import com.mangi.taotaosign.ui.screen.card.ModuleStatusCard
import com.mangi.taotaosign.ui.screen.card.OneWordCard
import com.mangi.taotaosign.ui.viewmodel.MainViewModel
import com.mangi.taotaosign.util.ToastUtil

private data class RoundOption(
    val task: CustomTask,
    val title: String,
    val subtitle: String,
    val confirmLabel: String,
    val icon: ImageVector
)

@Composable
fun HomeContent(
    moduleStatus: MainViewModel.ModuleStatus,
    hostLiveState: MainViewModel.HostLiveState = MainViewModel.HostLiveState(),
    oneWord: String,
    isOneWordLoading: Boolean,
    onOneWordClick: () -> Unit,
    onEvent: (MainActivity.MainUiEvent) -> Unit
) {
    val context = LocalContext.current
    val runConfirmation = remember { RunConfirmation() }
    var isStatusCardExpanded by remember { mutableStateOf(false) }
    val d11Open = remember { D11Season.isOpen() }
    val roundOptions = remember(d11Open) {
        listOf(
            RoundOption(
                task = CustomTask.ALL_TASKS,
                title = "全部已启用板块",
                subtitle = "按设置运行已启用板块（支持农场/金币交替）",
                confirmLabel = "运行全部",
                icon = Icons.Outlined.AllInclusive
            ),
            RoundOption(
                task = CustomTask.COIN_TASK,
                title = "仅淘金币一轮",
                subtitle = "签到、浏览任务、金币庄园与购物浏览",
                confirmLabel = "运行淘金币",
                icon = Icons.Outlined.MonetizationOn
            ),
            RoundOption(
                task = CustomTask.FARM_TASK,
                title = "仅芭芭农场一轮",
                subtitle = "签到、施肥、集肥料、逛逛与领奖",
                confirmLabel = "运行芭芭农场",
                icon = Icons.Outlined.Grass
            ),
            RoundOption(
                task = CustomTask.D11_TASK,
                title = "仅双11活动一轮",
                subtitle = if (d11Open) "双11会场互动与浏览任务" else "当前非活动期（10–11月开放）",
                confirmLabel = "运行双11",
                icon = Icons.Outlined.Celebration
            )
        )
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
                hostLiveState = hostLiveState,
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
                        "支持按板块运行一轮，或进入单项调试排查具体任务",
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
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onEvent(MainActivity.MainUiEvent.OpenTaobaoBatterySettings) },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.BatteryChargingFull,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "退后台易断网 · 点击设置淘宝「电池无限制」",
                                style = MaterialTheme.typography.labelSmall
                            )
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
        val selectedOption = roundOptions.firstOrNull { it.task == runConfirmation.selectedTask } ?: roundOptions.first()
        AlertDialog(
            onDismissRequest = { runConfirmation.cancel() },
            shape = RoundedCornerShape(24.dp),
            title = {
                Text("选择要运行的板块", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "仅执行所选板块的一轮任务，完成后自动停止。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    roundOptions.forEach { option ->
                        val selected = option.task == runConfirmation.selectedTask
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { runConfirmation.select(option.task) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = if (selected) {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = option.icon,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = option.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = option.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                                RadioButton(
                                    selected = selected,
                                    onClick = null
                                )
                            }
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ) {
                        Text(
                            text = "提示：运行期间请保持淘宝在前台，或将淘宝设为电池无限制",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chosen = runConfirmation.selectedTask
                        if (runConfirmation.confirm()) {
                            onEvent(MainActivity.MainUiEvent.RunRound(chosen))
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(selectedOption.confirmLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = { runConfirmation.cancel() }) {
                    Text("取消")
                }
            }
        )
    }
}
