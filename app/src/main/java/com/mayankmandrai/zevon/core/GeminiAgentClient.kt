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
 * Upgraded Gemini AI client (v1.1.0) for ZEVON.
 *
 * Fixes HTTP 404 permanently via:
 * 1. Dynamic model discovery (GET /v1beta/models and /v1/models)
 * 2. Smart fallback chain across current Flash/Lite models
 * 3. Caching the verified working model + API version in ZevonPrefs
 * 4. Proper skipping of "thought: true" parts on Gemini 3.x / 4.x models
 * 5. Multi-turn Hinglish conversation memory so no words are locked!
 */
class GeminiAgentClient(private val prefs: ZevonPrefs) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    data class AiDecision(
        val ok: Boolean = true,
        val reply: String,
        val actionType: String = "none",
        val target: String = "",
        val text: String = "",
        val hour: Int = -1,
        val minute: Int = 0,
        val seconds: Int = 0,
        val modelUsed: String = ""
    )

    companion object {
        // Shared short multi-turn memory across requests
        private val history = ArrayDeque<Pair<String, String>>() // role ("user"/"model") to text
        private const val MAX_HISTORY = 10

        private val STATIC_FALLBACK_MODELS = listOf(
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-helium",
            "gemini-2.5-flash",
            "gemini-2.0-flash",
            "gemini-flash-latest"
        )

        private val EXCLUDED_KEYWORDS = listOf(
            "embedding", "tts", "audio", "live", "image", "imagen",
            "veo", "lyria", "robotics", "decision", "aqa", "whisper", "transcribe"
        )

        fun clearMemory() = synchronized(history) { history.clear() }
    }

    suspend fun testConnection(): AiDecision = withContext(Dispatchers.IO) {
        val apiKey = prefs.geminiApiKey.trim()
        if (apiKey.isBlank()) {
            return@withContext AiDecision(false, "Pehle Settings me Gemini API key paste karke Save karo.")
        }
        val res = ask("Sirf bolo: ZEVON AI online hai Mayank!", "", rememberTurn = false)
        res
    }

    suspend fun ask(
        userCommand: String,
        screenSnapshot: String,
        rememberTurn: Boolean = true
    ): AiDecision = withContext(Dispatchers.IO) {
        val apiKey = prefs.geminiApiKey.trim()
        if (apiKey.isBlank()) {
            return@withContext AiDecision(
                ok = false,
                reply = "Main basic commands offline kar raha hoon. Full unlocked AI chat & smart tasks ke liye Settings me apni Gemini API key daalo."
            )
        }

        val candidates = buildCandidateList()
        var lastError = ""
        var triedDiscovery = false

        var idx = 0
        val queue = ArrayDeque(candidates)

        while (queue.isNotEmpty()) {
            val (apiVer, model) = queue.removeFirst()
            idx++
            val attempt = callGenerateContent(
                apiKey = apiKey,
                apiVersion = apiVer,
                model = model,
                userCommand = userCommand,
                screenSnapshot = screenSnapshot,
                useJsonMime = true
            )

            if (attempt.ok) {
                prefs.cachedWorkingModel = model
                prefs.cachedApiVersion = apiVer
                if (rememberTurn) addToMemory(userCommand, attempt.reply)
                return@withContext attempt.toDecision(model)
            }

            // If JSON mime caused 400 on a specific model, retry once cleanly without it
            if (attempt.httpCode == 400 && attempt.rawMessage.contains("mime", ignoreCase = true)) {
                val retry = callGenerateContent(
                    apiKey = apiKey,
                    apiVersion = apiVer,
                    model = model,
                    userCommand = userCommand,
                    screenSnapshot = screenSnapshot,
                    useJsonMime = false
                )
                if (retry.ok) {
                    prefs.cachedWorkingModel = model
                    prefs.cachedApiVersion = apiVer
                    if (rememberTurn) addToMemory(userCommand, retry.reply)
                    return@withContext retry.toDecision(model)
                }
            }

            lastError = "${attempt.httpCode}: ${attempt.shortReason}"

            // Fatal auth / billing errors — no point retrying other models
            if (attempt.httpCode == 401 || attempt.httpCode == 403) {
                return@withContext AiDecision(
                    ok = false,
                    reply = "API key invalid ya restricted hai (${attempt.httpCode}). Google AI Studio se fresh key check karo."
                )
            }

            // On 404 or model-not-found, dynamically discover live models enabled on THIS key!
            if (!triedDiscovery && (attempt.httpCode == 404 || attempt.httpCode == 400)) {
                triedDiscovery = true
                val discovered = discoverAvailableModels(apiKey)
                for (pair in discovered) {
                    if (!queue.contains(pair) && pair.second != model) {
                        queue.addFirst(pair)
                    }
                }
            }
        }

        AiDecision(
            ok = false,
            reply = "Gemini connect nahi ho paya ($lastError). Internet ya Settings → Test Gemini AI check karo."
        )
    }

    private fun buildCandidateList(): List<Pair<String, String>> {
        val list = mutableListOf<Pair<String, String>>()
        val userPref = prefs.geminiModel.trim()
        val cachedModel = prefs.cachedWorkingModel.trim()
        val cachedVer = prefs.cachedApiVersion.trim().ifEmpty { "v1beta" }

        // 1. Cached verified model first (fastest!)
        if (cachedModel.isNotEmpty() && (userPref == "auto" || userPref == cachedModel)) {
            list.add(cachedVer to cachedModel)
        }
        // 2. Explicit user-selected model
        if (userPref.isNotEmpty() && userPref != "auto") {
            list.add("v1beta" to userPref)
            list.add("v1" to userPref)
        }
        // 3. Modern fallback chain across v1beta & v1
        for (m in STATIC_FALLBACK_MODELS) {
            list.add("v1beta" to m)
            if (m.startsWith("gemini-3") || m.startsWith("gemini-2")) {
                list.add("v1" to m)
            }
        }
        return list.distinct()
    }

    private fun discoverAvailableModels(apiKey: String): List<Pair<String, String>> {
        val found = mutableListOf<Pair<String, String>>()
        for (ver in listOf("v1beta", "v1")) {
            try {
                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/$ver/models")
                    .header("x-goog-api-key", apiKey)
                    .get()
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use
                    val body = res.body?.string().orEmpty()
                    val arr = JSONObject(body).optJSONArray("models") ?: return@use
                    val scored = mutableListOf<Pair<Int, String>>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
                        var canGen = false
                        for (j in 0 until methods.length()) {
                            if (methods.optString(j) == "generateContent") canGen = true
                        }
                        if (!canGen) continue
                        val rawName = obj.optString("name").removePrefix("models/").trim()
                        val lower = rawName.lowercase()
                        if (!lower.startsWith("gemini")) continue
                        if (EXCLUDED_KEYWORDS.any { lower.contains(it) }) continue

                        val score = when {
                            lower.contains("flash-lite") && lower.contains("3.") -> 100
                            lower.contains("flash") && lower.contains("3.") -> 95
                            lower.contains("helium") -> 92
                            lower.contains("flash-lite") -> 85
                            lower.contains("flash") -> 80
                            lower.contains("pro") -> 60
                            else -> 50
                        }
                        scored.add(score to rawName)
                    }
                    scored.sortedByDescending { it.first }
                        .take(5)
                        .forEach { found.add(ver to it.second) }
                }
            } catch (_: Exception) {
            }
        }
        return found
    }

    private data class CallResult(
        val ok: Boolean,
        val httpCode: Int = 200,
        val shortReason: String = "",
        val rawMessage: String = "",
        val reply: String = "",
        val actionType: String = "none",
        val target: String = "",
        val text: String = "",
        val hour: Int = -1,
        val minute: Int = 0,
        val seconds: Int = 0
    ) {
        fun toDecision(model: String) = AiDecision(
            ok = ok,
            reply = reply,
            actionType = actionType,
            target = target,
            text = text,
            hour = hour,
            minute = minute,
            seconds = seconds,
            modelUsed = model
        )
    }

    private fun callGenerateContent(
        apiKey: String,
        apiVersion: String,
        model: String,
        userCommand: String,
        screenSnapshot: String,
        useJsonMime: Boolean
    ): CallResult {
        val cleanModel = model.removePrefix("models/").trim()
        val url = "https://generativelanguage.googleapis.com/$apiVersion/models/$cleanModel:generateContent"

        val systemPrompt = """
            You are ZEVON, an unlocked, ultra-capable personal dual-phone AI assistant created & owned by Mayank Mandrai.
            You run on Mayank's Realme C55 (Realme UI 6.0 / Android 15) and Poco X6 (HyperOS).
            Understand ANY Hindi, Hinglish, English, slang, typo, or voice-recognition error (like "zervon", "kon ho", "open kar", "ye kar bo kar").
            Never refuse normal conversation or claim words are locked. Answer freely, warmly, smartly, and concisely in natural Hinglish.
            Only real limit: never claim to bypass secure lock-screen PIN/Pattern/Biometrics.

            Reply in STRICT JSON ONLY (no markdown fences) matching:
            {
              "reply": "natural Hinglish answer to speak/show to Mayank",
              "action": "none|open_app|youtube_search|google_search|call|dial|whatsapp_send|whatsapp_call|whatsapp_video_call|whatsapp_delete|ig_dm|ig_call|ig_unsend|alarm|timer|torch_on|torch_off|volume|scroll|tap_text|tap_alias|type_send|global|read_notifs|reply_notif|battery|time|wake|lock_screen|peer_status|peer_ring|peer_clipboard|peer_cmd",
              "target": "app/contact/query/button/direction (down|up|left|right|next_reel|prev_reel|like|subscribe|comment|follow|send|home|back|recents|screenshot|notifications|quick_settings|mute|max|up|down)",
              "text": "message/comment/reply/remote command text if needed",
              "hour": -1,
              "minute": 0,
              "seconds": 0
            }
            If the user just asks a question or chats ("tum kon ho", "joke sunao", "explain quantum physics"), use action="none" and give a great helpful reply!
            Current screen UI snapshot:
            ${screenSnapshot.take(2000)}
        """.trimIndent()

        val contents = JSONArray()
        synchronized(history) {
            for ((role, msg) in history) {
                contents.put(
                    JSONObject()
                        .put("role", role)
                        .put("parts", JSONArray().put(JSONObject().put("text", msg)))
                )
            }
        }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userCommand)))
        )

        val genConfig = JSONObject().apply {
            put("temperature", 0.4)
            if (useJsonMime) put("responseMimeType", "application/json")
        }

        val bodyJson = JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            put("contents", contents)
            put("generationConfig", genConfig)
        }

        return try {
            val req = Request.Builder()
                .url(url)
                .header("x-goog-api-key", apiKey)
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val errMsg = try {
                        JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
                    } catch (_: Exception) {
                        raw.take(120)
                    }
                    return@use CallResult(
                        ok = false,
                        httpCode = res.code,
                        shortReason = errMsg.take(80).ifBlank { "HTTP ${res.code}" },
                        rawMessage = errMsg
                    )
                }

                val root = JSONObject(raw)
                val parts = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?: return@use CallResult(ok = false, httpCode = 500, shortReason = "Empty response")

                // Skip Gemini 3.x / 4.x thinking parts!
                val sb = StringBuilder()
                for (i in 0 until parts.length()) {
                    val p = parts.optJSONObject(i) ?: continue
                    if (p.optBoolean("thought", false)) continue
                    val t = p.optString("text", "")
                    if (t.isNotEmpty()) sb.append(t)
                }
                val outText = sb.toString().trim()
                    .removePrefix("```json")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()

                // Parse JSON safely; if model replied plain text, still speak it gracefully!
                val parsed = try {
                    val start = outText.indexOf('{')
                    val end = outText.lastIndexOf('}')
                    if (start >= 0 && end > start) JSONObject(outText.substring(start, end + 1)) else null
                } catch (_: Exception) {
                    null
                }

                if (parsed == null) {
                    return@use CallResult(ok = true, reply = outText.ifBlank { "Done Mayank!" })
                }

                CallResult(
                    ok = true,
                    reply = parsed.optString("reply", "Done Mayank!"),
                    actionType = parsed.optString("action", "none").lowercase(),
                    target = parsed.optString("target", ""),
                    text = parsed.optString("text", ""),
                    hour = parsed.optInt("hour", -1),
                    minute = parsed.optInt("minute", 0),
                    seconds = parsed.optInt("seconds", 0)
                )
            }
        } catch (e: Exception) {
            CallResult(ok = false, httpCode = 0, shortReason = e.message ?: "network error")
        }
    }

    private fun addToMemory(userText: String, modelReply: String) {
        synchronized(history) {
            // Ensure alternating user -> model pairs
            history.addLast("user" to userText.take(400))
            history.addLast("model" to modelReply.take(400))
            while (history.size > MAX_HISTORY) {
                history.removeFirst()
                if (history.isNotEmpty() && history.first().first == "model") {
                    history.removeFirst()
                }
            }
        }
    }
}
