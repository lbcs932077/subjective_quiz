package com.yiqiu.subjectivequiz.model

import org.json.JSONObject
import java.net.URI

data class AiPreferences(val enabled: Boolean = false, val baseUrl: String = "", val model: String = "") {
    fun json() = JSONObject().put("enabled", enabled).put("baseUrl", baseUrl).put("model", model)
    fun validated(): AiPreferences {
        val uri = runCatching { URI(baseUrl.trim()) }.getOrNull()
        require(uri?.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null && uri.query == null && uri.fragment == null) { "请输入 HTTPS Base URL，例如 https://服务地址/v1/" }
        require(model.trim().isNotBlank()) { "请输入模型名" }
        val path = baseUrl.trim().removeSuffix("/").removeSuffix("/chat/completions") + "/"
        return copy(baseUrl = path, model = model.trim())
    }
    companion object {
        fun decode(raw: String?) = runCatching { JSONObject(raw.orEmpty()).let { AiPreferences(it.optBoolean("enabled"), it.optString("baseUrl"), it.optString("model")) } }.getOrDefault(AiPreferences())
    }
}
