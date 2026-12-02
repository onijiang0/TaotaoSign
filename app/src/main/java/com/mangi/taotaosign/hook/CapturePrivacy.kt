package com.mangi.taotaosign.hook

import kotlinx.serialization.json.*
import java.net.URI
import java.net.URLDecoder

/** Fail closed for malformed data; never write raw credentials on parse failure. */
object CapturePrivacy {
    /**
     * 测试模式旁路。由设置项「测试模式：关闭日志脱敏」驱动，默认关闭（即默认仍然脱敏）。
     * 通过 provider 延迟取值，脱敏逻辑不直接依赖配置层，单元测试无需 Android 环境。
     */
    @Volatile
    private var bypassProvider: () -> Boolean = { false }

    /** 每个进程只提示一次，避免每行日志都刷警告。 */
    @Volatile
    private var bypassWarned = false

    fun setBypassProvider(provider: () -> Boolean) {
        bypassProvider = provider
    }

    /** 旁路生效时在日志里留一条醒目标记，避免日后把明文日志误认为脱敏失效。 */
    private fun warnOnceIfBypassed() {
        if (bypassWarned) return
        bypassWarned = true
        try {
            com.mangi.taotaosign.util.Log.capture(
                "!!!!! [NO-MASK] 测试模式已开启：日志写原始凭证，不脱敏 !!!!!"
            )
        } catch (_: Throwable) {
            // 日志不可用时不能影响脱敏判断本身。
        }
    }

    private val secret = Regex("(?i)(asac|token|cookie|session|authorization|password|passwd|secret|signature|(^|_)sign($|_)|userid|user_id|(^|_)uid($|_)|(^|_)sid($|_)|cloudsailsid|shorttfs|phone|mobile|address|receiver|realname|deviceid|imei|utdid|email|accesskey|api_?key|openid|account|nickname|ticket)")
    private val email = Regex("(?i)[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}")
    private val phone = Regex("(?<!\\d)(?:\\+?86[ -]?)?1[3-9]\\d{9}(?!\\d)")

    /**
     * 渲染/展示控制类：可任意变化，不影响任务身份。
     */
    private val displayKeys = setOf(
        "disablenav", "x-ssr", "x-sec", "pha_h5", "pha_nav", "uniapp_id", "uniapp_page",
        "largescreenstyle", "status_bar_transparent", "forcethemis", "miniappsourcechannel",
        "mediafrom", "prespm", "prismtrace", "prismchannel", "utparam", "spma", "spmb", "spm", "scm"
    )

    /**
     * 任务标识类：随任务变化，但必须原样透传；日志需要看到原值才能对照到具体任务。
     */
    private val taskKeys = setOf(
        "sceneid", "scenecode", "deliveryid", "implid", "activityid", "taskid", "tasktype",
        "hd_from_id", "bizcode", "subbizcode", "awardindex", "samplingrate", "originqueryid",
        "isreportexposure", "taskamount", "entranceposition", "class", "from", "source",
        "coinsecuritydeliveryid", "coinsecuritysceneid", "orderdeliveryid", "ordersceneid",
        "ptsm", "adscene", "channelsrp", "testid", "itemid", "skuid"
    )

    /**
     * 可安全接受变化的字段白名单（小写比较）。
     *
     * 凭证类（asac / fromToken / hd_sid / cloudSailSid / shortTfs / utdid 等）永不入表。
     */
    private val safeQueryKeys: Set<String> = displayKeys + taskKeys

    /** 白名单键的值：不限字符集，但限制长度，避免整段报文被塞进查询串。 */
    private val safeQueryValue = Regex("^[^\\s&]{0,512}$")
    private const val hidden = "[REDACTED]"

    fun sanitize(value: String): String = if (bypassProvider()) {
        warnOnceIfBypassed()
        value
    } else try {
        if (looksLikeUrl(value)) sanitizeUrl(value)
        else clean(Json.parseToJsonElement(value), 0).toString()
    } catch (_: Exception) {
        "[内容无法安全解析，已隐藏]"
    }

    private fun clean(element: JsonElement, depth: Int): JsonElement {
        if (depth > 12) return JsonPrimitive(hidden)
        return when (element) {
            is JsonObject -> JsonObject(element.mapValues { (key, child) ->
                // 白名单键即使是任务标识也原样保留；凭证类仍然打码。
                if (key.lowercase() !in safeQueryKeys && secret.containsMatchIn(key)) JsonPrimitive(hidden)
                else clean(child, depth + 1)
            })
            is JsonArray -> JsonArray(element.map { clean(it, depth + 1) })
            is JsonPrimitive -> {
                if (!element.isString) element else {
                    val content = element.content
                    when {
                        looksLikeUrl(content) -> JsonPrimitive(sanitizeUrl(content))
                        content.trimStart().startsWith("{") || content.trimStart().startsWith("[") ->
                            JsonPrimitive(try { clean(Json.parseToJsonElement(content), depth + 1).toString() } catch (_: Exception) { hidden })
                        else -> JsonPrimitive(phone.replace(email.replace(content, hidden), hidden))
                    }
                }
            }
        }
    }

    private fun looksLikeUrl(s: String): Boolean = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(s)

    private fun sanitizeUrl(value: String): String {
        val uri = URI(value)
        val query = uri.rawQuery?.split('&')?.joinToString("&") { pair ->
            val key = pair.substringBefore('=')
            val decoded = try { URLDecoder.decode(key, "UTF-8").lowercase() } catch (_: Exception) { "" }
            if (!pair.contains('=')) key else key + "=" +
                if (decoded in safeQueryKeys && pair.substringAfter('=').matches(safeQueryValue)) pair.substringAfter('=') else hidden
        }
        val authority = uri.rawAuthority?.substringAfterLast('@') ?: return hidden
        val base = "${uri.scheme}://$authority" + if (uri.rawPath.isNullOrEmpty()) "" else "/$hidden"
        return base + (query?.let { "?$it" } ?: "")
    }
}
