package com.iduanju.jiebudiao.music

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.io.IOException

/** Do not include response bodies, session tokens or cookies in displayed errors. */
internal object QishuiLoginResponse {
    fun session(statusCode: Int, body: String, cookies: List<String>): MusicProviderHub.QishuiQRSession {
        if (statusCode !in 200..299) throw IOException("汽水二维码请求失败（HTTP $statusCode），请重试")
        val root = runCatching { JSONObject(body) }.getOrNull() ?: throw IOException("汽水返回的二维码响应格式异常，请重试")
        val data = root.optJSONObject("data") ?: throw IOException("汽水没有返回二维码数据，请重试")
        val error = data.optInt("error_code", root.optInt("error_code", 0))
        if (error != 0) throw IOException("汽水二维码暂时不可用（错误码 $error），可重试或使用网页登录")
        val token = data.optString("token").trim().takeIf { it.isNotBlank() }
            ?: throw IOException("汽水未返回有效的二维码会话，请重试")
        val scanToken = data.optString("qrcode_index_url").toHttpUrlOrNull()?.queryParameter("token")?.takeIf { it.isNotBlank() } ?: token
        val text = "https://bff-pc.qishui.com/light/invoke/scan_login".toHttpUrl().newBuilder()
            .addQueryParameter("token", scanToken).addQueryParameter("os", "Windows").addQueryParameter("computer_name", "JieBuDiao").build().toString()
        return MusicProviderHub.QishuiQRSession(token, null, text,
            cookies.mapNotNull { it.substringBefore(';').trim().takeIf { p -> p.contains('=') } }.joinToString("; "))
    }
}
