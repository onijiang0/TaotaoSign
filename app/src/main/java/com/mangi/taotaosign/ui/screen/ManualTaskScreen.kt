package com.mangi.taotaosign.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangi.taotaosign.task.customTasks.CustomTask
import com.mangi.taotaosign.ui.D11ProgressList
import com.mangi.taotaosign.ui.D11ProgressRow
import com.mangi.taotaosign.ui.PendingRecordPresentation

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
    probeMessage: String,
    taskStates: Map<String, String> = emptyMap(),
    readinessMessage: String = ""
) {
    val tasks = CustomTask.entries.filterNot { it == CustomTask.D11_SINGLE_GOODS || it == CustomTask.D11_SINGLE_WANDER || it == CustomTask.D11_SINGLE_SELECTED || it == CustomTask.COIN_SINGLE_SELECTED || it == CustomTask.FARM_SINGLE_SELECTED }
    val progressRows = D11ProgressList.parse(d11Message)
    val coinRows = D11ProgressList.parse(coinListMessage)
    val farmRows = D11ProgressList.parse(farmListMessage)
    var selectedPending by remember { mutableStateOf<String?>(null) }

    selectedPending?.let { selected ->
        AlertDialog(
            onDismissRequest = { selectedPending = null },
            title = { Text("解除待核实记录？") },
            text = { Text("请先在淘宝核对任务状态和到账明细。解除后下次可能再次提交，造成重复请求；这不会撤销已发出的请求。") },
            confirmButton = { TextButton(onClick = { selectedPending = null; onPendingRelease(selected) }) { Text("确认解除") } },
            dismissButton = { TextButton(onClick = { selectedPending = null }) { Text("取消") } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("手动单任务调试", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onViewLogClick) {
                        Icon(Icons.Rounded.Description, contentDescription = "查看日志")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            D11ProgressList.pinnedNotice(d11Message)?.let { notice ->
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(notice, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onD11QueryClick, enabled = !d11Loading) { Text("刷新列表") }
                    }
                }
            }
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("淘金币任务 · 场景 2141", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("只读查询任务进度；可识别的浏览任务支持单独运行。", style = MaterialTheme.typography.bodySmall)
                        Button(onClick = onCoinListRefresh, enabled = !coinListBusy) { Text(if (coinListBusy) "查询中…" else "查询淘金币任务") }
                    }
                }
            }
            items(coinRows) { row -> ReadOnlyTaskRow(row, coinListBusy, CustomTask.COIN_SINGLE_SELECTED, onTaskClick) }
            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("农场任务 · 场景 5387", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("只读查询任务进度；可识别的浏览任务支持单独运行。", style = MaterialTheme.typography.bodySmall)
                        Button(onClick = onFarmListRefresh, enabled = !farmListBusy) { Text(if (farmListBusy) "查询中…" else "查询农场任务") }
                    }
                }
            }
            items(farmRows) { row -> ReadOnlyTaskRow(row, farmListBusy, CustomTask.FARM_SINGLE_SELECTED, onTaskClick) }
            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("待核实记录", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("为防止重复提交，等待多久都不会自动重发。历史或无法确认归属的记录不能解除；请先核对当前账号与淘宝明细。", style = MaterialTheme.typography.bodySmall)
                        Button(onClick = onPendingRefresh, enabled = !pendingBusy) { Text("查询待核实记录") }
                        Button(onClick = onEvidenceRefresh, enabled = !evidenceBusy) { Text(if (evidenceBusy) "查询中…" else "查询结算证据") }
                        if (evidenceMessage.isNotBlank()) Text(evidenceMessage, style = MaterialTheme.typography.bodySmall)
                        if (pendingMessage.isNotBlank()) Text(pendingMessage, style = MaterialTheme.typography.bodySmall)
                        evidenceEntries.forEach { entry ->
                            Text(entry, modifier = Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
                        }
                        pendingEntries.forEach { entry ->
                            PendingRecordPresentation.parse(entry)?.let { record ->
                                val date = if (record.timestamp > 0) java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA).format(java.util.Date(record.timestamp)) else "时间未知"
                                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                    Text("${record.category} · 场景 ${record.scene} · 任务 ${record.task}", style = MaterialTheme.typography.bodySmall)
                                    Text("${record.status} · $date · 编号 ${record.id.take(12)}…", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text(record.reason, style = MaterialTheme.typography.bodySmall)
                                    Text("请求结果：${record.request} · 服务端进度：${record.progress} · 奖励到账：${record.credit}", style = MaterialTheme.typography.bodySmall)
                                    if (record.canRelease) TextButton(onClick = { selectedPending = record.id }, enabled = !pendingBusy) { Text("核对后解除") }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("双11任务进度", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("只读查询当前入口场景，不执行任务或领奖", style = MaterialTheme.typography.bodySmall)
                        Text("切换淘宝账号后请重新查询；执行前会再次检查任务是否存在且唯一。", style = MaterialTheme.typography.bodySmall)
                        progressRows.filter { it.kind == "message" }.forEach { row ->
                            Text(row.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Button(onClick = onD11QueryClick, enabled = !d11Loading) {
                            Text(if (d11Loading) "查询中…" else "查询 / 刷新任务列表")
                        }
                        if (progressRows.any { it.kind == "task" }) {
                            Text("奖励状态不代表实际到账，到账请以淘宝明细为准。", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            items(progressRows.filterNot { it.kind == "message" }) { row ->
                when (row.kind) {
                    "task", "tier" -> Card(
                        modifier = Modifier.fillMaxWidth().padding(start = if (row.kind == "tier") 24.dp else 0.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = if (row.kind == "tier")
                            MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                val label = if (row.kind == "task") "任务 ID：${row.taskId ?: "未确认"}（可能名称：${row.title}）" else row.title
                                Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                if (row.kind == "tier") Text(row.detail, style = MaterialTheme.typography.bodySmall)
                            }
                            if (row.kind == "task") {
                                Text(row.detail, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                                D11ProgressList.entry(row)?.let { task ->
                                    Button(onClick = { onTaskClick(task, mapOf("d11_snapshot" to row.token.orEmpty())) }, enabled = !d11Loading && D11ProgressList.canRun(row)) { Text("单独运行") }
                                } ?: Text("暂不支持单独运行", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    else -> Text(row.title, modifier = Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        if (readinessMessage.isNotBlank()) {
                            Text(
                                text = readinessMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        Button(onClick = onProbeClick) { Text("验证 Activity 指令通道") }
                        if (probeMessage.isNotBlank()) {
                            Text(probeMessage, style = MaterialTheme.typography.bodySmall)
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        Text(
                            text = "💡 独立单任务调试说明",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "点击各单项可仅针对该子任务单独向宿主发送触发指令并运行，无需等待整轮耗时，便于实时排查与验证。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(tasks) { task ->
                val emoji = when (task) {
                    CustomTask.FARM_RABBIT -> "🐰"
                    CustomTask.FARM_NOVEL -> "📖"
                    CustomTask.FARM_TASK -> "🌾"
                    CustomTask.COIN_TASK -> "💰"
                    CustomTask.D11_TASK -> "🎪"
                    CustomTask.D11_SINGLE_GOODS -> "🎪"
                    CustomTask.D11_SINGLE_WANDER -> "🎪"
                    CustomTask.D11_SINGLE_SELECTED -> "🎪"
                    CustomTask.COIN_SINGLE_SELECTED -> "💰"
                    CustomTask.FARM_SINGLE_SELECTED -> "🌾"
                    CustomTask.ALL_TASKS -> "⚡"
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = emoji,
                            fontSize = 32.sp,
                            modifier = Modifier.padding(end = 16.dp)
                        )

                        Column(
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = task.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = task.desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val stateId = when (task) {
                                CustomTask.ALL_TASKS -> "ALL_TASKS"
                                CustomTask.COIN_TASK -> "COIN_TASK"
                                CustomTask.FARM_TASK -> "FARM_TASK"
                                CustomTask.D11_TASK -> "D11_TASK"
                                else -> task.name
                            }
                            val state = taskStates[stateId] ?: "IDLE"
                            Text(
                                text = when (state) {
                                    "RUNNING" -> "运行中"
                                    "COOLDOWN" -> "冷却中"
                                    "FAILED" -> "失败"
                                    else -> "空闲"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = when (state) {
                                    "RUNNING" -> MaterialTheme.colorScheme.primary
                                    "COOLDOWN", "FAILED" -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        Button(
                            onClick = { onTaskClick(task, emptyMap()) },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (task == CustomTask.ALL_TASKS)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.secondary
                            )
                        ) {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                            Text("运行", fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadOnlyTaskRow(row: D11ProgressRow, loading: Boolean, task: CustomTask, onTaskClick: (CustomTask, Map<String, Any>) -> Unit) {
    if (row.kind != "task") {
        Text(row.title, modifier = Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall)
        return
    }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Text("任务 ID：${row.taskId ?: "未确认"}（可能名称：${row.title}）", style = MaterialTheme.typography.titleSmall)
            Text("进度：${row.detail}", style = MaterialTheme.typography.bodyMedium)
            if (row.entryType == "浏览" && D11ProgressList.canRun(row)) {
                Button(onClick = { onTaskClick(task, mapOf("activity_snapshot" to row.token.orEmpty())) }, enabled = !loading) { Text("单独运行") }
            } else Text(row.reason ?: "当前类型暂不支持单独运行", style = MaterialTheme.typography.bodySmall)
        }
    }
}
