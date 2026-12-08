package com.mangi.taotaosign.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mangi.taotaosign.ui.compose.CommonAlertDialog
import com.mangi.taotaosign.ui.viewmodel.LogCategoryFilter
import com.mangi.taotaosign.ui.viewmodel.LogViewerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class, ExperimentalAnimationApi::class)
@Composable
fun LogViewerScreen(
    filePath: String,
    title: String? = null,
    onBackClick: () -> Unit,
    viewModel: LogViewerViewModel = viewModel()
) {

    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    val floatValue by viewModel.fontSize.collectAsState()
    val currentFontSize = floatValue.sp

    val listState = rememberLazyListState()
    val categoryListState = rememberLazyListState()
    LaunchedEffect(state.categoryFilter) {
        categoryListState.animateScrollToItem(state.categoryFilter.ordinal)
    }
    val scope = rememberCoroutineScope()

    // 菜单显示状态
    var showMenu by remember { mutableStateOf(false) }
    var isSearchActive by remember { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    var showClearDialog by remember { mutableStateOf(false) }

    // 拦截返回键
    BackHandler(enabled = isSearchActive) {
        isSearchActive = false
        viewModel.search("")
    }

    // 自动滚动逻辑
    LaunchedEffect(filePath) {
        viewModel.loadLogs(filePath)
        viewModel.scrollEvent.collect { index ->
            if (index >= 0 && index < state.totalCount) {
                try {
                    listState.scrollToItem(index)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    // 智能自动滚动控制
    LaunchedEffect(listState.canScrollForward, listState.isScrollInProgress) {
        if (!state.isLoading && state.totalCount > 0) {
            if (!listState.canScrollForward) {
                viewModel.toggleAutoScroll(true)
            } else if (listState.isScrollInProgress) {
                viewModel.toggleAutoScroll(false)
            }
        }
    }

    // 自动聚焦
    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            delay(100)
            focusRequester.requestFocus()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    // ✅ 统一使用 Surface (背景) 和 OnSurface (前景)
                    containerColor = MaterialTheme.colorScheme.background,
//                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
//                    actionIconContentColor = MaterialTheme.colorScheme.onSurface,
//                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                        tooltip = { PlainTooltip { Text("返回") } },
                        state = rememberTooltipState()
                    ) {
                        IconButton(onClick = {
                            if (isSearchActive) {
                                isSearchActive = false
                                viewModel.search("")
                            } else {
                                onBackClick()
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                        }
                    }
                },
                title = {
                    AnimatedContent(
                        targetState = isSearchActive,
                        transitionSpec = {
                            if (targetState) {
                                (slideInHorizontally { it } + fadeIn()).togetherWith(slideOutHorizontally { -it } + fadeOut())
                            } else {
                                (slideInHorizontally { -it } + fadeIn()).togetherWith(slideOutHorizontally { it } + fadeOut())
                            }
                        },
                        label = "TitleAnimation"
                    ) { searching ->
                        if (searching) {
                            TextField(
                                value = state.searchQuery,
                                onValueChange = { viewModel.search(it) },
                                placeholder = {
                                    Text(
                                        "Search...",
                                        // ✅ 修正颜色：使用 onSurfaceVariant (灰色)，因为背景是 Surface
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                    // ✅ 修正光标颜色
                                    cursorColor = MaterialTheme.colorScheme.onSurface
                                ),
                                // ✅ 修正输入文字颜色
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { /* 收起键盘逻辑 */ })
                            )
                        } else {
                            val fileName = File(filePath).name
                            val displayTitle = if (!title.isNullOrBlank()) {
                                title
                            } else {
                                when (fileName.lowercase()) {
                                    "coin.log" -> "淘金币日志"
                                    "farm.log" -> "芭芭农场日志"
                                    "d11.log" -> "双11活动日志"
                                    "other.log" -> "其他日志"
                                    "capture.log" -> "SPY抓包日志"
                                    "manual_capture.log" -> "完整手动抓包日志"
                                    "error.log" -> "错误日志"
                                    "record.log" -> "运行日志"
                                    "debug.log" -> "调试日志"
                                    else -> fileName
                                }
                            }
                            Column {
                                Text(
                                    displayTitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.titleMedium,
                                    // ✅ 统一颜色
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val scopePrefix = if (state.isUnifiedLog) state.categoryFilter.label else fileName
                                Text(
                                    text = when {
                                        state.isLoading -> "$scopePrefix · 加载中..."
                                        state.isTruncated -> "$scopePrefix · 最近 ${state.totalCount} 行（已截断较早记录）"
                                        else -> "$scopePrefix · ${state.totalCount} 行"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    // ✅ 统一颜色
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                actions = {
                    AnimatedContent(
                        targetState = isSearchActive,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "ActionAnimation"
                    ) { searching ->
                        if (searching) {
                            TooltipBox(
                                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                                tooltip = { PlainTooltip { Text("退出搜索") } },
                                state = rememberTooltipState()
                            ) {
                                IconButton(onClick = {
                                    viewModel.search("")
                                    isSearchActive = false
                                }) {
                                    Icon(Icons.Default.Close, "退出搜索")
                                }
                            }
                        } else {
                            Row {
                                val autoScrollText = if (state.autoScroll) "暂停自动滚动" else "开启自动滚动"
                                TooltipBox(
                                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                                    tooltip = { PlainTooltip { Text(autoScrollText) } },
                                    state = rememberTooltipState()
                                ) {
                                    IconButton(onClick = { viewModel.toggleAutoScroll(!state.autoScroll) }) {
                                        val icon = if (state.autoScroll) Icons.Default.TrackChanges else Icons.Default.Pause
                                        // ✅ 修正高亮色：使用 Primary 色，或者 Tertiary 色
                                        val tint = if (state.autoScroll) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        Icon(icon, "AutoScroll", tint = tint)
                                    }
                                }

                                Box {
                                    TooltipBox(
                                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                                        tooltip = { PlainTooltip { Text("更多选项") } },
                                        state = rememberTooltipState()
                                    ) {
                                        IconButton(onClick = { showMenu = true }) {
                                            Icon(Icons.Default.MoreVert, "More Options")
                                        }
                                    }

                                    DropdownMenu(
                                        expanded = showMenu,
                                        onDismissRequest = { showMenu = false }
                                    ) {
                                        // ... 菜单项保持不变，它们会自动使用 Theme 样式 ...
                                        DropdownMenuItem(
                                            text = { Text("搜索日志") },
                                            onClick = { showMenu = false; isSearchActive = true },
                                            leadingIcon = { Icon(Icons.Default.Search, null) }
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text("滑动到顶部") },
                                            onClick = { showMenu = false; scope.launch { listState.scrollToItem(0) } },
                                            leadingIcon = { Icon(Icons.Default.VerticalAlignTop, null) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("滑动到底部") },
                                            onClick = {
                                                showMenu = false
                                                scope.launch {
                                                    val lastIndex = (state.totalCount - 1).coerceAtLeast(0)
                                                    listState.scrollToItem(lastIndex)
                                                }
                                            },
                                            leadingIcon = { Icon(Icons.Default.VerticalAlignBottom, null) }
                                        )
                                        HorizontalDivider()

                                        // 二级菜单逻辑 ...
                                        var showFontSubMenu by remember { mutableStateOf(false) }
                                        Box {
                                            DropdownMenuItem(
                                                text = { Text("字体设置") },
                                                onClick = { showFontSubMenu = true },
                                                leadingIcon = { Icon(Icons.Default.FontDownload, null) }
                                            )
                                            DropdownMenu(
                                                expanded = showFontSubMenu,
                                                onDismissRequest = { showFontSubMenu = false },
                                                offset = DpOffset(x = 10.dp, y = 0.dp)
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text("放大字体") },
                                                    onClick = { viewModel.increaseFontSize() },
                                                    leadingIcon = { Icon(Icons.Default.Add, null) }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("缩小字体") },
                                                    onClick = { viewModel.decreaseFontSize() },
                                                    leadingIcon = { Icon(Icons.Default.Remove, null) }
                                                )
                                                HorizontalDivider()
                                                DropdownMenuItem(
                                                    text = { Text("重置大小") },
                                                    onClick = { viewModel.resetFontSize(); showFontSubMenu = false },
                                                    leadingIcon = { Icon(Icons.Default.Refresh, null) }
                                                )
                                            }
                                        }
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text("导出文件") },
                                            onClick = { showMenu = false; viewModel.exportLogFile(context) },
                                            leadingIcon = { Icon(Icons.Default.Share, null) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("清空日志", color = MaterialTheme.colorScheme.error) },
                                            onClick = {
                                                showMenu = false
                                                showClearDialog= true
                                            },
                                            leadingIcon = { Icon(Icons.Default.CleaningServices, null, tint = MaterialTheme.colorScheme.error) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            )
        }
    )
    { padding ->
        // Body 内容
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)

        ) {
            if (state.isLoading && state.totalCount == 0) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "正在读取日志…",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (state.isUnifiedLog) {
                        LazyRow(
                            state = categoryListState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(LogCategoryFilter.entries) { filter ->
                                FilterChip(
                                    selected = state.categoryFilter == filter,
                                    onClick = { viewModel.selectCategory(filter) },
                                    label = { Text(filter.label) }
                                )
                            }
                        }
                    }
                    if (state.totalCount == 0 && !state.isSearching) {
                        Text(
                            text = if (state.searchQuery.isNotBlank() || state.categoryFilter != LogCategoryFilter.ALL)
                                "没有匹配的日志" else "暂无日志",
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(24.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SelectionContainer(modifier = Modifier.weight(1f).pointerInput(state.isUnifiedLog, state.categoryFilter) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            var horizontal = 0f
                            var vertical = 0f
                            var swiping = false
                            var pinching = false
                            var cancelled = false
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (!swiping && !pinching && event.changes.any { it.isConsumed }) {
                                    cancelled = true
                                    break
                                }
                                if (!swiping && event.changes.count { it.pressed } > 1) pinching = true
                                if (pinching) {
                                    val zoom = event.calculateZoom()
                                    if (zoom != 1f) {
                                        viewModel.scaleFontSize(zoom)
                                        event.changes.forEach { it.consume() }
                                    }
                                } else if (state.isUnifiedLog) {
                                    val pan = event.calculatePan()
                                    horizontal += pan.x
                                    vertical += pan.y
                                    if (!swiping && kotlin.math.abs(vertical) > viewConfiguration.touchSlop &&
                                        kotlin.math.abs(vertical) >= kotlin.math.abs(horizontal)) break
                                    if (kotlin.math.abs(horizontal) > viewConfiguration.touchSlop &&
                                        kotlin.math.abs(horizontal) > kotlin.math.abs(vertical)) swiping = true
                                    if (swiping) event.changes.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                            if (!cancelled && swiping && !pinching && kotlin.math.abs(horizontal) >= 32.dp.toPx()) {
                                val step = if (horizontal < 0) 1 else -1
                                LogCategoryFilter.entries.getOrNull(state.categoryFilter.ordinal + step)
                                    ?.let(viewModel::selectCategory)
                            }
                        }
                    }) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 8.dp, end = 16.dp, top = 2.dp, bottom = 2.dp)
                    ) {
                        items(
                            count = state.totalCount,
                            key = { index -> index },
                            contentType = { 1 } // 🔥 显式指定 contentType，帮助 Compose 复用节点
                        ) { index ->
                            LogLineItem(
                                line = remember(index, state.contentRevision) { viewModel.getLineContent(index) },
                                searchQuery = state.searchQuery,
                                fontSize = currentFontSize,
                                textColor = MaterialTheme.colorScheme.onBackground,
                                hideTag = state.isUnifiedLog && state.categoryFilter in setOf(LogCategoryFilter.COIN, LogCategoryFilter.FARM, LogCategoryFilter.D11)
                            )
                        }
                    }
                    }
                }
                DraggableScrollbar(listState = listState, totalItems = state.totalCount, modifier = Modifier.align(Alignment.CenterEnd))
            }

            if (!state.autoScroll && !state.isSearching) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp, bottom = 32.dp, end = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (listState.canScrollBackward) {
                        SmallFloatingActionButton(
                            onClick = { scope.launch { listState.scrollToItem(0) } },
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, "Top")
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    if (listState.canScrollForward) {
                        SmallFloatingActionButton(
                            onClick = { viewModel.toggleAutoScroll(true) },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, "Bottom")
                        }
                    }
                }
            }

            if (state.isSearching) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f))
                        .pointerInput(Unit) {}
                ) {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Searching...",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        }


    }
    // ✨ 挂载通用确认弹窗
    CommonAlertDialog(
        showDialog = showClearDialog,
        onDismissRequest = { showClearDialog = false },
        onConfirm = {
            // 🔥 确认后，执行清空逻辑
            viewModel.clearLogFile(context)
        },
        title = "⚠️ 警告",
        text = if (state.isUnifiedLog) "确认清空全部日志及各分类日志？备份目录会保留。" else "确认清空当前日志文件？此操作无法撤销。",
        icon = Icons.Default.CleaningServices,
        iconTint = MaterialTheme.colorScheme.error,
        confirmText = "确认清空",
        confirmButtonColor = MaterialTheme.colorScheme.error
    )
}


private val LOG_LINE_REGEX = Regex("^\\d+日\\s+(\\d{2}:\\d{2}:\\d{2})(?:\\.\\d+)?\\s*(?:\\[([^\\]]+)\\]:?\\s*)?(.*)$")

@Composable
fun LogLineItem(
    line: String,
    searchQuery: String,
    fontSize: TextUnit,
    textColor: Color,
    hideTag: Boolean = false
) {
    val highlightColor = MaterialTheme.colorScheme.tertiary
    val onHighlightColor = MaterialTheme.colorScheme.onTertiary
    val timeColor = MaterialTheme.colorScheme.onSurfaceVariant
    val tagColor = MaterialTheme.colorScheme.primary
    val errorColor = MaterialTheme.colorScheme.error
    val warnColor = Color(0xFFB26A00)
    val okColor = Color(0xFF1B7F3A)

    val query = searchQuery.trim()
    val annotatedString = remember(line, query, hideTag, highlightColor, onHighlightColor, textColor, timeColor, tagColor, errorColor, fontSize) {
        val m = LOG_LINE_REGEX.matchEntire(line)
        val timeText = m?.groupValues?.getOrNull(1).orEmpty()
        val tagText = m?.groupValues?.getOrNull(2).orEmpty()
        val bodyText = if (m != null) m.groupValues[3] else line

        val bodyColor = when {
            bodyText.contains("❌") || bodyText.contains("失败") || bodyText.contains("Exception") -> errorColor
            bodyText.contains("⚠️") || bodyText.contains("跳过") -> warnColor
            bodyText.contains("✅") || bodyText.contains("🎉") -> okColor
            else -> textColor
        }

        buildAnnotatedString {
            if (timeText.isNotEmpty()) {
                withStyle(SpanStyle(color = timeColor, fontSize = fontSize * 0.88f)) {
                    append(timeText)
                    append(" ")
                }
            }
            if (tagText.isNotEmpty() && !hideTag) {
                withStyle(SpanStyle(color = tagColor, fontSize = fontSize * 0.88f)) {
                    append("[")
                    append(tagText)
                    append("] ")
                }
            }
            if (query.isNotEmpty()) {
                var startIndex = 0
                val safeLen = bodyText.length.coerceAtMost(2000)
                while (true) {
                    val idx = bodyText.indexOf(query, startIndex, ignoreCase = true)
                    if (idx == -1 || idx >= safeLen) {
                        withStyle(SpanStyle(color = bodyColor)) { append(bodyText.substring(startIndex)) }
                        break
                    }
                    withStyle(SpanStyle(color = bodyColor)) { append(bodyText.substring(startIndex, idx)) }
                    withStyle(SpanStyle(background = highlightColor, color = onHighlightColor)) {
                        append(bodyText.substring(idx, idx + query.length))
                    }
                    startIndex = idx + query.length
                }
            } else {
                withStyle(SpanStyle(color = bodyColor)) { append(bodyText) }
            }
        }
    }

    Text(
        text = annotatedString,
        fontSize = fontSize,
        lineHeight = fontSize * 1.38f,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    )
}

@Composable
fun DraggableScrollbar(listState: LazyListState, totalItems: Int, modifier: Modifier = Modifier) {
    if (totalItems <= 0) return
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    var isVisible by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var trackHeightPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(listState.isScrollInProgress, isDragging) {
        if (listState.isScrollInProgress || isDragging) {
            isVisible = true
        } else {
            delay(1500); isVisible = false
        }
    }

    val alpha by animateFloatAsState(targetValue = if (isVisible) 1f else 0f, animationSpec = tween(durationMillis = 300), label = "Alpha")

    val scrollbarInfo by remember(totalItems, trackHeightPx) {
        derivedStateOf {
            if (trackHeightPx == 0f) return@derivedStateOf null
            val layoutInfo = listState.layoutInfo
            val visibleItemsInfo = layoutInfo.visibleItemsInfo
            if (visibleItemsInfo.isEmpty()) return@derivedStateOf null
            val visibleCount = visibleItemsInfo.size
            val firstVisible = listState.firstVisibleItemIndex
            val thumbSizeRatio = (visibleCount.toFloat() / totalItems.toFloat()).coerceIn(0.05f, 1f)
            val thumbHeightPx = trackHeightPx * thumbSizeRatio
            val scrollableHeightPx = trackHeightPx - thumbHeightPx
            val progress = firstVisible.toFloat() / max(1, totalItems - visibleCount).toFloat()
            val thumbOffsetPx = scrollableHeightPx * progress.coerceIn(0f, 1f)
            Pair(thumbHeightPx, thumbOffsetPx)
        }
    }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(30.dp)
            .alpha(alpha)
            .onGloballyPositioned { trackHeightPx = it.size.height.toFloat() }
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta ->
                    isDragging = true
                    if (trackHeightPx > 0f) {
                        val dragRatio = delta / trackHeightPx
                        val targetIndex = (listState.firstVisibleItemIndex + (dragRatio * totalItems)).toInt().coerceIn(0, totalItems - 1)
                        coroutineScope.launch { listState.scrollToItem(targetIndex) }
                    }
                },
                onDragStopped = { isDragging = false }
            )
    ) {
        if (scrollbarInfo != null) {
            val (thumbHeightPx, thumbOffsetPx) = scrollbarInfo!!
            val thumbHeightDp = with(density) { thumbHeightPx.toDp() }
            val thumbOffsetDp = with(density) { thumbOffsetPx.toDp() }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 4.dp)
                    .width(4.dp)
                    .height(thumbHeightDp)
                    .offset(y = thumbOffsetDp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            )
        }
    }
}
