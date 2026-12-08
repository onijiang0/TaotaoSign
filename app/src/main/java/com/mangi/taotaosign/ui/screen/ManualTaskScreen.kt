package com.mangi.taotaosign.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Grass
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MonetizationOn
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangi.taotaosign.task.D11Season
import com.mangi.taotaosign.task.customTasks.CustomTask
import com.mangi.taotaosign.ui.D11ProgressList
import com.mangi.taotaosign.ui.D11ProgressRow
import com.mangi.taotaosign.ui.PendingRecordPresentation

private enum class DebugTab(val label: String, val icon: ImageVector) {
    COIN("淘金币", Icons.Outlined.MonetizationOn),
    FARM("芭芭农场", Icons.Outlined.Grass),
    D11("双11", Icons.Outlined.Celebration),
    DIAGNOSTICS("核实诊断", Icons.AutoMirrored.Outlined.FactCheck)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualTaskScreen(
    onBackClick: () -> Unit,
    onTaskClick: (CustomTask, Map<String, Any>) -> Unit,
    onViewLogClick: () -> Unit,
    onProbeClick: () -> Unit,
    onD11QueryClick: () -> Unit,
    d11Message: String,
    d11Loading: Boolean,
    pendingEntries: List<String>,
    evidenceEntries: List<String>,
    coinListMessage: String,
    farmListMessage: String,
    pendingMessage: String,
    pendingBusy: Boolean,
    evidenceBusy: Boolean,
    coinListBusy: Boolean,
    farmListBusy: Boolean,
    evidenceMessage: String,
    onPendingRefresh: () -> Unit,
    onEvidenceRefresh: () -> Unit,
    onCoinListRefresh: () -> Unit,
    onFarmListRefresh: () -> Unit,
    onPendingRelease: (String) -> Unit,
    fakeJumpTestMessage: String = "",
    fakeJumpTestBusy: Boolean = false,
    fakeJumpRecentLogs: List<String> = emptyList(),
    onFakeJumpTestClick: (String) -> Unit = {},
    onOpenFakeJumpLogClick: () -> Unit = {},
    probeMessage: String,
    probeBusy: Boolean = false,
    taskActionBusy: Boolean = false,
    taskStates: Map<String, String> = emptyMap(),
    readinessMessage: String = ""
) {
    val progressRows = D11ProgressList.parse(d11Message)
    val coinRows = D11ProgressList.parse(coinListMessage)
    val farmRows = D11ProgressList.parse(farmListMessage)
    val d11Open = remember { D11Season.isOpen() }
    var activeTab by remember { mutableStateOf(DebugTab.COIN) }
    var selectedPending by remember { mutableStateOf<String?>(null) }

    selectedPending?.let { selected ->
        AlertDialog(
            onDismissRequest = { selectedPending = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text("解除待核实记录？", fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "请先在淘宝核对任务状态和到账明细。解除后下次可能再次提交，造成重复请求；这不会撤销已发出的请求。",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = { selectedPending = null; onPendingRelease(selected) },
                    enabled = !pendingBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("确认解除") }
            },
            dismissButton = {
                TextButton(onClick = { selectedPending = null }) { Text("取消") }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("单项调试", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "按板块查询进度、单独排查或核实任务",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = onViewLogClick) {
                        Icon(Icons.Outlined.Description, contentDescription = "查看运行日志")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            D11ProgressList.pinnedNotice(d11Message)?.let { notice ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(notice, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onD11QueryClick, enabled = !d11Loading) { Text("刷新列表") }
                    }
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // 顶部宿主就绪状态条
            if (readinessMessage.isNotBlank()) {
                HostReadinessBanner(
                    message = readinessMessage,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            // 左侧纵向板块分类栏 + 右侧内容区
            Row(modifier = Modifier.fillMaxSize()) {
                Surface(
                    modifier = Modifier
                        .width(82.dp)
                        .fillMaxHeight(),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 6.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        DebugTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { activeTab = tab },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                contentColor = if (selected) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (activeTab) {
                        DebugTab.COIN -> {
                            item {
                                BoardDebugHeaderCard(
                                    title = "淘金币 · 场景 2141",
                                    subtitle = "只读查询当前浏览任务进度，支持针对单个未完成任务单独运行或跑一轮淘金币。",
                                    state = taskStates[CustomTask.COIN_TASK.name] ?: "IDLE",
                                    queryLabel = if (coinListBusy) "查询中…" else "查询列表",
                                    queryBusy = coinListBusy,
                                    onQueryClick = onCoinListRefresh,
                                    roundLabel = "运行一轮",
                                    roundEnabled = !taskActionBusy && taskStates[CustomTask.COIN_TASK.name] != "RUNNING",
                                    onRoundClick = { onTaskClick(CustomTask.COIN_TASK, emptyMap()) }
                                )
                            }
                            if (coinRows.isEmpty()) {
                                item {
                                    EmptyDebugHintCard("点击上方「查询列表」读取当前账号的淘金币可运行浏览任务。")
                                }
                            } else {
                                items(coinRows) { row ->
                                    ReadOnlyTaskRow(row, coinListBusy || taskActionBusy, CustomTask.COIN_SINGLE_SELECTED, onTaskClick)
                                }
                            }
                        }

                        DebugTab.FARM -> {
                            item {
                                BoardDebugHeaderCard(
                                    title = "芭芭农场 · 场景 5387",
                                    subtitle = "只读查询农场浏览任务进度，支持单任务排查、专项子任务或跑一轮芭芭农场。",
                                    state = taskStates[CustomTask.FARM_TASK.name] ?: "IDLE",
                                    queryLabel = if (farmListBusy) "查询中…" else "查询列表",
                                    queryBusy = farmListBusy,
                                    onQueryClick = onFarmListRefresh,
                                    roundLabel = "运行一轮",
                                    roundEnabled = !taskActionBusy && taskStates[CustomTask.FARM_TASK.name] != "RUNNING",
                                    onRoundClick = { onTaskClick(CustomTask.FARM_TASK, emptyMap()) }
                                )
                            }
                            item {
                                DebugSectionHeader("农场专项子任务")
                            }
                            item {
                                ElevatedCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.elevatedCardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    ),
                                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
                                ) {
                                    Column {
                                        SubTaskActionRow(
                                            icon = Icons.Outlined.Pets,
                                            task = CustomTask.FARM_RABBIT,
                                            state = taskStates[CustomTask.FARM_RABBIT.name] ?: "IDLE",
                                            enabled = !taskActionBusy && taskStates[CustomTask.FARM_RABBIT.name] != "RUNNING",
                                            onRun = { onTaskClick(CustomTask.FARM_RABBIT, emptyMap()) }
                                        )
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 14.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                        )
                                        SubTaskActionRow(
                                            icon = Icons.AutoMirrored.Outlined.MenuBook,
                                            task = CustomTask.FARM_NOVEL,
                                            state = taskStates[CustomTask.FARM_NOVEL.name] ?: "IDLE",
                                            enabled = !taskActionBusy && taskStates[CustomTask.FARM_NOVEL.name] != "RUNNING",
                                            onRun = { onTaskClick(CustomTask.FARM_NOVEL, emptyMap()) }
                                        )
                                    }
                                }
                            }
                            item {
                                DebugSectionHeader("浏览任务列表")
                            }
                            if (farmRows.isEmpty()) {
                                item {
                                    EmptyDebugHintCard("点击上方「查询列表」读取当前账号的芭芭农场浏览任务。")
                                }
                            } else {
                                items(farmRows) { row ->
                                    ReadOnlyTaskRow(row, farmListBusy || taskActionBusy, CustomTask.FARM_SINGLE_SELECTED, onTaskClick)
                                }
                            }
                        }

                        DebugTab.D11 -> {
                            if (!d11Open) {
                                item {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                "当前非双11活动期（10–11月开放），仅保留手动排查入口。",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }
                                }
                            }
                            item {
                                BoardDebugHeaderCard(
                                    title = "双11活动任务",
                                    subtitle = "只读查询入口场景进度，不自动执行或领奖；切换淘宝账号后请重新查询。",
                                    state = taskStates[CustomTask.D11_TASK.name] ?: "IDLE",
                                    queryLabel = if (d11Loading) "查询中…" else "查询列表",
                                    queryBusy = d11Loading,
                                    onQueryClick = onD11QueryClick,
                                    roundLabel = "运行一轮",
                                    roundEnabled = !taskActionBusy && taskStates[CustomTask.D11_TASK.name] != "RUNNING",
                                    onRoundClick = { onTaskClick(CustomTask.D11_TASK, emptyMap()) }
                                )
                            }
                            val messageRows = progressRows.filter { it.kind == "message" }
                            if (messageRows.isNotEmpty()) {
                                item {
                                    InfoBannerCard(messageRows.joinToString("\n") { it.title })
                                }
                            }
                            if (progressRows.any { it.kind == "task" }) {
                                item {
                                    Text(
                                        "提示：奖励状态不代表实际到账，到账请以淘宝明细为准。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }
                            }
                            val detailRows = progressRows.filterNot { it.kind == "message" }
                            if (detailRows.isEmpty() && messageRows.isEmpty()) {
                                item {
                                    EmptyDebugHintCard("点击上方「查询列表」查看双11任务与档位状态。")
                                }
                            } else {
                                items(detailRows) { row ->
                                    D11DebugRow(row, d11Loading || taskActionBusy, onTaskClick)
                                }
                            }
                        }

                        DebugTab.DIAGNOSTICS -> {
                            item {
                                FakeJumpDiagnosticCard(
                                    message = fakeJumpTestMessage,
                                    busy = fakeJumpTestBusy,
                                    recentLogs = fakeJumpRecentLogs,
                                    onRunTest = onFakeJumpTestClick,
                                    onOpenLog = onOpenFakeJumpLogClick
                                )
                            }
                            item {
                                ElevatedCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.elevatedCardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    ),
                                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text("待核实记录与结算证据", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "为防重复提交，待核实任务不会自动重发。解除前请先在淘宝核对当前账号明细。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            FilledTonalButton(
                                                onClick = onPendingRefresh,
                                                enabled = !pendingBusy,
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(12.dp),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                            ) {
                                                Text(if (pendingBusy) "查询中…" else "待核实", fontSize = 12.sp, maxLines = 1)
                                            }
                                            OutlinedButton(
                                                onClick = onEvidenceRefresh,
                                                enabled = !evidenceBusy,
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(12.dp),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                            ) {
                                                Text(if (evidenceBusy) "查询中…" else "结算证据", fontSize = 12.sp, maxLines = 1)
                                            }
                                        }
                                        if (pendingMessage.isNotBlank()) {
                                            Text(
                                                pendingMessage,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        if (evidenceMessage.isNotBlank()) {
                                            Text(
                                                evidenceMessage,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                        evidenceEntries.forEach { entry ->
                                            Surface(
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainer
                                            ) {
                                                Text(
                                                    entry,
                                                    modifier = Modifier.padding(12.dp),
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                        }
                                        pendingEntries.forEach { entry ->
                                            PendingRecordPresentation.parse(entry)?.let { record ->
                                                val date = if (record.timestamp > 0) {
                                                    java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
                                                        .format(java.util.Date(record.timestamp))
                                                } else "时间未知"
                                                Surface(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = MaterialTheme.colorScheme.surfaceContainer
                                                ) {
                                                    Column(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(12.dp),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                "${record.category} · 场景 ${record.scene}",
                                                                style = MaterialTheme.typography.labelLarge,
                                                                fontWeight = FontWeight.SemiBold
                                                            )
                                                            Text(
                                                                date,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        Text(
                                                            "任务 ${record.task} · ${record.status}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                        Text(record.reason, style = MaterialTheme.typography.bodySmall)
                                                        Text(
                                                            "请求：${record.request} · 进度：${record.progress} · 到账：${record.credit}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                        if (record.canRelease) {
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.End
                                                            ) {
                                                                TextButton(
                                                                    onClick = { selectedPending = record.id },
                                                                    enabled = !pendingBusy
                                                                ) {
                                                                    Text("核对后解除", color = MaterialTheme.colorScheme.error)
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            item {
                                ElevatedCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.elevatedCardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    ),
                                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Outlined.VerifiedUser,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("宿主通信通道验证", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        }
                                        Text(
                                            "用于测试应用与淘宝宿主模块之间的 Activity 指令回执是否正常。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        FilledTonalButton(
                                            onClick = onProbeClick,
                                            enabled = !probeBusy,
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(if (probeBusy) "验证中…" else "验证 Activity 指令通道", fontSize = 13.sp)
                                        }
                                        if (probeMessage.isNotBlank()) {
                                            Surface(
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainer
                                            ) {
                                                Text(
                                                    probeMessage,
                                                    modifier = Modifier.padding(12.dp),
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HostReadinessBanner(message: String, modifier: Modifier = Modifier) {
    val isReady = message.contains("就绪") && !message.contains("未就绪")
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (isReady) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
        },
        contentColor = if (isReady) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onErrorContainer
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isReady) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun BoardDebugHeaderCard(
    title: String,
    subtitle: String,
    state: String,
    queryLabel: String,
    queryBusy: Boolean,
    onQueryClick: () -> Unit,
    roundLabel: String,
    roundEnabled: Boolean = true,
    onRoundClick: () -> Unit
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                TaskStateBadge(state)
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onQueryClick,
                    enabled = !queryBusy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(queryLabel, fontSize = 12.sp, maxLines = 1)
                }
                Button(
                    onClick = onRoundClick,
                    enabled = roundEnabled,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(roundLabel, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SubTaskActionRow(
    icon: ImageVector,
    task: CustomTask,
    state: String,
    enabled: Boolean = true,
    onRun: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(40.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(task.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                TaskStateBadge(state)
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                task.desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        FilledTonalButton(
            onClick = onRun,
            enabled = enabled,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(2.dp))
            Text("运行", fontSize = 13.sp)
        }
    }
}

@Composable
private fun TaskStateBadge(state: String) {
    val (label, containerColor, contentColor) = when (state) {
        "RUNNING" -> Triple(
            "运行中",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        "COOLDOWN" -> Triple(
            "冷却中",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        "FAILED" -> Triple(
            "失败",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        else -> Triple(
            "空闲",
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        contentColor = contentColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun DebugSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
private fun EmptyDebugHintCard(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun InfoBannerCard(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun D11DebugRow(
    row: D11ProgressRow,
    loading: Boolean,
    onTaskClick: (CustomTask, Map<String, Any>) -> Unit
) {
    when (row.kind) {
        "task", "tier" -> ElevatedCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (row.kind == "tier") 20.dp else 0.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.elevatedCardColors(
                containerColor = if (row.kind == "tier") {
                    MaterialTheme.colorScheme.surfaceContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                }
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val label = if (row.kind == "task") {
                        "${row.title} · ID ${row.taskId ?: "未确认"}"
                    } else row.title
                    Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    if (row.kind == "tier") {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(row.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Spacer(modifier = Modifier.height(4.dp))
                        ProgressBadge(row.detail)
                    }
                }
                if (row.kind == "task") {
                    Spacer(modifier = Modifier.width(10.dp))
                    D11ProgressList.entry(row)?.let { task ->
                        FilledTonalButton(
                            onClick = { onTaskClick(task, mapOf("d11_snapshot" to row.token.orEmpty())) },
                            enabled = !loading && D11ProgressList.canRun(row),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) { Text("单独运行", fontSize = 13.sp) }
                    } ?: Text(
                        "暂不支持",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        else -> InfoBannerCard(row.title)
    }
}

@Composable
private fun FakeJumpDiagnosticCard(
    message: String,
    busy: Boolean,
    recentLogs: List<String>,
    onRunTest: (String) -> Unit,
    onOpenLog: () -> Unit
) {
    val targets = remember {
        listOf(
            "支付宝" to "alipays://platformapi/startapp?appId=20000067",
            "快手" to "ksnebula://home",
            "菜鸟" to "cainiao://home",
            "闲鱼" to "fleamarket://home"
        )
    }
    var selectedUri by remember { mutableStateOf(targets.first().second) }

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.SwapHoriz,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("虚假跳转专项测试", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Text(
                "默认开启虚假跳转（前台不切出），每次测试与真实跳转任务都会落盘记录至 fake_jump.log。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                targets.forEach { (label, uri) ->
                    FilterChip(
                        selected = selectedUri == uri,
                        onClick = { selectedUri = uri },
                        enabled = !busy,
                        label = { Text(label, fontSize = 12.sp, maxLines = 1) }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { onRunTest(selectedUri) },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Text(if (busy) "测试中…" else "一键测试虚假跳转", fontSize = 12.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenLog,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Text("查看落盘日志", fontSize = 12.sp, maxLines = 1)
                }
            }
            if (message.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Text(
                        message,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Text(
                "最近落盘记录",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            if (recentLogs.isEmpty()) {
                Text(
                    "暂无落盘记录，点击上方按钮或运行跳转任务后自动写入",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    recentLogs.forEach { line ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Text(
                                text = line,
                                modifier = Modifier.padding(10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadOnlyTaskRow(
    row: D11ProgressRow,
    loading: Boolean,
    task: CustomTask,
    onTaskClick: (CustomTask, Map<String, Any>) -> Unit
) {
    if (row.kind != "task") {
        InfoBannerCard(row.title)
        return
    }
    val isFakeJump = row.entryType == "虚假跳转"
    val runnable = (row.entryType == "浏览" || isFakeJump) && D11ProgressList.canRun(row)
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    row.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ProgressBadge(row.detail)
                    Text(
                        "ID ${row.taskId ?: "未确认"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!runnable) {
                    Text(
                        row.reason ?: if (isCompletedProgress(row.detail)) "已完成当前轮次" else "当前类型暂不支持单独运行",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (runnable) {
                Spacer(modifier = Modifier.width(10.dp))
                FilledTonalButton(
                    onClick = { onTaskClick(task, mapOf("activity_snapshot" to row.token.orEmpty())) },
                    enabled = !loading,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(if (isFakeJump) "虚假跳转" else "单独运行", fontSize = 13.sp)
                }
            }
        }
    }
}

private fun isCompletedProgress(detail: String): Boolean {
    val match = Regex("^(\\d+)/(\\d+)$").matchEntire(detail) ?: return false
    val done = match.groupValues[1].toLongOrNull() ?: return false
    val max = match.groupValues[2].toLongOrNull() ?: return false
    return max > 0 && done >= max
}

@Composable
private fun ProgressBadge(detail: String) {
    val done = isCompletedProgress(detail)
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (done) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        contentColor = if (done) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        }
    ) {
        Text(
            text = if (done) "$detail · 已完成" else "进度 $detail",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
