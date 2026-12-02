package com.mangi.taotaosign.task.AnswerAI

import com.mangi.taotaosign.model.Model
import com.mangi.taotaosign.model.ModelFields
import com.mangi.taotaosign.model.ModelGroup
import com.mangi.taotaosign.model.modelFieldExt.StringModelField
import com.mangi.taotaosign.model.modelFieldExt.ChoiceModelField
import com.mangi.taotaosign.util.Log
import okhttp3.OkHttpClient

/**
 * 极简 AI 答题模块
 * 支持标准 OpenAI 格式接口 (可对接 DeepSeek、Qwen、OpenAI 等任意兼容接口)，
 * 关闭或未配置时自动使用本地随机选项兜底。
 */
class AnswerAI : Model() {

    override fun getName(): String = "AI答题"

    override fun getGroup(): ModelGroup = ModelGroup.OTHER

    override fun getIcon(): String = "AnswerAI.svg"

    override fun getFields(): ModelFields {
        val modelFields = ModelFields()
        modelFields.addField(aiProviderPreset)
        modelFields.addField(aiProtocol)
        modelFields.addField(aiModelName)
        modelFields.addField(aiBaseUrl)
        modelFields.addField(aiApiKey)
        return modelFields
    }

    companion object {
        private const val TAG = "AnswerAI"

        val aiProviderPreset = ChoiceModelField("aiProviderPreset", "服务商预设", 0,
            arrayOf("自定义", "DeepSeek", "通义千问（北京）", "OpenAI", "Anthropic"))
        val aiProtocol = ChoiceModelField("aiProtocol", "接口格式", 0,
            arrayOf("OpenAI 兼容", "Anthropic Messages"))

        val aiModelName: StringModelField = StringModelField(
            "aiModelName",
            "模型名称",
            "deepseek-chat"
        )

        val aiBaseUrl: StringModelField = StringModelField(
            "aiBaseUrl",
            "API BaseUrl",
            "https://api.deepseek.com/v1"
        )

        val aiApiKey: StringModelField = StringModelField(
            "aiApiKey",
            "API Key",
            ""
        )

        private val client: OkHttpClient by lazy {
            AnswerAiProtocol.createClient()
        }

        private fun selectLogger(flag: String, msg: String) {
            when (flag) {
                "coin" -> Log.coin(TAG, msg)
                "farm" -> Log.farm(TAG, msg)
                "d11" -> Log.d11(TAG, msg)
                else -> Log.other(TAG, msg)
            }
        }

        /**
         * 获取题目答案 (支持 AI 智能解析与本地随机兜底)
         * @param text 题目文本
         * @param answerList 选项列表
         * @param flag 日志分类 (如 "farm")
         * @return 选中的答案文本
         */
        @JvmStatic
        fun getAnswer(text: String, answerList: List<String>, flag: String = "farm"): String {
            if (text.isBlank() || answerList.isEmpty()) {
                selectLogger(flag, "题目或选项为空，跳过答题")
                return ""
            }

            selectLogger(flag, "题目📒 [$text] | 选项: $answerList")

            val isEnabled = isModelEnabled()
            val apiKey = aiApiKey.value.orEmpty().trim()
            val baseUrl = aiBaseUrl.value.orEmpty().trim().trimEnd('/')
            val model = aiModelName.value.orEmpty().trim()

            // 1. 若未开启 AI 答题，或未配置 API Key，直接执行随机选择兜底
            if (!isEnabled || !AiSettingsGuard.isReady(model, baseUrl, apiKey)) {
                val fallbackChoice = answerList.random()
                selectLogger(flag, "🤖 [未开启或未配置AI] 本地随机选择兜底: [$fallbackChoice]")
                return fallbackChoice
            }

            // 2. 尝试调用 AI API
            try {
                val promptText = buildString {
                    appendLine("题目: $text")
                    appendLine("选项:")
                    answerList.forEachIndexed { idx, opt ->
                        appendLine("${idx + 1}. $opt")
                    }
                    appendLine("请仅输出正确选项的文本或序号，不需要任何解释。")
                }

                val protocol = if (aiProtocol.value == 1) "anthropic" else "openai"
                val request = AnswerAiProtocol.buildRequest(protocol, baseUrl, apiKey, model, promptText)

                client.newCall(request).execute().use { response ->
                    val respBody = response.body.string()
                    if (!response.isSuccessful) {
                        selectLogger(flag, "⚠️ AI服务请求失败(HTTP ${response.code})")
                    } else {
                        val content = AnswerAiProtocol.extractText(protocol, respBody)

                        if (content.isNotEmpty()) {
                            // 匹配选项
                            // a) 精确包含某个选项
                            val matchOpt = answerList.firstOrNull { content.contains(it, ignoreCase = true) }
                            if (matchOpt != null) {
                                selectLogger(flag, "🧠 AI回答成功 [$matchOpt] (模型: $model)")
                                return matchOpt
                            }

                            // b) 匹配序号 (如 "1", "A", "选项1")
                            val idxMatch = Regex("""[1-9]""").find(content)?.value?.toIntOrNull()
                            if (idxMatch != null && idxMatch in 1..answerList.size) {
                                val matchOptByIdx = answerList[idxMatch - 1]
                                selectLogger(flag, "🧠 AI回答序号匹配 [$matchOptByIdx] (序号: $idxMatch, 模型: $model)")
                                return matchOptByIdx
                            }

                            // c) 字母序号 A/B/C/D
                            val letterMatch = Regex("""[A-Da-d]""").find(content)?.value?.uppercase()
                            if (letterMatch != null) {
                                val lIdx = letterMatch[0] - 'A'
                                if (lIdx in answerList.indices) {
                                    val matchOptByLetter = answerList[lIdx]
                                    selectLogger(flag, "🧠 AI回答字母匹配 [$matchOptByLetter] (字母: $letterMatch, 模型: $model)")
                                    return matchOptByLetter
                                }
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                selectLogger(flag, "⚠️ AI回答请求异常，请检查服务地址及网络")
            }

            // 3. AI 调用失败或未匹配到时本地兜底
            val fallbackChoice = answerList.random()
            selectLogger(flag, "🤖 [AI解析失败/超时] 本地随机选择兜底: [$fallbackChoice]")
            return fallbackChoice
        }

        private fun isModelEnabled(): Boolean {
            return try {
                val model = Model.getModel(AnswerAI::class.java)
                model?.enableField?.value == true
            } catch (_: Throwable) {
                false
            }
        }
    }
}
