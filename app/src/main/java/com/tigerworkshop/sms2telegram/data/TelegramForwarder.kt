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

class TelegramForwarder(private val client: OkHttpClient = defaultClient) {
    suspend fun registerDevice(url: String, deviceId: String, existingDeviceKey: String? = null): Result<String> = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().put("kind", "register").put("device_id", deviceId)
            if (!existingDeviceKey.isNullOrBlank()) payload.put("device_key", existingDeviceKey)
            val (code, json) = executeJson(Request.Builder().url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build())
            val key = json?.optString("device_key")?.takeIf { it.isNotBlank() }
            if (code in 200..299 && json?.optBoolean("ok") == true && key != null) Result.success(key)
            else Result.failure(IOException(json?.optString("error")?.takeIf { it.isNotBlank() } ?: "Не удалось зарегистрировать устройство"))
        } catch (e: Exception) { Result.failure(e) }
    }

    suspend fun sendMessage(url: String, deviceKey: String, message: String, messageId: String = java.util.UUID.randomUUID().toString()): Result<Unit> =
        withContext(Dispatchers.IO) {
            try { post(url, JSONObject().put("kind", "sms").put("device_key", deviceKey).put("message", message).put("message_id", messageId)) }
            catch (e: Exception) { Result.failure(e) }
        }

    suspend fun sendTest(url: String, deviceKey: String): Result<Unit> = withContext(Dispatchers.IO) {
        try { post(url, JSONObject().put("kind", "test").put("device_key", deviceKey)) }
        catch (e: Exception) { Result.failure(e) }
    }

    private fun post(url: String, payload: JSONObject): Result<Unit> {
        val (code, json) = executeJson(Request.Builder().url(url)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build())
        if (code in 200..299 && json?.optBoolean("ok") == true) return Result.success(Unit)
        val retryable = json?.optBoolean("retryable") == true || code == 429 || code >= 500
        return Result.failure(TelegramApiException(if (retryable) 503 else 400,
            json?.optString("error")?.takeIf { it.isNotBlank() } ?: "Ошибка Google Apps Script ($code)"))
    }

    private fun executeJson(request: Request): Pair<Int, JSONObject?> {
        var response = client.newCall(request).execute()
        if (response.code in 301..303) {
            val location = response.header("Location")
            response.close()
            if (!location.isNullOrBlank()) response = client.newCall(Request.Builder().url(location).get().build()).execute()
            else return Pair(502, null)
        }
        response.use { return Pair(it.code, runCatching { JSONObject(it.body?.string().orEmpty()) }.getOrNull()) }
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
