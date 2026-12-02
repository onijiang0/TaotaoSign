package com.mangi.taotaosign.ui.extension

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.net.toUri
import com.mangi.taotaosign.entity.UserEntity
import com.mangi.taotaosign.ui.SettingActivity
import com.mangi.taotaosign.util.Log
import com.mangi.taotaosign.util.ToastUtil

/**
 * 扩展函数：打开浏览器
 */

fun Context.openUrl(url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri())
        startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(this, "未找到可用的浏览器", Toast.LENGTH_SHORT).show()
    }
}

fun joinQQGroup(context: Context) {
    val intent = Intent()
//    intent.data = Uri.parse("mqqopensdkapi://bizAgent/qm/qr?url=http%3A%2F%2Fqm.qq.com%2Fcgi-bin%2Fqm%2Fqr%3Ffrom%3Dapp%26p%3Dandroid%26jump_from%3Dwebapi%26k%3D$key")
    // 或者使用更通用的协议：
    intent.data = Uri.parse("mqqapi://card/show_pslcard?src_type=internal&version=1&card_type=group&uin=1002616652")
//    intent.data = Uri.parse("mqqapi://card/show_pslcard?src_type=internal&version=1&uin=1002616652&card_type=group&source=qrcode")

    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        // 如果没安装 QQ 或唤起失败，回退到打开网页
        try {
            val webIntent = Intent(Intent.ACTION_VIEW, "https://qm.qq.com/q/Aj0Xby6AGQ".toUri()) // 这里的 URL 结构可能需要根据实际生成的链接调整
            context.startActivity(webIntent)
        } catch (e2: Exception) {
            Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show()
        }
    }
}


fun Context.performNavigationToSettings(user: UserEntity) {
    Log.record("载入用户配置 ${user.showName}")
    try {
        val intent = Intent(this, SettingActivity::class.java).apply {
            putExtra("userId", user.userId)
            putExtra("userName", user.showName)
        }
        startActivity(intent)
    } catch (e: Exception) {
        ToastUtil.showToast(this, "无法启动设置页面: ${e.message}")
    }
}

