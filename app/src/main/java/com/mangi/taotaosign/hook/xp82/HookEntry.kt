package com.mangi.taotaosign.hook.xp82

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import com.mangi.taotaosign.data.General
import com.mangi.taotaosign.hook.ApplicationHook
import com.mangi.taotaosign.hook.XposedEnv

/**
 * Xposed 框架入口
 */
class HookEntry : IXposedHookLoadPackage {

    private val tag = "Xp82Entry"
    private var customHooker: ApplicationHook? = null

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        try {
            // 模块自身 Self-Hook: 报告已激活状态给 UI
            if (lpparam.packageName == General.MODULE_PACKAGE_NAME) {
                try {
                    XposedHelpers.findAndHookMethod(
                        "com.mangi.taotaosign.util.ModuleStatus",
                        lpparam.classLoader,
                        "getActivatedStatus",
                        XC_MethodReplacement.returnConstant("LSPosed")
                    )
                } catch (e: Throwable) {
                    XposedBridge.log("$tag: Self-hook failed: ${e.message}")
                }
                return
            }

            // 仅在目标应用（手机淘宝）执行
            if (lpparam.packageName != General.PACKAGE_NAME) {
                return
            }

            // 严格限制：只在手机淘宝主进程执行！绝对严禁注入 WebView 渲染进程、沙盒进程及 channel 等子进程，否则会导致网页打不开或崩溃
            if (lpparam.processName != General.PACKAGE_NAME) {
                return
            }
            XposedEnv.classLoader = lpparam.classLoader
            XposedEnv.appInfo = lpparam.appInfo
            XposedEnv.packageName = lpparam.packageName
            XposedEnv.processName = lpparam.processName

            customHooker = ApplicationHook()

            XposedBridge.log("$tag: Hooking ${lpparam.packageName} in process ${lpparam.processName}")
            customHooker?.loadPackageCompat(lpparam)

        } catch (e: Throwable) {
            XposedBridge.log("$tag: Hook failed - ${e.message}")
            XposedBridge.log(e)
        }
    }
}
