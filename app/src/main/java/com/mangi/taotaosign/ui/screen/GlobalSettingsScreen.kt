package com.mangi.taotaosign.ui.screen

import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mangi.taotaosign.data.Config
import com.mangi.taotaosign.hook.RawLogLease
import com.mangi.taotaosign.model.ModelField
import com.mangi.taotaosign.model.SelectModelFieldFunc
import com.mangi.taotaosign.model.modelFieldExt.BooleanModelField
import com.mangi.taotaosign.model.modelFieldExt.ChoiceModelField
import com.mangi.taotaosign.model.modelFieldExt.EmptyModelField
import com.mangi.taotaosign.model.modelFieldExt.IntegerModelField
import com.mangi.taotaosign.model.modelFieldExt.SelectAndCountModelField
import com.mangi.taotaosign.model.modelFieldExt.SelectModelField
import com.mangi.taotaosign.model.modelFieldExt.StringModelField
import com.mangi.taotaosign.task.AnswerAI.AiProviderPreset
import com.mangi.taotaosign.task.AnswerAI.AiProviderPresets
import com.mangi.taotaosign.task.AnswerAI.AiSettingsGuard
import com.mangi.taotaosign.ui.theme.AppTheme
import com.mangi.taotaosign.ui.theme.ThemeManager
import com.mangi.taotaosign.ui.widget.ListDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

data class SettingsCategoryData(
    val name: String,
    val fields: List<ModelField<*>>
)

object GlobalSettingsHost {
    @JvmStatic
    fun attach(
        activity: ComponentActivity,
        pages: List<SettingsCategoryData>,
        onBack: Runnable,
        onSave: Runnable,
        onResetConfirmed: Runnable
    ) {
        activity.setContent {
            val isDynamicColor by ThemeManager.isDynamicColor.collectAsStateWithLifecycle()
            AppTheme(dynamicColor = isDynamicColor) {
                GlobalSettingsScreen(
                    pages = pages,
                    onBack = { onBack.run() },
                    onSave = { onSave.run() },
                    onResetConfirmed = { onResetConfirmed.run() }
                )
            }
        }
    }
}

private data class SettingsSection(
    val title: String,
    val fields: List<ModelField<*>>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSettingsScreen(
    pages: List<SettingsCategoryData>,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onResetConfirmed: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })
    var menuExpanded by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "任务与调度设置",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "全局配置 · 状态按账号隔离",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = onSave,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("保存", style = MaterialTheme.typography.labelLarge)
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "更多"
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "重置全局设置",
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    showResetDialog = true
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (pages.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(pages) { index, config ->
                        val selected = pagerState.currentPage == index
                        FilterChip(
                            selected = selected,
                            onClick = {
                                scope.launch { pagerState.animateScrollToPage(index) }
                            },
                            label = {
                                Text(
                                    text = config.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                                    )
                                }
                            } else null,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) { pageIndex ->
                    val config = pages[pageIndex]
                    SettingsCategoryPage(
                        categoryName = config.name,
                        allFields = config.fields,
                        revision = revision,
                        onMutated = { revision++ }
                    )
                }
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("重置全局设置？") },
            text = { Text("所有账号共用的任务和调度设置将恢复默认值。账号运行记录会保留。") },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("取消") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        onResetConfirmed()
                    }
                ) {
                    Text("重置", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }
}

@Composable
private fun SettingsCategoryPage(
    categoryName: String,
    allFields: List<ModelField<*>>,
    revision: Int,
    onMutated: () -> Unit
) {
    val context = LocalContext.current
    var editingTextField by remember { mutableStateOf<ModelField<*>?>(null) }
    var editingChoiceField by remember { mutableStateOf<ChoiceModelField?>(null) }
    var pendingPreset by remember { mutableStateOf<Pair<ChoiceModelField, Int>?>(null) }
    var pendingEndpointChange by remember { mutableStateOf<Pair<StringModelField, String>?>(null) }
    var pendingRawLogField by remember { mutableStateOf<BooleanModelField?>(null) }

    // 监听明文日志租约过期（15 分钟自动恢复脱敏）
    LaunchedEffect(allFields, revision) {
        val rawField = allFields.firstOrNull { it.code == "rawLogNoMask" } as? BooleanModelField ?: return@LaunchedEffect
        if (rawField.value == true && !rawLogLeaseActive()) {
            rawField.setObjectValue(false)
            onMutated()
        }
        while (true) {
            delay(1000L)
            if (rawField.value == true && !rawLogLeaseActive()) {
                rawField.setObjectValue(false)
                onMutated()
            }
        }
    }

    val visibleFields = remember(allFields, revision) {
        allFields.filter { isFieldVisible(it, allFields) }
    }
    val sections = remember(visibleFields, categoryName) {
        groupFields(categoryName, visibleFields)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        sections.forEach { section ->
            item(key = "${categoryName}_${section.title}") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (section.title.isNotBlank()) {
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            section.fields.forEachIndexed { idx, field ->
                                SettingsFieldRow(
                                    field = field,
                                    revision = revision,
                                    onToggleBoolean = { boolField, newVal ->
                                        if (boolField.code == "rawLogNoMask") {
                                            if (!newVal) {
                                                val file = rawLogLeaseFile()
                                                if (file == null || !RawLogLease.revoke(file)) {
                                                    Toast.makeText(context, "关闭失败：无法保存状态，请检查存储权限", Toast.LENGTH_LONG).show()
                                                } else {
                                                    boolField.setObjectValue(false)
                                                    onMutated()
                                                }
                                            } else {
                                                pendingRawLogField = boolField
                                            }
                                        } else {
                                            boolField.setObjectValue(newVal)
                                            onMutated()
                                        }
                                    },
                                    onOpenChoice = { editingChoiceField = it },
                                    onOpenTextOrNumber = { editingTextField = it },
                                    onOpenSelectDialog = { selectField ->
                                        when (selectField) {
                                            is SelectModelField -> ListDialog.show(context, selectField.name, selectField)
                                            is SelectAndCountModelField -> ListDialog.show(context, selectField.name, selectField)
                                            else -> Toast.makeText(context, "暂不支持该选择项", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                                if (idx < section.fields.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    // 文本 / 数字输入弹窗 (Material 3)
    editingTextField?.let { field ->
        val isPassword = field.code == "aiApiKey"
        val isInteger = field is IntegerModelField
        var text by remember(field) { mutableStateOf(field.configValue.orEmpty()) }
        var showPassword by remember(field) { mutableStateOf(false) }
        var inputError by remember(field) { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { editingTextField = null },
            title = { Text(field.name.orEmpty()) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    field.desc?.takeIf { it.isNotBlank() }?.let { desc ->
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedTextField(
                        value = text,
                        onValueChange = {
                            text = it
                            inputError = null
                        },
                        isError = inputError != null,
                        supportingText = inputError?.let { err -> { Text(err) } },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = if (isInteger) {
                            KeyboardOptions(keyboardType = KeyboardType.Number)
                        } else KeyboardOptions.Default,
                        visualTransformation = if (isPassword && !showPassword) {
                            PasswordVisualTransformation()
                        } else VisualTransformation.None,
                        trailingIcon = if (isPassword) {
                            {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showPassword) "隐藏" else "显示"
                                    )
                                }
                            }
                        } else null
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { editingTextField = null }) { Text("取消") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = text.trim()
                        if (isInteger && trimmed.toIntOrNull() == null) {
                            inputError = "请输入有效的整数"
                            return@TextButton
                        }
                        if (field is StringModelField && field.code == "aiBaseUrl" &&
                            AiSettingsGuard.endpointChanged(field.value, trimmed)
                        ) {
                            editingTextField = null
                            pendingEndpointChange = field to trimmed
                        } else {
                            try {
                                field.setConfigValue(trimmed)
                                onMutated()
                                editingTextField = null
                            } catch (e: Throwable) {
                                inputError = "输入无效: ${e.message ?: "格式不正确"}"
                            }
                        }
                    }
                ) { Text("确认") }
            }
        )
    }

    // 单选弹窗 (Material 3)
    editingChoiceField?.let { field ->
        val choices = field.expandKey ?: emptyArray()
        var selectedIdx by remember(field) {
            mutableIntStateOf((field.value ?: 0).coerceIn(0, (choices.size - 1).coerceAtLeast(0)))
        }
        AlertDialog(
            onDismissRequest = { editingChoiceField = null },
            title = { Text(field.name.orEmpty()) },
            text = {
                Column {
                    choices.forEachIndexed { index, label ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selectedIdx = index }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedIdx == index,
                                onClick = null
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { editingChoiceField = null }) { Text("取消") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        editingChoiceField = null
                        if (field.code == "aiProviderPreset") {
                            val preset = AiProviderPresets.lookup(selectedIdx)
                            if (preset == null) {
                                field.setObjectValue(0)
                                onMutated()
                            } else {
                                pendingPreset = field to selectedIdx
                            }
                        } else {
                            field.setObjectValue(selectedIdx)
                            onMutated()
                        }
                    }
                ) { Text("确认") }
            }
        )
    }

    // AI 服务商预设确认弹窗
    pendingPreset?.let { (field, index) ->
        val preset: AiProviderPreset? = AiProviderPresets.lookup(index)
        AlertDialog(
            onDismissRequest = { pendingPreset = null },
            title = { Text("应用服务商预设？") },
            text = { Text("将替换接口地址、模型和格式，并清空当前 API Key，请重新输入该服务商的密钥。") },
            dismissButton = {
                TextButton(onClick = { pendingPreset = null }) { Text("取消") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (preset != null) {
                            allFields.firstOrNull { it.code == "aiBaseUrl" }?.setObjectValue(preset.baseUrl)
                            allFields.firstOrNull { it.code == "aiModelName" }?.setObjectValue(preset.model)
                            allFields.firstOrNull { it.code == "aiProtocol" }?.setObjectValue(preset.protocol)
                            allFields.firstOrNull { it.code == "aiApiKey" }?.setObjectValue("")
                            field.setObjectValue(index)
                            onMutated()
                        }
                        pendingPreset = null
                    }
                ) { Text("应用") }
            }
        )
    }

    // AI 服务地址更换确认弹窗
    pendingEndpointChange?.let { (field, newUrl) ->
        val httpWarn = if (newUrl.lowercase(Locale.ROOT).startsWith("http://")) {
            "\n\n注意：HTTP 未加密，密钥和题目可能被网络中的其他人读取。"
        } else ""
        AlertDialog(
            onDismissRequest = { pendingEndpointChange = null },
            title = { Text("更换服务地址？") },
            text = { Text("更换地址会清空当前 API Key，请重新输入新服务商的密钥。$httpWarn") },
            dismissButton = {
                TextButton(onClick = { pendingEndpointChange = null }) { Text("取消") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        allFields.firstOrNull { it.code == "aiApiKey" }?.setObjectValue("")
                        field.setConfigValue(newUrl)
                        allFields.firstOrNull { it.code == "aiProviderPreset" }?.setObjectValue(0)
                        onMutated()
                        pendingEndpointChange = null
                    }
                ) { Text("确认更换") }
            }
        )
    }

    // 明文日志 15 分钟租约确认弹窗
    pendingRawLogField?.let { field ->
        AlertDialog(
            onDismissRequest = { pendingRawLogField = null },
            title = { Text("开启明文日志？") },
            text = {
                Text("日志将包含账号凭证及个人信息，可能被其他应用读取。确认后可能立即生效，最多开启15分钟；到期恢复脱敏，已有明文日志不会自动删除。如未生效请保存后重启淘宝。")
            },
            dismissButton = {
                TextButton(onClick = { pendingRawLogField = null }) { Text("取消") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val file = rawLogLeaseFile()
                        if (file == null || !RawLogLease.enable(file, System.currentTimeMillis(), SystemClock.elapsedRealtime(), RawLogLease.bootId())) {
                            Toast.makeText(context, "开启失败：无法保存有效期，请检查存储权限", Toast.LENGTH_LONG).show()
                        } else {
                            field.setObjectValue(true)
                            onMutated()
                        }
                        pendingRawLogField = null
                    }
                ) { Text("确认开启", color = MaterialTheme.colorScheme.error) }
            }
        )
    }
}

@Composable
private fun SettingsFieldRow(
    field: ModelField<*>,
    revision: Int,
    onToggleBoolean: (BooleanModelField, Boolean) -> Unit,
    onOpenChoice: (ChoiceModelField) -> Unit,
    onOpenTextOrNumber: (ModelField<*>) -> Unit,
    onOpenSelectDialog: (ModelField<*>) -> Unit
) {
    when (field) {
        is BooleanModelField -> {
            val checked = remember(field, revision) { field.value == true }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleBoolean(field, !checked) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = field.name.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    field.desc?.takeIf { it.isNotBlank() }?.let { desc ->
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = checked,
                    onCheckedChange = { onToggleBoolean(field, it) },
                    thumbContent = if (checked) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(SwitchDefaults.IconSize)
                            )
                        }
                    } else null
                )
            }
        }
        is ChoiceModelField -> {
            val choices = field.expandKey ?: emptyArray()
            val idx = remember(field, revision) { field.value ?: 0 }
            val currentLabel = choices.getOrNull(idx) ?: "未选择"
            ClickableValueRow(
                title = field.name.orEmpty(),
                subtitle = field.desc,
                valueText = currentLabel,
                onClick = { onOpenChoice(field) }
            )
        }
        is EmptyModelField -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = field.name.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        else -> {
            if (field is SelectModelFieldFunc) {
                ClickableValueRow(
                    title = field.name.orEmpty(),
                    subtitle = field.desc,
                    valueText = "选择",
                    onClick = { onOpenSelectDialog(field) }
                )
            } else {
                val raw = remember(field, revision) { field.configValue.orEmpty() }
                val preview = when {
                    field.code == "aiApiKey" && raw.isNotBlank() -> "••••••••"
                    raw.isBlank() -> "未设置"
                    else -> raw
                }
                ClickableValueRow(
                    title = field.name.orEmpty(),
                    subtitle = field.desc,
                    valueText = preview,
                    onClick = { onOpenTextOrNumber(field) }
                )
            }
        }
    }
}

@Composable
private fun ClickableValueRow(
    title: String,
    subtitle: String?,
    valueText: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            subtitle?.takeIf { it.isNotBlank() }?.let { desc ->
                Spacer(Modifier.height(2.dp))
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
        ) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

private fun isFieldVisible(field: ModelField<*>, allFields: List<ModelField<*>>): Boolean {
    fun boolOn(code: String): Boolean {
        val parent = allFields.firstOrNull { it.code == code } ?: return true
        return parent.value == true
    }
    fun isCustomDelay(): Boolean {
        val preset = allFields.firstOrNull { it.code == "randomTaskDelayPreset" } ?: return false
        return preset.value == 3
    }
    return when (field.code) {
        "parallelLanes", "fake_external_jump" -> false
        "autoRunOnHostStart" -> boolOn("autoTasksEnabled")
        "randomTaskDelayPreset" -> boolOn("randomTaskDelay")
        "randomTaskDelayMin", "randomTaskDelayMax" -> boolOn("randomTaskDelay") && isCustomDelay()
        "enableOnGoing" -> boolOn("enableNotify")
        "toastOffsetY", "toastPerfix" -> boolOn("showToast")
        "newRpc", "balanceSample", "sendHookData" -> boolOn("debugMode")
        "sendHookDataUrl" -> boolOn("debugMode") && boolOn("sendHookData")
        else -> true
    }
}

private fun groupFields(categoryName: String, fields: List<ModelField<*>>): List<SettingsSection> {
    if (fields.isEmpty()) return emptyList()
    val buckets = LinkedHashMap<String, MutableList<ModelField<*>>>()
    for (field in fields) {
        val label = sectionTitleFor(categoryName, field.code)
        buckets.getOrPut(label) { mutableListOf() }.add(field)
    }
    return buckets.map { (title, list) -> SettingsSection(title, list) }
}

private fun sectionTitleFor(categoryName: String, code: String?): String {
    if (code == null) return categoryName
    if (code.startsWith("ai")) return "AI 答题配置"
    return when (code) {
        "autoTasksEnabled", "autoRunOnHostStart", "stayAwake", "jump_execution_mode", "external_callback_quick_return", "fake_external_jump",
        "taskExecutionRounds", "randomTaskDelay", "randomTaskDelayPreset",
        "randomTaskDelayMin", "randomTaskDelayMax", "enableParallelScheduling",
        "modelSleepTime", "waitWhenException", "errNotify", "setMaxErrorCount" -> "调度与执行"
        "enableNotify", "enableOnGoing", "showToast", "toastOffsetY",
        "toastPerfix", "recordLog", "languageSimplifiedChinese" -> "通知与反馈"
        "debugMode", "newRpc", "balanceSample", "sendHookData",
        "sendHookDataUrl", "rawLogNoMask" -> "调试与抓包"
        else -> categoryName
    }
}

private fun rawLogLeaseFile(): File? {
    return try { RawLogLease.fileForUser(Config.getLoadedUserId()) } catch (_: Exception) { null }
}

private fun rawLogLeaseActive(): Boolean {
    return RawLogLease.isActive(rawLogLeaseFile(), System.currentTimeMillis(), SystemClock.elapsedRealtime(), RawLogLease.bootId())
}
