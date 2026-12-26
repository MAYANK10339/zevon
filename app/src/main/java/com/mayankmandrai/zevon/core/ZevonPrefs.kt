package com.mayankmandrai.zevon.core

import android.content.Context
import android.content.SharedPreferences
import android.os.Build

class ZevonPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("zevon_prefs", Context.MODE_PRIVATE)

    var deviceName: String
        get() = prefs.getString("device_name", defaultDeviceName()) ?: defaultDeviceName()
        set(value) = prefs.edit().putString("device_name", value.trim()).apply()

    var peerName: String
        get() = prefs.getString("peer_name", defaultPeerName()) ?: defaultPeerName()
        set(value) = prefs.edit().putString("peer_name", value.trim()).apply()

    var peerIp: String
        get() = prefs.getString("peer_ip", "") ?: ""
        set(value) = prefs.edit().putString("peer_ip", value.trim()).apply()

    var syncPort: Int
        get() = prefs.getInt("sync_port", 8765)
        set(value) = prefs.edit().putInt("sync_port", value).apply()

    var syncPin: String
        get() = prefs.getString("sync_pin", "2026") ?: "2026"
        set(value) = prefs.edit().putString("sync_pin", value.trim()).apply()

    var geminiApiKey: String
        get() = prefs.getString("gemini_api_key", "") ?: ""
        set(value) = prefs.edit().putString("gemini_api_key", value.trim()).apply()

    var geminiModel: String
        get() {
            val saved = prefs.getString("gemini_model", "auto")?.trim().orEmpty()
            return if (saved.isEmpty() || saved == "gemini-2.5-flash" || saved == "gemini-1.5-flash") "auto" else saved
        }
        set(value) = prefs.edit().putString("gemini_model", value.trim().ifEmpty { "auto" }).apply()

    var cachedWorkingModel: String
        get() = prefs.getString("gemini_working_model", "") ?: ""
        set(value) = prefs.edit().putString("gemini_working_model", value.trim()).apply()

    var cachedApiVersion: String
        get() = prefs.getString("gemini_api_version", "v1beta") ?: "v1beta"
        set(value) = prefs.edit().putString("gemini_api_version", value.trim().ifEmpty { "v1beta" }).apply()

    var ttsEnabled: Boolean
        get() = prefs.getBoolean("tts_enabled", true)
        set(value) = prefs.edit().putBoolean("tts_enabled", value).apply()

    var voiceLang: String
        get() = prefs.getString("voice_lang", "hi-IN") ?: "hi-IN"
        set(value) = prefs.edit().putString("voice_lang", value).apply()

    var floatingOrbEnabled: Boolean
        get() = prefs.getBoolean("floating_orb_enabled", false)
        set(value) = prefs.edit().putBoolean("floating_orb_enabled", value).apply()

    private fun defaultDeviceName(): String {
        val m = Build.MODEL.orEmpty()
        return when {
            m.contains("RMX3710", true) || m.contains("C55", true) -> "Realme C55"
            m.contains("POCO", true) || m.contains("2312", true) -> "Poco X6"
            else -> if (m.isNotBlank()) m else "Realme C55"
        }
    }

    private fun defaultPeerName(): String {
        return if (defaultDeviceName().contains("Poco", true)) "Realme C55" else "Poco X6"
    }
}
