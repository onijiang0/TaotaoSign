package com.mangi.taotaosign.task.AnswerAI

object AiSettingsGuard {
    fun isReady(model: String?, baseUrl: String?, key: String?): Boolean =
        !model.isNullOrBlank() && !baseUrl.isNullOrBlank() && !key.isNullOrBlank()

    fun endpointChanged(old: String?, new: String?): Boolean =
        old.orEmpty().trim().trimEnd('/') != new.orEmpty().trim().trimEnd('/')
}
