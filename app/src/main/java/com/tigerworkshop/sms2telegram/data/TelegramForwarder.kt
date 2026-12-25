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

/** The legacy class name is retained; token is now the Apps Script URL and chatId is the shared secret. */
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
            client.newCall(request).execute().use { response ->
                val json = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
                if (!response.isSuccessful || json?.optBoolean("ok") != true || json.optBoolean("configured") != true)
                    Result.failure(IOException("Google Apps Script не настроен или URL неверен"))
                else Result.success(listOf(TelegramChatInfo(0L, null, null, "Общая группа Telegram подключена")))
            }
        } catch (e: Exception) { Result.failure(e) }
    }

    private fun post(url: String, payload: JSONObject): Result<Unit> {
        val request = Request.Builder().url(url)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        return client.newCall(request).execute().use { response ->
            val json = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
            if (response.isSuccessful && json?.optBoolean("ok") == true) Result.success(Unit)
            else {
                val retryable = json?.optBoolean("retryable") == true || response.code == 429 || response.code >= 500
                Result.failure(TelegramApiException(if (retryable) 503 else 400,
                    json?.optString("error")?.takeIf { it.isNotBlank() } ?: "Ошибка Google Apps Script (${response.code})"))
            }
        }
    }

    companion object {
        fun shouldRetry(throwable: Throwable?): Boolean = when (throwable) {
            is TelegramApiException -> throwable.statusCode == 408 || throwable.statusCode == 429 || throwable.statusCode in 500..599
            is IOException -> true
            else -> false
        }
        private val defaultClient: OkHttpClient by lazy {
            OkHttpClient.Builder().callTimeout(3, TimeUnit.MINUTES)
                .connectTimeout(20, TimeUnit.SECONDS).readTimeout(3, TimeUnit.MINUTES).build()
        }
    }
}
class TelegramApiException(val statusCode: Int, message: String) : IOException(message)
data class TelegramChatInfo(val id: Long, val firstName: String?, val username: String?, val title: String?)
