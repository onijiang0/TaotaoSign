package com.mangi.taotaosign.util

import android.annotation.SuppressLint
import android.content.Context
import com.mangi.taotaosign.data.General
import de.robv.android.xposed.XposedHelpers
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.MessageDigest

/**
 * 用于处理Assets资源文件的工具类
 */
object AssetUtil {
    private val TAG: String = AssetUtil::class.java.simpleName
    const val DEXKIT_OS = "libdexkit.so"
    private var destDir: String = Files.MAIN_DIR.absolutePath + File.separator + "lib"
    var dexkitDestFile: File = File(destDir, DEXKIT_OS)

    private fun compareMD5(file1: String, file2: String): Boolean {
        try {
            val md51 = getMD5(file1)
            val md52 = getMD5(file2)
            if (md51 == null || md52 == null || md51.isEmpty() || md52.isEmpty()) {
                return false
            }
            return md51 == md52
        } catch (e: Exception) {
            Log.error(TAG, "Failed to compare MD5: " + e.message)
            return false
        }
    }


    private fun getMD5(filePath: String): String? {
        try {
            val file = File(filePath)
            if (!file.isFile) {
                return null // 文件无效时返回null
            }
            val digest = MessageDigest.getInstance("MD5")
            FileInputStream(file).use { `in` ->  // 使用try-with-resources
                val buffer = ByteArray(1024)
                var len: Int
                while ((`in`.read(buffer).also { len = it }) != -1) {
                    digest.update(buffer, 0, len)
                }
            }
            val digestBytes = digest.digest()
            return BigInteger(1, digestBytes).toString(16)
        } catch (e: Exception) {
            Log.error(TAG, "Failed to get MD5: " + e.message)
            return null // 异常时返回null
        }
    }


    /**
     * 从应用安装目录复制so库到模块私有目录
     *
     * @param context 上下文
     * @param destFile  目标so库文件
     * @return 复制是否成功
     */
    fun copySoFileToStorage(context: Context, destFile: File): Boolean {
        try {
            if (context.packageName != General.MODULE_PACKAGE_NAME) {
                Log.w(TAG, "当前是宿主进程，不向外部 media 预拷贝 so；由 APK 内置兜底解析")
                return false
            }
            Files.ensureDir(File(destDir))
            val sourceFile = getModuleNativeLibraryFile(context, destFile.name) ?: return false
            val sourceDir = sourceFile.absolutePath
//            Log.error(TAG, "Copying SO file from $sourceDir to ${destFile.absolutePath}")
            if (destFile.exists() && compareMD5(sourceDir, destFile.absolutePath)) {
                return true
            }
            FileInputStream(sourceDir).use { fis ->
                FileOutputStream(destFile).use { fos ->
                    val buffer = ByteArray(4096)
                    var length: Int
                    while ((fis.read(buffer).also { length = it }) > 0) {
                        fos.write(buffer, 0, length)
                    }
                    fos.flush()
                    Log.record(
                        TAG,
                        "Copied ${destFile.name} from $sourceDir ${destFile.absolutePath}"
                    )
                    setExecutablePermissions(destFile)
                    return true
                }
            }
        } catch (e: Exception) {
            Log.error(TAG, "Failed to copy SO file: " + e.message)
            return false
        }
    }

    /**
     * 从模块私有目录复制so库到应用安装目录
     * @param context 上下文
     * @param sourceFile  源so库文件
     * @return 复制是否成功
     */
    fun copyStorageSoFileToPrivateDir(context: Context, sourceFile: File): File? {
        val targetDir = File(context.codeCacheDir, "lib")
        val targetFile = File(targetDir, sourceFile.name)

        if (sourceFile.isFile && sourceFile.length() > 0L) {
            Log.i(TAG, "使用外部 media 路径的 ${sourceFile.name}: ${sourceFile.absolutePath}")
            copyToPrivateDir(sourceFile, targetFile)?.let { return it }
            Log.w(TAG, "外部 media so 复制失败，继续尝试 APK 内置 so")
        } else {
            Log.w(TAG, "外部 media so 不存在: ${sourceFile.absolutePath}")
        }

        val moduleSoFile = getModuleNativeLibraryFile(context, sourceFile.name)
        if (moduleSoFile != null) {
            Log.i(TAG, "使用 APK 内置 ${sourceFile.name} (来自模块 nativeLibraryDir): ${moduleSoFile.absolutePath}")
            copyToPrivateDir(moduleSoFile, targetFile)?.let { return it }
            Log.w(TAG, "模块 APK 内置 so 复制失败，继续检查私有目录缓存")
        }

        if (targetFile.isFile && targetFile.length() > 0L) {
            Log.i(TAG, "使用私有目录缓存的 ${sourceFile.name}: ${targetFile.absolutePath}")
            setExecutablePermissions(targetFile)
            return targetFile
        }

        Log.error(TAG, "SO file not exists: 所有来源均无 ${sourceFile.name}")
        return null
    }

    /** 获取模块自身的 ApplicationInfo，避免误用宿主应用的 nativeLibraryDir。 */
    private fun getModuleNativeLibraryFile(context: Context, fileName: String): File? {
        try {
            val moduleInfo = context.packageManager.getApplicationInfo(General.MODULE_PACKAGE_NAME, 0)
            val appInfoFile = File(moduleInfo.nativeLibraryDir, fileName)
            if (appInfoFile.isFile && appInfoFile.length() > 0L) return appInfoFile
            Log.w(TAG, "模块自身 ApplicationInfo.nativeLibraryDir 中没有有效 so: ${appInfoFile.absolutePath}")
        } catch (e: Exception) {
            Log.w(TAG, "当前进程无法查询模块 ApplicationInfo，改从模块类加载器解析: ${e.message}")
        }

        // Xposed 加载的模块类使用模块自己的 ClassLoader；findLibrary 会在该加载器的
        // nativeLibraryDir 中解析，避免误用宿主淘宝的 ApplicationInfo/nativeLibraryDir。
        val libraryName = fileName.removePrefix("lib").removeSuffix(".so")
        val loaderPath = try {
            XposedHelpers.callMethod(AssetUtil::class.java.classLoader, "findLibrary", libraryName) as? String
        } catch (e: Exception) {
            Log.w(TAG, "从模块 ClassLoader 解析 native so 失败: ${e.message}")
            null
        }
        if (loaderPath != null) {
            val loaderFile = File(loaderPath)
            val normalizedPath = loaderFile.absolutePath.replace('\\', '/')
            if (loaderFile.isFile && loaderFile.length() > 0L && normalizedPath.contains(General.MODULE_PACKAGE_NAME)) {
                return loaderFile
            }
            Log.w(TAG, "ClassLoader 返回的 so 不属于模块安装目录或文件无效: $loaderPath")
        }
        return null
    }

    /** 拷贝到 codeCacheDir/lib；目标长度与源文件一致时保留现有文件。 */
    private fun copyToPrivateDir(sourceFile: File, targetFile: File): File? {
        return try {
            if (!sourceFile.isFile || sourceFile.length() <= 0L) return null
            Files.ensureDir(targetFile.parentFile)
            if (targetFile.isFile && targetFile.length() == sourceFile.length()) {
                setExecutablePermissions(targetFile)
                return targetFile
            }
            FileInputStream(sourceFile).use { fis ->
                FileOutputStream(targetFile).use { fos ->
                    val buffer = ByteArray(4096)
                    var length: Int
                    while ((fis.read(buffer).also { length = it }) > 0) {
                        fos.write(buffer, 0, length)
                    }
                    fos.flush()
                }
            }
            if (targetFile.length() != sourceFile.length()) {
                val copiedLength = targetFile.length()
                targetFile.delete()
                Log.w(TAG, "so 拷贝后长度校验失败: ${sourceFile.length()} != $copiedLength")
                return null
            }
            Log.record(TAG, "Copied ${sourceFile.name} from ${sourceFile.absolutePath} to ${targetFile.absolutePath}")
            setExecutablePermissions(targetFile)
            targetFile
        } catch (e: Exception) {
            Log.w(TAG, "复制 ${sourceFile.name} 到私有目录失败: ${e.message}")
            null
        }
    }


    /**
     * 设置目标文件的执行权限
     *
     * @param file so库文件
     */
    private fun setExecutablePermissions(file: File) {
        try {
            if (file.exists()) {
                val execSuccess = file.setExecutable(true, false)
                @SuppressLint("SetWorldReadable") val readSuccess = file.setReadable(true, false)
                if (!execSuccess) {
                    Log.error(TAG, "Failed to set executable permission for " + file.absolutePath)
                }
                if (!readSuccess) {
                    Log.error(TAG, "Failed to set readable permission for " + file.absolutePath)
                }
            }
        } catch (e: Exception) {
            Log.error(TAG, "Failed to set file permissions: " + e.message)
        }
    }
}
