package com.mangi.taotaosign.task.AnswerAI

import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

object AnswerAiProtocol {
    private const val INSTRUCTION = "你是答题助手。只输出正确选项的文本或序号，不要解释。"

    fun createClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()

    fun buildRequest(protocol: String, base: String, key: String, model: String, prompt: String): Request {
        require(protocol == "openai" || protocol == "anthropic")
        val anthropic = protocol == "anthropic"
        val body = buildJsonObject {
            put("model", model)
            if (anthropic) {
                put("max_tokens", 256)
                put("system", INSTRUCTION)
            } else {
                put("temperature", 0.1)
                put("stream", false)
            }
            putJsonArray("messages") {
                if (!anthropic) addJsonObject { put("role", "system"); put("content", INSTRUCTION) }
                addJsonObject { put("role", "user"); put("content", prompt) }
            }
        }
        val request = Request.Builder()
            .url(base.trim().trimEnd('/') + if (anthropic) "/messages" else "/chat/completions")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        if (anthropic) request.header("x-api-key", key).header("anthropic-version", "2023-06-01")
        else request.header("Authorization", "Bearer $key")
        return request.build()
    }

    fun extractText(protocol: String, response: String): String {
        val root = Json.parseToJsonElement(response) as? JsonObject ?: return ""
        return if (protocol == "anthropic") {
            (root["content"] as? JsonArray)?.mapNotNull { it as? JsonObject }
                ?.filter { (it["type"] as? JsonPrimitive)?.contentOrNull == "text" }
                ?.mapNotNull { (it["text"] as? JsonPrimitive)?.contentOrNull }
                ?.joinToString("\n").orEmpty().trim()
        } else {
            val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
            val msg = choice?.get("message") as? JsonObject
            (msg?.get("content") as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
        }
    }
}
