package com.mayankmandrai.zevon.sync

import android.content.Context
import com.mayankmandrai.zevon.ZevonApp
import com.mayankmandrai.zevon.accessibility.ZevonAccessibilityService
import com.mayankmandrai.zevon.core.PhoneTools
import com.mayankmandrai.zevon.core.ZevonExecutor
import com.mayankmandrai.zevon.core.ZevonPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket
import java.net.Socket

/**
 * Lightweight embedded LAN HTTP server for direct dual-phone control
 * between Realme C55 and Poco X6 (same Wi-Fi or mobile hotspot).
 * Protected with shared X-Zevon-Pin header.
 */
class PeerSyncServer(private val context: Context) {

    private val prefs = ZevonPrefs(context)
    private val tools = PhoneTools(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null

    fun start() {
        if (running) return
        running = true
        scope.launch {
            try {
                serverSocket = ServerSocket(prefs.syncPort)
                while (running) {
                    val socket = try {
                        serverSocket?.accept()
                    } catch (_: Exception) {
                        null
                    } ?: break
                    launch { handleClient(socket) }
                }
            } catch (_: Exception) {
                running = false
            }
        }
    }

    fun stop() {
        running = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val path = parts[1]

            val headers = mutableMapOf<String, String>()
            var contentLength = 0
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val k = line.substring(0, idx).trim().lowercase()
                    val v = line.substring(idx + 1).trim()
                    headers[k] = v
                    if (k == "content-length") contentLength = v.toIntOrNull() ?: 0
                }
            }

            val body = if (contentLength > 0 && contentLength < 65536) {
                val buf = CharArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val r = reader.read(buf, readTotal, contentLength - readTotal)
                    if (r <= 0) break
                    readTotal += r
                }
                String(buf, 0, readTotal)
            } else ""

            val pin = headers["x-zevon-pin"].orEmpty()
            if (pin != prefs.syncPin) {
                sendJson(s, 401, JSONObject().put("ok", false).put("error", "Invalid ZEVON Sync PIN"))
                return
            }

            when {
                method == "GET" && path == "/status" -> {
                    val (pct, charging) = tools.getBatteryInfo()
                    val json = JSONObject().apply {
                        put("ok", true)
                        put("assistant", ZevonApp.ASSISTANT_NAME)
                        put("owner", ZevonApp.OWNER_NAME)
                        put("device", prefs.deviceName)
                        put("battery", pct)
                        put("charging", charging)
                        put("foregroundPkg", ZevonAccessibilityService.currentPackage)
                        put("accessibilityEnabled", ZevonAccessibilityService.isEnabled())
                    }
                    sendJson(s, 200, json)
                }

                method == "POST" && path == "/ring" -> {
                    val res = tools.startFindPhoneRing()
                    sendJson(s, 200, JSONObject().put("ok", res.ok).put("reply", res.reply))
                }

                method == "POST" && path == "/clipboard" -> {
                    val txt = try { JSONObject(body).optString("text") } catch (_: Exception) { "" }
                    if (txt.isNotEmpty()) {
                        tools.setClipboardText(txt)
                        sendJson(s, 200, JSONObject().put("ok", true).put("reply", "${prefs.deviceName} clipboard update ho gaya."))
                    } else {
                        sendJson(s, 400, JSONObject().put("ok", false).put("reply", "Clipboard text empty."))
                    }
                }

                method == "POST" && path == "/command" -> {
                    val cmd = try { JSONObject(body).optString("command") } catch (_: Exception) { "" }
                    if (cmd.isBlank()) {
                        sendJson(s, 400, JSONObject().put("ok", false).put("reply", "Empty command."))
                        return
                    }
                    val exec = ZevonExecutor(context)
                    val res = exec.execute(cmd, fromPeer = true)
                    sendJson(s, 200, JSONObject().put("ok", res.ok).put("reply", res.reply))
                }

                else -> {
                    sendJson(s, 404, JSONObject().put("ok", false).put("error", "Not found"))
                }
            }
        }
    }

    private fun sendJson(socket: Socket, code: Int, json: JSONObject) {
        val statusText = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            else -> "Not Found"
        }
        val payload = json.toString()
        val bytes = payload.toByteArray(Charsets.UTF_8)
        val out = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
        out.write("HTTP/1.1 $code $statusText\r\n")
        out.write("Content-Type: application/json; charset=utf-8\r\n")
        out.write("Content-Length: ${bytes.size}\r\n")
        out.write("Connection: close\r\n\r\n")
        out.write(payload)
        out.flush()
    }
}
