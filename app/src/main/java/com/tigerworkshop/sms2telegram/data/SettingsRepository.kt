package com.tigerworkshop.sms2telegram.data

import android.content.Context
import androidx.core.content.edit\nimport java.util.UUID

class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveSettings(token: String, chatId: String) {
        prefs.edit {
            putString(KEY_API_TOKEN, token.trim())
            putString(KEY_CHAT_ID, "device:" + chatId.trim())
        }
    }

    fun loadSettings(): TelegramSettings? {
        val token = prefs.getString(KEY_API_TOKEN, null)?.takeIf { it.isNotBlank() }
        val storedKey = prefs.getString(KEY_CHAT_ID, null)?.takeIf { it.startsWith("device:") }\n        val chatId = storedKey?.removePrefix("device:")?.takeIf { it.isNotBlank() }
        return if (token != null && chatId != null) {
            TelegramSettings(token, chatId)
        } else {
            null
        }
    }

    fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }
        if (existing != null) return existing
        val created = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "")
        prefs.edit { putString(KEY_DEVICE_ID, created) }
        return created
    }

    fun isFirstLaunch(): Boolean = prefs.getBoolean(KEY_FIRST_LAUNCH, true)

    fun setFirstLaunch(isFirstLaunch: Boolean) {
        prefs.edit {
            putBoolean(KEY_FIRST_LAUNCH, isFirstLaunch)
        }
    }

    fun saveLastForwardStatus(status: String) {
        prefs.edit {
            putString(KEY_LAST_STATUS, status)
        }
    }

    fun loadLastForwardStatus(): String? = prefs.getString(KEY_LAST_STATUS, null)

    fun isForwardingEnabled(): Boolean = prefs.getBoolean(KEY_FORWARDING_ENABLED, true)

    fun setForwardingEnabled(enabled: Boolean) {
        prefs.edit {
            putBoolean(KEY_FORWARDING_ENABLED, enabled)
        }
    }

    fun isShowSimNameEnabled(): Boolean = prefs.getBoolean(KEY_SHOW_SIM_NAME, false)

    fun setShowSimNameEnabled(enabled: Boolean) {
        prefs.edit {
            putBoolean(KEY_SHOW_SIM_NAME, enabled)
        }
    }

    data class TelegramSettings(
        val apiToken: String,
        val chatId: String
    )

    companion object {
        private const val PREFS_NAME = "sms_forwarder_prefs"
        private const val KEY_API_TOKEN = "api_token"\n        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_CHAT_ID = "chat_id"
        private const val KEY_LAST_STATUS = "last_forward_status"
        private const val KEY_FORWARDING_ENABLED = "forwarding_enabled"
        private const val KEY_FIRST_LAUNCH = "first_launch"
        private const val KEY_SHOW_SIM_NAME = "show_sim_name"
    }
}
