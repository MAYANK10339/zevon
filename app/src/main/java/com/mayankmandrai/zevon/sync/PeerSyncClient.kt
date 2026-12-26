package com.mayankmandrai.zevon.sync

import com.mayankmandrai.zevon.core.ActionResult
import com.mayankmandrai.zevon.core.ZevonPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class PeerSyncClient(private val prefs: ZevonPrefs) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private fun baseUrl(): String? {
        val ip = prefs.peerIp.trim()
        if (ip.isEmpty()) return null
        return "http://$ip:${prefs.syncPort}"
    }

    suspend fun getPeerStatus(): ActionResult = withContext(Dispatchers.IO) {
        val url = baseUrl() ?: return@withContext ActionResult(
            false,
            "${prefs.peerName} ka IP address Settings me daalo (same Wi-Fi/hotspot par)."
        )
        try {
            val req = Request.Builder()
                .url("$url/status")
                .header("X-Zevon-Pin", prefs.syncPin)
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@withContext ActionResult(false, "${prefs.peerName} ne reject kiya (${res.code}). Sync PIN check karo.")
                }
                val j = JSONObject(raw)
                val name = j.optString("device", prefs.peerName)
                val bat = j.optInt("battery", -1)
                val chg = if (j.optBoolean("charging")) "charging hai" else "discharging hai"
                ActionResult(true, "$name online hai! Battery $bat% ($chg).")
            }
        } catch (e: Exception) {
            ActionResult(false, "${prefs.peerName} se connect nahi ho paya (${e.message ?: "offline"}). Dono phones same Wi-Fi/hotspot pe rakho.")
        }
    }

    suspend fun ringPeer(): ActionResult = postJson("/ring", JSONObject(), "${prefs.peerName} ring kar raha hai!")

    suspend fun sendClipboard(text: String): ActionResult =
        postJson("/clipboard", JSONObject().put("text", text), "Clipboard ${prefs.peerName} pe bhej diya!")

    suspend fun sendCommand(command: String): ActionResult =
        postJson("/command", JSONObject().put("command", command), "${prefs.peerName} ne command execute kiya.")

    private suspend fun postJson(path: String, body: JSONObject, fallbackOk: String): ActionResult =
        withContext(Dispatchers.IO) {
            val url = baseUrl() ?: return@withContext ActionResult(
                false,
                "${prefs.peerName} ka IP Settings me set nahi hai."
            )
            try {
                val req = Request.Builder()
                    .url("$url$path")
                    .header("X-Zevon-Pin", prefs.syncPin)
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { res ->
                    val raw = res.body?.string().orEmpty()
                    if (!res.isSuccessful) {
                        return@withContext ActionResult(false, "${prefs.peerName} error (${res.code}).")
                    }
                    val j = JSONObject(raw)
                    val reply = j.optString("reply", fallbackOk)
                    ActionResult(j.optBoolean("ok", true), "[${prefs.peerName}] $reply")
                }
            } catch (e: Exception) {
                ActionResult(false, "${prefs.peerName} unreachable: ${e.message ?: "offline"}")
            }
        }
}
