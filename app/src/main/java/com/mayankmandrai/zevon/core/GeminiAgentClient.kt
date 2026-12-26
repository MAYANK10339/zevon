package com.mayankmandrai.zevon.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Optional Gemini API brain for natural Hinglish conversation and
 * multi-step screen-aware UI agent actions using live Accessibility UI tree.
 */
class GeminiAgentClient(private val prefs: ZevonPrefs) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    data class AiDecision(
        val reply: String,
        val actionType: String = "none",
        val target: String = "",
        val text: String = ""
    )

    suspend fun ask(userCommand: String, screenSnapshot: String): AiDecision = withContext(Dispatchers.IO) {
        val apiKey = prefs.geminiApiKey
        if (apiKey.isBlank()) {
            return@withContext AiDecision(
                reply = "Is command ko smart tarike se samajhne ke liye Settings me apni Gemini API key add karo. Tab tak offline commands (calls, alarm, WhatsApp, YouTube, Reels scroll, torch, sync) turant kaam karenge!"
            )
        }

        val model = prefs.geminiModel.ifBlank { "gemini-2.5-flash" }
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"

        val systemPrompt = """
            You are ZEVON, a futuristic personal dual-phone AI assistant created by and owned by Mayank Mandrai.
            You run on Mayank's Realme C55 (Realme UI 6.0) and Poco X6 (HyperOS).
            Respond in concise, natural Hinglish (Hindi written in English script).
            Never pretend you can bypass secure lock screen PIN/Pattern/Biometrics.
            Always return STRICT JSON ONLY (no markdown fences) matching:
            {
              "reply": "short Hinglish reply to speak to Mayank",
              "action": "none|open_app|google_search|youtube_search|call|whatsapp_send|tap_text|type_send|scroll|torch_on|torch_off|battery|lock_screen|peer_ring|peer_status|peer_cmd",
              "target": "contact/app/button text/query if needed",
              "text": "message/comment/remote command text if needed"
            }
            Current screen UI snapshot (sanitized):
            ${screenSnapshot.take(2500)}
        """.trimIndent()

        val bodyJson = JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            put("contents", JSONArray().put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", userCommand)))
            ))
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.3)
                put("responseMimeType", "application/json")
            })
        }

        try {
            val req = Request.Builder()
                .url(url)
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@withContext AiDecision("Gemini API error (${res.code}). Settings me API key check karo.")
                }
                val root = JSONObject(raw)
                val outText = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    .orEmpty()
                    .trim()
                    .removePrefix("```json")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()

                val parsed = JSONObject(outText)
                AiDecision(
                    reply = parsed.optString("reply", "Done Mayank!"),
                    actionType = parsed.optString("action", "none"),
                    target = parsed.optString("target", ""),
                    text = parsed.optString("text", "")
                )
            }
        } catch (e: Exception) {
            AiDecision("AI connect nahi ho paya: ${e.message ?: "network error"}")
        }
    }
}
