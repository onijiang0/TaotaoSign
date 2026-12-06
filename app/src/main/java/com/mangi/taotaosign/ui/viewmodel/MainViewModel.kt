package com.mangi.taotaosign.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mangi.taotaosign.BuildConfig
import com.mangi.taotaosign.TaotaoSignApplication.Companion.PREFERENCES_KEY
import com.mangi.taotaosign.entity.UserEntity
import com.mangi.taotaosign.service.ConnectionState
import com.mangi.taotaosign.service.LsposedServiceManager
import com.mangi.taotaosign.util.AssetUtil
import com.mangi.taotaosign.util.CommandUtil
import com.mangi.taotaosign.util.DataStore
import com.mangi.taotaosign.util.DirectoryWatcher
import com.mangi.taotaosign.util.TaotaoSignUtil
import com.mangi.taotaosign.util.Files
import com.mangi.taotaosign.util.IconManager
import com.mangi.taotaosign.util.Log
import com.mangi.taotaosign.util.ModuleStatus as ModuleStatusDetector
import com.mangi.taotaosign.util.StatusManager
import com.mangi.taotaosign.util.maps.UserMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 主界面 ViewModel
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {



    // --- 内部状态定义 ---
    sealed class ModuleStatus {
        data object Loading : ModuleStatus()

        /**
         * 无法确认：既没有可靠证据，也无法断定未激活。
         * （例如从未启动过淘宝、或淘宝进程刚被杀导致旧证据失效但尚未来得及验证）
         */
        data class Unknown(val host: ModuleStatusPolicy.Host = ModuleStatusPolicy.Host.UNVERIFIED) : ModuleStatus()
        data object NotActivated : ModuleStatus()
        data class Activated(
            val frameworkName: String,     // 框架名称 (LSPosed, LSPatch...)
            val frameworkVersion: String,  // 版本号 (LSPosed才有，其他可能为空)
            val apiVersion: Int,            // API版本
            val host: ModuleStatusPolicy.Host
        ) : ModuleStatus()
    }

    data class HostLiveState(
        val reachable: Boolean = false,
        val sessionReady: Boolean = false,
        val asacReady: Boolean = false,
        val activeRun: String = "",
        val reason: String = ""
    )



    companion object {
        const val TAG = "MainViewModel"
        var verifuids = TaotaoSignUtil.getFolderList(Files.CONFIG_DIR.absolutePath)
    }

    // 1. 定义状态
    private val prefs = application.getSharedPreferences(PREFERENCES_KEY, Context.MODE_PRIVATE)

    private val _oneWord = MutableStateFlow("正在获取句子...")
    val oneWord: StateFlow<String> = _oneWord.asStateFlow()

    private val _isOneWordLoading = MutableStateFlow(false)
    val isOneWordLoading = _isOneWordLoading.asStateFlow()

    private val _moduleStatus = MutableStateFlow<ModuleStatus>(ModuleStatus.Loading)
    val moduleStatus: StateFlow<ModuleStatus> = _moduleStatus.asStateFlow()

    private val _hostLiveState = MutableStateFlow(HostLiveState())
    val hostLiveState: StateFlow<HostLiveState> = _hostLiveState.asStateFlow()

    fun updateHostLiveState(state: HostLiveState) {
        _hostLiveState.value = state
    }

    private val _activeUser = MutableStateFlow<UserEntity?>(null)
    val activeUser: StateFlow<UserEntity?> = _activeUser.asStateFlow()

    private val _userList = MutableStateFlow<List<UserEntity>>(emptyList())
    val userList: StateFlow<List<UserEntity>> = _userList.asStateFlow()

    // --- 监听器 ---

    // 连接状态变化时在 IO 线程重新读取各自独立的证据。
    private val serviceListener: (ConnectionState) -> Unit = { _ ->
        refreshModuleStatus()
    }


    private var isInitialized = false

    fun initAppLogic() {
        if (isInitialized) return
        isInitialized = true

        viewModelScope.launch(Dispatchers.IO) {
            initEnvironment()
            copyAssets()

            // 加载初始数据
            refreshUserConfigs()
            fetchOneWord()
            // 初始检查状态
            refreshModuleFrameworkStatus()
            refreshActiveUser()
            // 🔥 新增：触发 CommandService 连接
            // 连接成功后，AIDL 回调会自动更新 serviceStatus
            // CommandUtil.connect(getApplication()) // 延迟/按需绑定，避免后台重复拉起

            // 注册监听
            LsposedServiceManager.addConnectionListener(serviceListener)
            startConfigDirectoryObserver()
        }
    }

    override fun onCleared() {
        super.onCleared()
        LsposedServiceManager.removeConnectionListener(serviceListener)
    }



    /**
     * 供 UI 主动触发刷新（例如 Activity onResume）。
     * 框架服务连接和淘宝进程上报是独立证据；文件与 /proc 读取放到 IO 线程。
     */
    fun refreshModuleStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshModuleFrameworkStatus()
        }
    }

    @Synchronized private fun refreshModuleFrameworkStatus() {
        try {
            val valid = StatusManager.readValidStatus(BuildConfig.VERSION_CODE)
            val hostLiveness = valid?.let { StatusManager.checkHostProcess(it.pid) }
            val lspState = LsposedServiceManager.connectionState
            val selfHookFramework = ModuleStatusDetector.getActivatedStatus().takeIf { it == "LSPosed" }
            val result = ModuleStatusPolicy.resolve(
                frameworkConnected = lspState is ConnectionState.Connected,
                validHostReport = valid != null && hostLiveness != StatusManager.ProcessLiveness.DEAD,
                hostConfirmedAlive = hostLiveness == StatusManager.ProcessLiveness.ALIVE,
                selfHookActive = selfHookFramework != null
            )
            _moduleStatus.value = if (result.framework == ModuleStatusPolicy.Framework.ACTIVE) {
                val service = (lspState as? ConnectionState.Connected)?.service
                ModuleStatus.Activated(
                    frameworkName = runCatching { service?.frameworkName }.getOrNull() ?: selfHookFramework.orEmpty(),
                    frameworkVersion = runCatching { service?.frameworkVersion }.getOrNull().orEmpty(),
                    apiVersion = runCatching { service?.apiVersion }.getOrNull() ?: -1,
                    host = result.host
                )
            } else {
                ModuleStatus.Unknown(result.host)
            }
        } catch (t: Throwable) {
            // 检测本身出错时不能假定已激活
            _moduleStatus.value = ModuleStatus.Unknown()
            Log.e(TAG, "refreshModuleFrameworkStatus failed: ${t.message}")
        }
    }

    /**
     * 刷新当前激活用户
     * 从 DataStore (文件) 读取
     */
    private fun refreshActiveUser() {
        try {
            var activeUserEntity = DataStore.get("activedUser", UserEntity::class.java)
            if (activeUserEntity == null || activeUserEntity.showName.isBlank()) {
                val latestUserIds = TaotaoSignUtil.getFolderList(Files.CONFIG_DIR.absolutePath)
                if (latestUserIds.isNotEmpty()) {
                    val uid = latestUserIds[0]
                    UserMap.loadSelf(uid)
                    activeUserEntity = UserMap.get(uid) ?: UserEntity(uid, uid, 1, "用户: $uid", "用户: $uid", "用户: $uid")
                    DataStore.put("activedUser", activeUserEntity)
                }
            }
            _activeUser.value = activeUserEntity
        } catch (e: Exception) {
            Log.e(TAG, "Read active user failed", e)
            _activeUser.value = null
        }
    }

    @OptIn(FlowPreview::class)
    private fun startConfigDirectoryObserver() {
        viewModelScope.launch(Dispatchers.IO) {
            DirectoryWatcher.observeDirectoryChanges(Files.CONFIG_DIR)
                .debounce(100)
                .collectLatest {
                    refreshUserConfigs()
                    refreshActiveUser()
                }
        }
    }

    /**
     * 刷新用户配置
     */
    fun refreshUserConfigs() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val latestUserIds = TaotaoSignUtil.getFolderList(Files.CONFIG_DIR.absolutePath)
                val newList = mutableListOf<UserEntity>()
                for (userId in latestUserIds) {
                    UserMap.loadSelf(userId)
                    UserMap.get(userId)?.let { newList.add(it) }
                }
                _userList.value = newList
            } catch (e: Exception) {
                Log.e(TAG, "Error reloading user configs", e)
            }
        }
    }


    private fun initEnvironment() {
        try {
            LsposedServiceManager.init()
            DataStore.init(Files.CONFIG_DIR)
        } catch (e: Exception) {
            Log.e(TAG, "Environment init failed", e)
        }
    }

    private fun copyAssets() {
        try {
            val ctx = getApplication<Application>()
            AssetUtil.copySoFileToStorage(ctx, AssetUtil.dexkitDestFile)
        } catch (e: Exception) {
            Log.e(TAG, "Asset copy error", e)
        }
    }

    fun fetchOneWord() {
        viewModelScope.launch {
            _isOneWordLoading.value = true
            val startTime = System.currentTimeMillis()
            val result = withContext(Dispatchers.IO) { TaotaoSignUtil.getOneWord() }
            val elapsedTime = System.currentTimeMillis() - startTime
            if (elapsedTime < 2500) delay(500 - elapsedTime)
            _oneWord.value = result
            _isOneWordLoading.value = false
        }
    }

    fun syncIconState(isHidden: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            IconManager.syncIconState(getApplication(), isHidden)
        }
    }
}
