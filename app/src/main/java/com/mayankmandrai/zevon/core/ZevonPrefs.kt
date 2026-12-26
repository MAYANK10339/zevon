package com.mayankmandrai.zevon.core

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

data class SavedContact(
    val name: String,
    val phone: String,
    val aliases: String = "" // comma-separated: "rahul bhaiya, bhai, bro"
)

data class WebhookConnector(
    val name: String,
    val trigger: String,
    val url: String
)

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
        get() = prefs.getString("voice_lang", "en-IN") ?: "en-IN"
        set(value) = prefs.edit().putString("voice_lang", value).apply()

    var alwaysOnMic: Boolean
        get() = prefs.getBoolean("always_on_mic", false)
        set(value) = prefs.edit().putBoolean("always_on_mic", value).apply()

    var floatingOrbEnabled: Boolean
        get() = prefs.getBoolean("floating_orb_enabled", false)
        set(value) = prefs.edit().putBoolean("floating_orb_enabled", value).apply()

    // --- Saved Custom Contacts / Nickname Aliases ---
    fun getSavedContacts(): List<SavedContact> {
        val raw = prefs.getString("saved_contacts_json", "[]") ?: "[]"
        val out = mutableListOf<SavedContact>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name").trim()
                val phone = o.optString("phone").trim()
                val aliases = o.optString("aliases").trim()
                if (name.isNotEmpty() && phone.isNotEmpty()) {
                    out.add(SavedContact(name, phone, aliases))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun addOrUpdateContact(contact: SavedContact) {
        val list = getSavedContacts().toMutableList()
        val existingIdx = list.indexOfFirst {
            it.name.equals(contact.name, ignoreCase = true) ||
                it.phone.replace(Regex("[^\\d]"), "") == contact.phone.replace(Regex("[^\\d]"), "")
        }
        if (existingIdx >= 0) list[existingIdx] = contact else list.add(contact)
        saveContactsList(list)
    }

    fun removeContact(name: String) {
        val list = getSavedContacts().filterNot { it.name.equals(name, ignoreCase = true) }
        saveContactsList(list)
    }

    private fun saveContactsList(list: List<SavedContact>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("name", it.name)
                put("phone", it.phone)
                put("aliases", it.aliases)
            })
        }
        prefs.edit().putString("saved_contacts_json", arr.toString()).apply()
    }

    // --- Custom Webhook / Smart Home / n8n / IFTTT Connectors ---
    fun getWebhooks(): List<WebhookConnector> {
        val raw = prefs.getString("webhook_connectors_json", "[]") ?: "[]"
        val out = mutableListOf<WebhookConnector>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name").trim()
                val trigger = o.optString("trigger").trim()
                val url = o.optString("url").trim()
                if (name.isNotEmpty() && url.isNotEmpty()) {
                    out.add(WebhookConnector(name, trigger.ifEmpty { name.lowercase() }, url))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun addOrUpdateWebhook(hook: WebhookConnector) {
        val list = getWebhooks().toMutableList()
        val idx = list.indexOfFirst { it.name.equals(hook.name, ignoreCase = true) }
        if (idx >= 0) list[idx] = hook else list.add(hook)
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("name", it.name)
                put("trigger", it.trigger)
                put("url", it.url)
            })
        }
        prefs.edit().putString("webhook_connectors_json", arr.toString()).apply()
    }

    fun removeWebhook(name: String) {
        val list = getWebhooks().filterNot { it.name.equals(name, ignoreCase = true) }
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("name", it.name)
                put("trigger", it.trigger)
                put("url", it.url)
            })
        }
        prefs.edit().putString("webhook_connectors_json", arr.toString()).apply()
    }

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
