package com.mangi.taotaosign.util

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URLDecoder
import java.util.Locale
import kotlin.random.Random

enum class JumpExecutionMode(val code: Int, val label: String) {
    SMART_FAKE(0, "全部静默伪装（含强回调·风险较高）"),
    FAKE_ONLY_SKIP_CALLBACK(1, "仅伪装端内可完成项（默认·跳过强回调App）"),
    HYBRID_CALLBACK_REAL(2, "混合模式（强回调拉起外部App）"),
    ALL_REAL(3, "全部真实跳转");

    companion object {
        val labels: Array<String?> = entries.map { it.label }.toTypedArray()

        fun fromCode(code: Int?): JumpExecutionMode = entries.firstOrNull { it.code == code } ?: FAKE_ONLY_SKIP_CALLBACK
    }
}

enum class JumpProtocol {
    WANGZHUAN_VIDEO,
    INSTANT_CLICK_JUMP,
    XIANYU_LANDING_JUMP,
    CLOUDSAIL_SECURITY_AD,
    ECOSYSTEM_FAKEABLE_JUMP,
    EXTERNAL_CALLBACK_SWITCH,
    IMMERSIVE_BROWSE
}

/**
 * 基于真实抓包对齐的跳转协议分类、策略决策与载荷构造器。
 * 纯 Kotlin 实现，不依赖 Android/Xposed，供生产任务与 JVM 单测共同使用。
 */
object JumpTaskPolicy {

    private val EXTERNAL_CALLBACK_SCHEMES = listOf(
        "alipays://",
        "ksnebula://",
        "snssdk",
        "imeituan://",
        "qtt://",
        "cainiao://",
        "baiduboxapp://",
        "com.greenpoint://",
        "dianping://"
    )

    private val EXTERNAL_CALLBACK_TITLES = listOf(
        "快手",
        "美团",
        "头条",
        "趣头条",
        "菜鸟",
        "百度",
        "支付宝",
        "蚂蚁庄园",
        "中国移动",
        "大众点评"
    )

    fun isCloudsailSecurityAd(
        assetsType: String = "",
        actionType: String = "",
        action: String = ""
    ): Boolean {
        val normType = assetsType.trim()
        val normActionType = actionType.trim()
        val normAction = action.trim()
        return normType.equals("cloudsail", ignoreCase = true) ||
            normActionType.equals("ACTION_ND", ignoreCase = true) ||
            normAction.contains("coinSecurityDeliveryId", ignoreCase = true) ||
            normAction.contains("hdSecurity=", ignoreCase = true) ||
            normAction.contains("stay_track_bucket", ignoreCase = true) ||
            normAction.contains("ku.m.taobao.com", ignoreCase = true) ||
            normAction.contains("kus.m.taobao.com", ignoreCase = true)
    }

    fun classify(
        taskType: String,
        actionType: String,
        action: String,
        title: String,
        androidAppName: String = "",
        assetsType: String = ""
    ): JumpProtocol {
        val normAction = action.trim()
        val normTitle = title.trim()
        val normType = taskType.trim()
        val normActionType = actionType.trim()

        if (normAction.contains("bizCode=wangzhuan", ignoreCase = true) ||
            (normAction.contains("gameId=", ignoreCase = true) &&
                normAction.contains("sceneSource=taojinbi", ignoreCase = true))
        ) {
            return JumpProtocol.WANGZHUAN_VIDEO
        }

        if (normAction.contains("s.click.taobao.com", ignoreCase = true)) {
            return JumpProtocol.INSTANT_CLICK_JUMP
        }

        if (normAction.startsWith("fleamarket://", ignoreCase = true) ||
            normAction.contains("goofish.com", ignoreCase = true) ||
            normTitle.contains("闲鱼")
        ) {
            return JumpProtocol.XIANYU_LANDING_JUMP
        }

        if (normAction.startsWith("taobaolite://", ignoreCase = true) ||
            normAction.startsWith("sinaweibo://", ignoreCase = true)
        ) {
            return JumpProtocol.ECOSYSTEM_FAKEABLE_JUMP
        }

        val isExternalCallback = EXTERNAL_CALLBACK_SCHEMES.any { normAction.startsWith(it, ignoreCase = true) } ||
            androidAppName.isNotBlank() ||
            EXTERNAL_CALLBACK_TITLES.any { normTitle.contains(it) } ||
            normActionType.equals("ALIPAY_SWITCH", ignoreCase = true) ||
            normActionType.equals("SYSTEM_SWITCH", ignoreCase = true)
        if (isExternalCallback) {
            return JumpProtocol.EXTERNAL_CALLBACK_SWITCH
        }

        if (isCloudsailSecurityAd(assetsType, normActionType, normAction)) {
            return JumpProtocol.CLOUDSAIL_SECURITY_AD
        }

        val isExplicitBrowse = normType in setOf("task_browse", "system_task_browse")
        if (isExplicitBrowse || isTimedBrowseJump(normTitle, "")) {
            return JumpProtocol.IMMERSIVE_BROWSE
        }

        val isEcosystemJump = normType in setOf("task_jump", "system_task_open", "task_open") ||
            normAction.contains("prismChannel=poplayer", ignoreCase = true) ||
            normTitle.contains("去逛逛") ||
            normTitle.contains("打开") ||
            normTitle.startsWith("去")
        if (isEcosystemJump) {
            return JumpProtocol.ECOSYSTEM_FAKEABLE_JUMP
        }

        return JumpProtocol.IMMERSIVE_BROWSE
    }

    private val TIMED_BROWSE_PATTERN = Regex("""(?:浏览|停留|观看|逛)\s*\d+\s*秒|\d+\s*秒""")

    fun isTimedBrowseJump(title: String, desc: String = ""): Boolean =
        TIMED_BROWSE_PATTERN.containsMatchIn("$title $desc")

    fun shouldUseQuickFlashRealJump(
        protocol: JumpProtocol,
        quickReturnEnabled: Boolean,
        title: String = "",
        desc: String = ""
    ): Boolean = quickReturnEnabled &&
        (protocol == JumpProtocol.EXTERNAL_CALLBACK_SWITCH || protocol == JumpProtocol.XIANYU_LANDING_JUMP) &&
        !isTimedBrowseJump(title, desc)

    fun shouldSkip(protocol: JumpProtocol, mode: JumpExecutionMode): Boolean {
        return mode == JumpExecutionMode.FAKE_ONLY_SKIP_CALLBACK &&
            protocol == JumpProtocol.EXTERNAL_CALLBACK_SWITCH
    }

    fun shouldUseFakeJump(
        protocol: JumpProtocol,
        mode: JumpExecutionMode,
        quickReturnEnabled: Boolean = false,
        title: String = "",
        desc: String = ""
    ): Boolean {
        if (protocol == JumpProtocol.CLOUDSAIL_SECURITY_AD) return true
        if (shouldUseQuickFlashRealJump(protocol, quickReturnEnabled, title, desc)) return false
        return when (mode) {
            JumpExecutionMode.SMART_FAKE -> true
            JumpExecutionMode.FAKE_ONLY_SKIP_CALLBACK -> true
            JumpExecutionMode.HYBRID_CALLBACK_REAL ->
                protocol != JumpProtocol.EXTERNAL_CALLBACK_SWITCH &&
                    protocol != JumpProtocol.XIANYU_LANDING_JUMP
            JumpExecutionMode.ALL_REAL ->
                protocol == JumpProtocol.WANGZHUAN_VIDEO ||
                    protocol == JumpProtocol.INSTANT_CLICK_JUMP
        }
    }

    fun shouldDeferToEndOfRound(
        protocol: JumpProtocol,
        mode: JumpExecutionMode,
        quickReturnEnabled: Boolean = false,
        title: String = "",
        desc: String = ""
    ): Boolean =
        (protocol == JumpProtocol.EXTERNAL_CALLBACK_SWITCH || protocol == JumpProtocol.XIANYU_LANDING_JUMP) &&
            !shouldUseFakeJump(protocol, mode, quickReturnEnabled, title, desc)

    fun stayDurationMs(
        protocol: JumpProtocol,
        useFakeJump: Boolean,
        quickReturnEnabled: Boolean = false,
        title: String = "",
        desc: String = "",
        random: Random = Random.Default
    ): Long {
        if (!useFakeJump) {
            return if (shouldUseQuickFlashRealJump(protocol, quickReturnEnabled, title, desc)) {
                random.nextLong(2_500L, 4_001L)
            } else {
                random.nextLong(5_000L, 7_501L)
            }
        }
        return when (protocol) {
            JumpProtocol.WANGZHUAN_VIDEO -> random.nextLong(7_500L, 10_501L)
            JumpProtocol.INSTANT_CLICK_JUMP -> random.nextLong(2_500L, 4_501L)
            JumpProtocol.CLOUDSAIL_SECURITY_AD, JumpProtocol.IMMERSIVE_BROWSE ->
                random.nextLong(16_000L, 20_001L)
            JumpProtocol.ECOSYSTEM_FAKEABLE_JUMP ->
                if (isTimedBrowseJump(title, desc)) random.nextLong(16_000L, 20_001L)
                else random.nextLong(6_000L, 10_001L)
            JumpProtocol.EXTERNAL_CALLBACK_SWITCH, JumpProtocol.XIANYU_LANDING_JUMP ->
                if (isTimedBrowseJump(title, desc)) random.nextLong(16_000L, 20_001L)
                else random.nextLong(6_000L, 9_501L)
        }
    }

    fun requiresStartTrigger(protocol: JumpProtocol): Boolean = false

    fun isDefaultFakeMode(modeCode: Int?): Boolean = JumpExecutionMode.fromCode(modeCode) != JumpExecutionMode.ALL_REAL

    fun extractQueryParams(url: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return result
        val beforeHash = trimmed.substringBefore('#')
        val afterHash = trimmed.substringAfter('#', "")
        val queries = listOf(
            beforeHash.substringAfter('?', ""),
            afterHash.substringAfter('?', "")
        )
        for (query in queries) {
            if (query.isEmpty()) continue
            for (part in query.split('&')) {
                if (part.isEmpty()) continue
                val eq = part.indexOf('=')
                val rawKey = if (eq >= 0) part.substring(0, eq) else part
                val rawVal = if (eq >= 0) part.substring(eq + 1) else ""
                val key = decodePart(rawKey)
                val value = decodePart(rawVal)
                if (key.isNotEmpty() && !result.containsKey(key)) {
                    result[key] = value
                }
            }
        }
        return result
    }

    fun buildWangzhuanRequest(
        ability: String,
        actionUrl: String,
        deliveryId: String,
        implId: String,
        fromToken: String,
        sceneId: String,
        activityId: String,
        originQueryId: String
    ): String {
        val qp = extractQueryParams(actionUrl)
        val gameId = qp["gameId"].orEmpty().ifBlank { "590" }
        val userToken = qp["userToken"].orEmpty()
        val sceneSource = qp["sceneSource"].orEmpty().ifBlank { "taojinbi2026" }
        val sceneCode = qp["sceneCode"].orEmpty().ifBlank { "cif" }
        val tabId = qp["tabid"].orEmpty().ifBlank { "video" }
        val source = qp["source"].orEmpty().ifBlank { "outside" }
        val preSpm = qp["preSpm"].orEmpty().ifBlank { "a2141.1.iconsv5.3" }
        val prismChannel = qp["prismChannel"].orEmpty().ifBlank { "poplayer" }
        val prismFrom = qp["prismFrom"].orEmpty().ifBlank { "page" }
        val largeScreenStyle = qp["largescreenstyle"].orEmpty().ifBlank { "fullscreen" }
        val spm = qp["spm"].orEmpty().ifBlank { "a217e.27753485.tasklist-pentaprism.$deliveryId" }
        val extParamsJson = buildJsonObject {
            put("sceneSource", sceneSource)
        }.toString()

        val undertakeExtra = buildJsonObject {
            put("bizCode", "wangzhuan")
            put("deliveryId", deliveryId)
            put("extParams", extParamsJson)
            if (fromToken.isNotEmpty()) put("fromToken", fromToken)
            put("gameId", gameId)
            put("hd_from_id", activityId)
            if (implId.isNotEmpty()) put("implId", implId)
            put("largescreenstyle", largeScreenStyle)
            if (originQueryId.isNotEmpty()) put("originQueryId", originQueryId)
            put("preSpm", preSpm)
            put("prismChannel", prismChannel)
            put("prismFrom", prismFrom)
            put("prismTrace", deliveryId)
            put("sceneCode", sceneCode)
            put("sceneId", sceneId)
            put("sceneSource", sceneSource)
            put("source", source)
            put("spm", spm)
            put("tabid", tabId)
            if (userToken.isNotEmpty()) put("userToken", userToken)
        }

        val modelArrayStr = buildJsonArray {
            add(
                buildJsonObject {
                    put("ability", ability)
                    put("subType", "default")
                    put(
                        "exParams",
                        buildJsonObject {
                            put("gameId", gameId)
                            if (userToken.isNotEmpty()) put("userToken", userToken)
                            put("undertakeExtraParams", undertakeExtra)
                        }
                    )
                }
            )
        }.toString()

        return buildJsonObject {
            put("bizType", "wangzhuan")
            put("exParams", "{}")
            put("models", modelArrayStr)
        }.toString()
    }

    fun buildXianyuActionRecord(actionUrl: String, channel: String = "taojinbi"): String {
        val actUrl = if (actionUrl.startsWith("fleamarket://", ignoreCase = true)) {
            actionUrl
        } else {
            "fleamarket://fish_coin_game?channel=${channel.lowercase(Locale.ROOT)}"
        }
        val extJson = buildJsonObject {
            put("actUrl", actUrl)
        }.toString()
        return buildJsonObject {
            put("channel", channel)
            put("callSource", "default_activity")
            put("callType", "1")
            put("extJson", extJson)
        }.toString()
    }

    private fun decodePart(raw: String): String {
        return try {
            URLDecoder.decode(raw, "UTF-8")
        } catch (_: Throwable) {
            raw
        }
    }
}
