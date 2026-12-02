package com.mangi.taotaosign.ui.screen

import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangi.taotaosign.BuildConfig
import com.mangi.taotaosign.util.CommandUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DeviceInfoCard(info: Map<String, String>) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
        elevation = CardDefaults.cardElevation(4.dp)//阴影
    ) {
        Column(
            modifier = Modifier
                .padding(8.dp),
        ) {
            info.forEach { (label, value) ->
                Text(text = "$label: $value", fontSize = 14.sp, style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(1.dp))
            }
        }
    }
}

object DeviceInfoUtil {

    private suspend fun getProp(context: Context, prop: String): String {
        return CommandUtil.executeCommand(context, "getprop $prop")?.trim() ?: ""
    }


    private suspend fun getDeviceName(context: Context): String {
        val candidates = listOf(
            "ro.product.marketname",//miui
            "ro.vendor.oplus.market.enname",//oplus
            "ro.vendor.oplus.market.name",//realme
            "ro.vivo.market.name",//vivo
            "ro.config.marketing_name",//huawei/honor
            "ro.product.model",//兜底
        )
        for (prop in candidates) {
            val value = getProp(context, prop)
            if (value.isNotBlank()) return value
        }
        return "${Build.BRAND} ${Build.MODEL}"
    }

    suspend fun showInfo(context: Context): Map<String, String> = withContext(Dispatchers.IO) {
        val deviceName = getDeviceName(context)

        mapOf(
            "Product" to "${Build.MANUFACTURER} ${Build.PRODUCT}",
            "Device" to deviceName,
            "Android Version" to "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
            "System Version" to "${Build.DISPLAY}",
            "Build Date" to "${BuildConfig.BUILD_DATE} ${BuildConfig.BUILD_TIME}"
        )
    }
}
