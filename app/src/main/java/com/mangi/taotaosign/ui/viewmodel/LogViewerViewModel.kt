package com.mangi.taotaosign.ui.viewmodel

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.FileObserver
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mangi.taotaosign.R
import com.mangi.taotaosign.TaotaoSignApplication.Companion.PREFERENCES_KEY
import com.mangi.taotaosign.util.Files
import com.mangi.taotaosign.util.Log
import com.mangi.taotaosign.util.ToastUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * 日志 UI 状态
 */
enum class LogCategoryFilter(val label: String) {
    COIN("淘金币"),
    FARM("农场"),
    D11("双11"),
    ALL("全部"),
    ERROR("错误")
}

data class LogUiState(
    val isLoading: Boolean = true,
    val isSearching: Boolean = false,
    val searchQuery: String = "",
    val categoryFilter: LogCategoryFilter = LogCategoryFilter.ALL,
    val isUnifiedLog: Boolean = false,
    val isTruncated: Boolean = false,
    val totalCount: Int = 0,
    val contentRevision: Long = 0,
    val autoScroll: Boolean = true
)

/**
 * 日志查看器 ViewModel
 * 仅在 IO 线程读取最新尾部窗口到内存，UI 渲染完全 O(1) 无主线程磁盘 I/O。
 */
class LogViewerViewModel(application: Application) : AndroidViewModel(application) {

    private val tag = "LogViewerViewModel"

    private val prefs = application.getSharedPreferences(PREFERENCES_KEY, Context.MODE_PRIVATE)
    private val logFontSizeKey = "pref_font_size"

    private val _uiState = MutableStateFlow(LogUiState())
    val uiState = _uiState.asStateFlow()

    private val _fontSize = MutableStateFlow(prefs.getFloat(logFontSizeKey, 12f))
    val fontSize = _fontSize.asStateFlow()

    private val _scrollEvent = Channel<Int>(Channel.BUFFERED)
    val scrollEvent = _scrollEvent.receiveAsFlow()

    private val fileUpdateChannel = Channel<Unit>(Channel.CONFLATED)
    private var fileObserver: FileObserver? = null
    private var currentFilePath: String? = null
    private var searchJob: Job? = null
    private var loadJob: Job? = null
    private var updateJob: Job? = null

    // --- 内存尾部行缓冲 ---
    private val allLines = ArrayList<String>()
    @Volatile
    private var displayLines: List<String> = emptyList()
    private var lastEndedWithNewline: Boolean = true
    private var isTailTruncated: Boolean = false

    private val lastKnownFileSize = AtomicLong(0L)
    private val maxLines = LogTailReader.DEFAULT_MAX_LINES
    private val maxTailBytes = LogTailReader.DEFAULT_MAX_BYTES

    private val updateMutex = Mutex()
    @Volatile
    private var isExporting = false

    @OptIn(FlowPreview::class)
    fun loadLogs(path: String) {
        if (currentFilePath == path && loadJob?.isActive == true) return
        val changedFile = currentFilePath != path
        currentFilePath = path
        val unified = File(path).name.equals("record.log", ignoreCase = true)
        val defaultFilter = if (unified) LogCategoryFilter.COIN else LogCategoryFilter.ALL
        _uiState.update {
            it.copy(
                isUnifiedLog = unified,
                categoryFilter = if (changedFile) defaultFilter else it.categoryFilter
            )
        }

        loadJob?.cancel()
        updateJob?.cancel()

        updateJob = viewModelScope.launch {
            fileUpdateChannel.receiveAsFlow()
                .debounce(250)
                .collectLatest {
                    handleFileUpdate()
                }
        }

        loadJob = viewModelScope.launch {
            stopWatcher()
            _uiState.update { it.copy(isLoading = true, totalCount = 0, isTruncated = false) }

            val file = File(path)
            if (!file.exists() || !file.canRead()) {
                synchronized(allLines) { allLines.clear() }
                displayLines = emptyList()
                _uiState.update { it.copy(isLoading = false, totalCount = 0, isTruncated = false) }
                return@launch
            }

            loadTailContent(file)
            startFileObserver(path)
        }
    }

    private suspend fun loadTailContent(file: File) = withContext(Dispatchers.IO) {
        try {
            val result = LogTailReader.readTail(file, maxBytes = maxTailBytes, maxLines = maxLines)
            ensureActive()
            lastKnownFileSize.set(result.fileSize)
            isTailTruncated = result.truncated
            lastEndedWithNewline = result.fileSize == 0L || runCatching {
                java.io.RandomAccessFile(file, "r").use { raf ->
                    raf.seek(result.fileSize - 1)
                    raf.read() == '\n'.code
                }
            }.getOrDefault(true)

            synchronized(allLines) {
                allLines.clear()
                allLines.addAll(result.lines)
            }
            refreshList()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            val errorMsg = "读取日志失败: ${e.message}"
            Log.error(tag, errorMsg)
            withContext(Dispatchers.Main) {
                _uiState.update { it.copy(isLoading = false) }
                ToastUtil.showToast(getApplication(), errorMsg)
            }
        }
    }

    fun selectCategory(category: LogCategoryFilter) {
        if (_uiState.value.categoryFilter == category) return
        _uiState.update { it.copy(categoryFilter = category, isSearching = true) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch { refreshList() }
    }

    private val modulePrefix = Regex("""^(?:\d+日\s+\d{2}:\d{2}:\d{2}(?:\.\d+)?\s+)?(?:❌\s+|⚠️\s+)?\[([^\]]+)]""")

    private fun matchesCategory(line: String, category: LogCategoryFilter): Boolean = when (category) {
        LogCategoryFilter.ALL -> true
        LogCategoryFilter.COIN -> modulePrefix.find(line)?.groupValues?.get(1) == "CoinTask"
        LogCategoryFilter.FARM -> modulePrefix.find(line)?.groupValues?.get(1) == "FarmTask"
        LogCategoryFilter.D11 -> modulePrefix.find(line)?.groupValues?.get(1) == "D11Task"
        LogCategoryFilter.ERROR -> line.contains("❌") || line.contains("⚠️") ||
            line.contains("失败") || line.contains("Exception") || line.contains("Error")
    }

    private suspend fun refreshList() {
        val requestedState = _uiState.value
        val path = currentFilePath
        val query = requestedState.searchQuery.trim()
        val category = requestedState.categoryFilter

        val filtered = withContext(Dispatchers.Default) {
            val snapshot = synchronized(allLines) { ArrayList(allLines) }
            if (query.isEmpty() && category == LogCategoryFilter.ALL) {
                snapshot
            } else {
                snapshot.filter { line ->
                    ensureActive()
                    (category == LogCategoryFilter.ALL || matchesCategory(line, category)) &&
                        (query.isEmpty() || line.contains(query, ignoreCase = true))
                }
            }
        }

        withContext(Dispatchers.Main.immediate) {
            if (path != currentFilePath || requestedState.searchQuery != _uiState.value.searchQuery ||
                category != _uiState.value.categoryFilter
            ) return@withContext
            publishLines(filtered)
        }
    }

    private fun publishLines(lines: List<String>) {
        displayLines = lines
        _uiState.update {
            it.copy(
                totalCount = lines.size,
                isTruncated = isTailTruncated,
                contentRevision = it.contentRevision + 1,
                isLoading = false,
                isSearching = false
            )
        }

        if (_uiState.value.autoScroll && lines.isNotEmpty()) {
            _scrollEvent.trySend(lines.size - 1)
        }
    }

    fun getLineContent(position: Int): String {
        val lines = displayLines
        return if (position in lines.indices) lines[position] else ""
    }

    private fun startFileObserver(path: String) {
        val file = File(path)
        val parentPath = file.parent ?: return
        fileObserver?.stopWatching()
        val eventMask = FileObserver.MODIFY or FileObserver.CREATE
        val observerFile = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) file else File(parentPath)

        val onFileEvent: (String?) -> Unit = { p ->
            val eventFileName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) null else p
            if (eventFileName == null || eventFileName == file.name) {
                fileUpdateChannel.trySend(Unit)
            }
        }

        fileObserver = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            object : FileObserver(observerFile, eventMask) {
                override fun onEvent(event: Int, p: String?) { onFileEvent(p) }
            }
        } else {
            @Suppress("DEPRECATION")
            object : FileObserver(observerFile.absolutePath, eventMask) {
                override fun onEvent(event: Int, p: String?) { onFileEvent(p) }
            }
        }
        fileObserver?.startWatching()
    }

    private suspend fun handleFileUpdate() = withContext(Dispatchers.IO) {
        val path = currentFilePath ?: return@withContext
        val file = File(path)
        if (!file.exists()) return@withContext

        try {
            updateMutex.withLock {
                ensureActive()
                val currentSize = file.length()
                val lastSize = lastKnownFileSize.get()
                when {
                    currentSize > lastSize -> appendNewLines(file, lastSize)
                    currentSize < lastSize -> loadTailContent(file)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.printStackTrace(tag, "handleFileUpdate failed", e)
        }
    }

    private suspend fun appendNewLines(file: File, fromOffset: Long) = withContext(Dispatchers.IO) {
        val appended = LogTailReader.readAppended(file, fromOffset, maxTailBytes)
        if (appended == null) {
            // 增量超过窗口上限或文件缩小时直接重载最新尾部
            loadTailContent(file)
            return@withContext
        }
        val (chunk, newSize) = appended
        lastKnownFileSize.set(newSize)
        val endsWithNewline = chunk.endsWith("\n")
        val newParts = LogTailReader.splitLines(chunk)

        synchronized(allLines) {
            if (!lastEndedWithNewline && allLines.isNotEmpty() && newParts.isNotEmpty()) {
                allLines[allLines.lastIndex] = allLines.last() + newParts.first()
                if (newParts.size > 1) {
                    allLines.addAll(newParts.subList(1, newParts.size))
                }
            } else {
                allLines.addAll(newParts)
            }
            val excess = allLines.size - maxLines
            if (excess > 0) {
                allLines.subList(0, excess).clear()
                isTailTruncated = true
            }
        }
        lastEndedWithNewline = endsWithNewline
        refreshList()
    }

    fun search(query: String) {
        searchJob?.cancel()
        _uiState.update { it.copy(searchQuery = query, isSearching = true) }
        searchJob = viewModelScope.launch {
            if (query.isNotEmpty()) {
                delay(200)
            }
            refreshList()
        }
    }

    fun clearLogFile(context: Context) {
        val path = currentFilePath ?: return
        val clearAll = _uiState.value.isUnifiedLog
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (clearAll) {
                    val result = com.mangi.taotaosign.ui.LogCleanup.clear(Files.LOG_DIR)
                    synchronized(allLines) { allLines.clear() }
                    isTailTruncated = false
                    lastKnownFileSize.set(0L)
                    refreshList()
                    val msg = if (result.failures.isNotEmpty()) {
                        "已清空 ${result.deleted} 个日志，失败：${result.failures.joinToString("、")}"
                    } else {
                        "已清空全部日志（备份已保留）"
                    }
                    withContext(Dispatchers.Main) { ToastUtil.showToast(context, msg) }
                } else if (Files.clearFile(File(path))) {
                    synchronized(allLines) { allLines.clear() }
                    isTailTruncated = false
                    lastKnownFileSize.set(0L)
                    refreshList()
                    withContext(Dispatchers.Main) {
                        ToastUtil.showToast(context, "文件已清空")
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        ToastUtil.showToast(context, "清空失败")
                    }
                }
            } catch (e: Exception) {
                Log.printStackTrace(tag, "Clear error", e)
                withContext(Dispatchers.Main) {
                    ToastUtil.showToast(context, "清空异常: ${e.message}")
                }
            }
        }
    }

    fun exportLogFile(context: Context) {
        val path = currentFilePath ?: return
        if (isExporting) {
            ToastUtil.showToast(context, "正在导出，请稍候…")
            return
        }
        isExporting = true
        val appCtx = context.applicationContext
        ToastUtil.showToast(appCtx, "正在导出日志…")
        viewModelScope.launch(Dispatchers.IO) {
            val msg = try {
                val file = File(path)
                if (!file.exists()) {
                    "源文件不存在"
                } else {
                    val exportFile = Files.exportFile(file, true)
                    if (exportFile != null && exportFile.exists()) {
                        "${appCtx.getString(R.string.file_exported)} ${exportFile.path}"
                    } else {
                        "导出失败"
                    }
                }
            } catch (e: Exception) {
                Log.printStackTrace(tag, "Export error", e)
                "导出异常: ${e.message}"
            } finally {
                isExporting = false
            }
            withContext(Dispatchers.Main) {
                ToastUtil.showToast(appCtx, msg)
            }
        }
    }

    private fun saveFontSize(size: Float) {
        prefs.edit { putFloat(logFontSizeKey, size) }
    }

    fun increaseFontSize() {
        _fontSize.update { current ->
            val newValue = (current + 2f).coerceAtMost(30f)
            saveFontSize(newValue)
            newValue
        }
    }

    fun decreaseFontSize() {
        _fontSize.update { current ->
            val newValue = (current - 2f).coerceAtLeast(8f)
            saveFontSize(newValue)
            newValue
        }
    }

    fun scaleFontSize(factor: Float) {
        _fontSize.update { current ->
            val newValue = (current * factor).coerceIn(8f, 50f)
            saveFontSize(newValue)
            newValue
        }
    }

    fun resetFontSize() {
        _fontSize.value = 12f
        saveFontSize(12f)
    }

    fun toggleAutoScroll(enabled: Boolean) {
        if (_uiState.value.autoScroll == enabled) return
        _uiState.update { it.copy(autoScroll = enabled) }
        if (enabled) viewModelScope.launch {
            val size = _uiState.value.totalCount
            if (size > 0) _scrollEvent.send(size - 1)
        }
    }

    private fun stopWatcher() {
        try {
            fileObserver?.stopWatching()
            fileObserver = null
        } catch (e: Exception) {
            Log.printStackTrace(tag, "stopWatcher failed", e)
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopWatcher()
        loadJob?.cancel()
        searchJob?.cancel()
        updateJob?.cancel()
    }
}
