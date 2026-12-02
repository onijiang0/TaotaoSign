package com.mangi.taotaosign.hook.lsp100

import de.robv.android.xposed.XposedBridge
import com.mangi.taotaosign.data.General
import com.mangi.taotaosign.hook.ApplicationHook
import com.mangi.taotaosign.hook.XposedEnv
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

/**
 * LSPosed Modern API 100 模块入口
 */
class HookEntry(
    base: XposedInterface, param: XposedModuleInterface.ModuleLoadedParam
) : XposedModule(base, param) {
    val tag = "TaoTaoSignLsp100Entry"
    private val processName = param.processName
    var customHooker: ApplicationHook? = null

    init {
        customHooker = ApplicationHook()
        customHooker?.xposedInterface = base
        XposedBridge.log("$tag: Initialized for process $processName")

        val baseFw = "${base.frameworkName} ${base.frameworkVersion} ${base.frameworkVersionCode} target_model_process: ${base.applicationInfo.processName}"
        XposedBridge.log("$tag: Framework from base: $baseFw")
    }

    /**
     * 当模块作用域内的应用进程启动时，框架回调此方法
     */
    override fun onPackageLoaded(param: XposedModuleInterface.PackageLoadedParam) {
        try {
            if (General.PACKAGE_NAME != param.packageName) return
            if (General.PACKAGE_NAME != processName) return
            XposedEnv.classLoader = param.classLoader
            XposedEnv.appInfo = param.applicationInfo
            XposedEnv.packageName = param.packageName
            XposedEnv.processName = processName
            customHooker?.loadPackage(param)
            XposedBridge.log("$tag: Hooking ${param.packageName} in process $processName")
        } catch (e: Throwable) {
            XposedBridge.log("$tag: Hook failed - ${e.message}")
            XposedBridge.log(e)
        }
    }
}
