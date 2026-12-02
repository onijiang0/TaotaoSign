package com.mangi.taotaosign.task.AnswerAI

data class AiProviderPreset(val baseUrl: String, val model: String, val protocol: Int)

object AiProviderPresets {
    fun lookup(index: Int): AiProviderPreset? = when (index) {
        1 -> AiProviderPreset("https://api.deepseek.com/v1", "deepseek-flash", 0)
        2 -> AiProviderPreset("https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus", 0)
        3 -> AiProviderPreset("https://api.openai.com/v1", "gpt-4o-mini", 0)
        4 -> AiProviderPreset("https://api.anthropic.com/v1", "claude-sonnet-5-5", 1)
        else -> null
    }
}
