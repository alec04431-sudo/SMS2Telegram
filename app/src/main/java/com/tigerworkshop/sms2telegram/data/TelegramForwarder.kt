package com.tigerworkshop.sms2telegram.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import org.json.JSONObject

/** The legacy class name is retained; token is the Apps Script URL and chatId is the shared secret. */
class TelegramForwarder(private val client: OkHttpClient = defaultClient) {
    suspend fun sendMessage(token: String, chatId: String, message: String, messageId: String = java.util.UUID.randomUUID().toString()): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                post(token, JSONObject().put("kind", "sms").put("secret", chatId)
                    .put("message", message).put("message_id", messageId))
            } catch (e: Exception) { Result.failure(e) }
        }

    suspend fun sendTest(url: String, secret: String): Result<Unit> = withContext(Dispatchers.IO) {
        try { post(url, JSONObject().put("kind", "test").put("secret", secret)) }
        catch (e: Exception) { Result.failure(e) }
    }

    suspend fun fetchUpdates(token: String): Result<List<TelegramChatInfo>> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(token).get().build()
            val (code, json) = executeJson(request)
            if (code !in 200..299 || json == null || !json.optBoolean("ok") || !json.optBoolean("configured"))
                Result.failure(IOException("Google Apps Script не настроен или URL неверен"))
            else Result.success(listOf(TelegramChatInfo(0L, null, null, "Общая группа Telegram подключена")))
        } catch (e: Exception) { Result.failure(e) }
    }

    private fun post(url: String, payload: JSONObject): Result<Unit> {
        val request = Request.Builder().url(url)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        val (code, json) = executeJson(request)
        if (code in 200..299 && json?.optBoolean("ok") == true) return Result.success(Unit)
        val retryable = json?.optBoolean("retryable") == true || code == 429 || code >= 500
        return Result.failure(TelegramApiException(if (retryable) 503 else 400,
            json?.optString("error")?.takeIf { it.isNotBlank() } ?: "Ошибка Google Apps Script ($code)"))
    }

    /** Apps Script ContentService responds with a redirect to script.googleusercontent.com. */
    private fun executeJson(request: Request): Pair<Int, JSONObject?> {
        var response = client.newCall(request).execute()
        if (response.code in 301..303) {
            val location = response.header("Location")
            response.close()
            if (!location.isNullOrBlank()) {
                response = client.newCall(Request.Builder().url(location).get().build()).execute()
            } else {
                return Pair(502, null)
            }
        }
        response.use {
            val json = runCatching { JSONObject(it.body?.string().orEmpty()) }.getOrNull()
            return Pair(it.code, json)
        }
    }

    companion object {
        fun shouldRetry(throwable: Throwable?): Boolean = when (throwable) {
            is TelegramApiException -> throwable.statusCode == 408 || throwable.statusCode == 429 || throwable.statusCode in 500..599
            is IOException -> true
            else -> false
        }
        private val defaultClient: OkHttpClient by lazy {
            OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
                .callTimeout(3, TimeUnit.MINUTES).connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.MINUTES).build()
        }
    }
}
class TelegramApiException(val statusCode: Int, message: String) : IOException(message)
data class TelegramChatInfo(val id: Long, val firstName: String?, val username: String?, val title: String?)
