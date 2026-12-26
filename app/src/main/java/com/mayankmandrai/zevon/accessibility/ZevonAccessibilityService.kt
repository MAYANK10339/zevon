package com.mayankmandrai.zevon.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.mayankmandrai.zevon.core.ActionResult

/**
 * ZEVON UI Automation Service (v1.2.0).
 * - Quick-Settings Tile Auto-Toggle (Hotspot, Wi-Fi, Bluetooth, Mobile Data, Location,
 *   Airplane Mode, Auto-Rotate, Dark Mode, DND, Battery Saver) on Realme UI 6.0 & HyperOS!
 * - Smart Retry Polling for WhatsApp Send / Voice Call / Video Call (by view ID + label!)
 * - Reels/Shorts gestures, Like/Subscribe/Comment, Delete/Unsend
 * - Banking/UPI/password-manager security blocklist
 */
class ZevonAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ZevonAccessibilityService? = null
            private set

        @Volatile
        var currentPackage: String = ""
            private set

        /** Checks both live instance AND system Accessibility setting so UI shows accurate green badge. */
        fun isEnabled(context: Context? = null): Boolean {
            if (instance != null) return true
            if (context == null) return false
            return try {
                val enabled = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ) ?: return false
                val expected = ComponentName(context, ZevonAccessibilityService::class.java).flattenToString()
                enabled.contains(expected, ignoreCase = true) ||
                    enabled.contains("${context.packageName}/.accessibility.ZevonAccessibilityService", ignoreCase = true)
            } catch (_: Exception) {
                false
            }
        }

        private val BLOCKED_PACKAGES = setOf(
            "com.google.android.apps.nbu.paisa.user",
            "com.phonepe.app",
            "net.one97.paytm",
            "in.org.npci.upiapp",
            "com.sbi.lotusintouch",
            "com.csam.icici.bank.imobile",
            "com.snapwork.hdfc",
            "com.axis.mobile",
            "com.msf.kbank.mobile",
            "com.x8bit.bitwarden",
            "com.agilebits.onepassword",
            "com.android.systemui.keyguard"
        )

        private val ALIAS_MAP = mapOf(
            "like" to listOf("like", "like button", "like this", "double tap to like"),
            "subscribe" to listOf("subscribe"),
            "follow" to listOf("follow"),
            "comment" to listOf("comment", "comments", "add a comment", "reply"),
            "share" to listOf("share"),
            "send" to listOf("send", "send message", "post", "submit", "भेजें"),
            "video_call" to listOf("video call", "start video call", "video"),
            "voice_call" to listOf("voice call", "audio call", "call"),
            "delete" to listOf("delete", "delete for everyone", "delete message"),
            "unsend" to listOf("unsend", "unsend message", "delete for everyone"),
            "search" to listOf("search", "search icon")
        )

        private val TILE_LABELS = mapOf(
            "hotspot" to listOf("personal hotspot", "mobile hotspot", "hotspot", "wi-fi hotspot"),
            "wifi" to listOf("wi-fi", "wifi", "wlan"),
            "bluetooth" to listOf("bluetooth"),
            "data" to listOf("mobile data", "cellular data", "data"),
            "location" to listOf("location", "gps"),
            "airplane" to listOf("airplane mode", "flight mode", "aeroplane mode"),
            "autorotate" to listOf("auto-rotate", "auto rotate", "rotation", "portrait"),
            "darkmode" to listOf("dark mode", "dark theme"),
            "dnd" to listOf("do not disturb", "dnd", "silent"),
            "battery" to listOf("power saving mode", "battery saver", "power saving"),
            "sync" to listOf("auto-sync", "sync")
        )
    }

    private val handler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        currentPackage = pkg
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun activePackage(): String {
        val winPkg = try {
            rootInActiveWindow?.packageName?.toString().orEmpty()
        } catch (_: Exception) {
            ""
        }
        return winPkg.ifBlank { currentPackage }.lowercase()
    }

    private fun isBlocked(pkg: String = activePackage()): Boolean {
        val p = pkg.lowercase()
        if (p in BLOCKED_PACKAGES) return true
        if (p.contains("bank") || p.contains("upi") || p.contains("paytm") || p.contains("password")) return true
        return false
    }

    /**
     * Pulls down Quick Settings panel on Realme UI 6.0 / HyperOS and taps the matching tile
     * (Hotspot, Wi-Fi, Bluetooth, Mobile Data, Location, Dark Mode, Airplane, DND, Auto-Rotate).
     * Automatically skips toggling if the tile already appears to be in the requested ON/OFF state.
     */
    fun toggleQuickSettingTile(settingKey: String, turnOn: Boolean?, onFallback: () -> Unit): ActionResult {
        val labels = TILE_LABELS[settingKey] ?: listOf(settingKey)
        val opened = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        if (!opened) {
            onFallback()
            return ActionResult(false, "Quick settings open nahi hui, ${settingKey} settings khol raha hoon.")
        }

        retryAction(maxAttempts = 6, delayMs = 450L, action = {
            val root = rootInActiveWindow ?: return@retryAction false
            for (lbl in labels) {
                val node = findNodeByTextOrDesc(root, lbl, exactFirst = true) ?: continue
                val stateDesc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    node.stateDescription?.toString().orEmpty()
                } else ""
                val desc = "${node.text?.toString().orEmpty()} ${node.contentDescription?.toString().orEmpty()} $stateDesc".lowercase()
                val looksOn = node.isChecked || desc.contains(", on") || desc.endsWith(" on") || desc.contains("enabled")
                val looksOff = desc.contains(", off") || desc.endsWith(" off") || desc.contains("disabled")
                if (turnOn == true && looksOn) {
                    handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 300L)
                    return@retryAction true
                }
                if (turnOn == false && looksOff) {
                    handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 300L)
                    return@retryAction true
                }
                if (clickNodeOrParent(node)) {
                    handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 650L)
                    return@retryAction true
                }
            }
            false
        }, onExhausted = {
            performGlobalAction(GLOBAL_ACTION_BACK)
            onFallback()
        })

        val stateTxt = when (turnOn) {
            true -> "ON"
            false -> "OFF"
            null -> "toggle"
        }
        return ActionResult(true, "${settingKey.replaceFirstChar { it.uppercase() }} $stateTxt kar raha hoon (Quick Settings se)...")
    }

    fun performGlobalCommand(command: String): ActionResult {
        return when (command) {
            "home" -> okOrFail(performGlobalAction(GLOBAL_ACTION_HOME), "Home screen pe aa gaya.")
            "back" -> okOrFail(performGlobalAction(GLOBAL_ACTION_BACK), "Back kar diya.")
            "recents" -> okOrFail(performGlobalAction(GLOBAL_ACTION_RECENTS), "Recent apps khol diye.")
            "notifications" -> okOrFail(performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS), "Notification panel khol diya.")
            "quick_settings" -> okOrFail(performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS), "Quick settings khol di.")
            "lock_screen" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    okOrFail(performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN), "Screen lock kar di.")
                } else ActionResult(false, "Lock action Android 9+ me supported hai.")
            }
            "screenshot" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    okOrFail(performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT), "Screenshot le liya!")
                } else ActionResult(false, "Screenshot Android 9+ me supported hai.")
            }
            else -> ActionResult(false, "Unknown global command: $command")
        }
    }

    fun scroll(direction: String): ActionResult {
        if (isBlocked()) return ActionResult(false, "Security ke liye banking/UPI apps me automation blocked hai.")
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        val cx = w * 0.5f

        val (x1, y1, x2, y2, dur) = when (direction) {
            "next_reel", "down" -> listOf(cx, h * 0.78f, cx, h * 0.22f, if (direction == "next_reel") 240f else 380f)
            "prev_reel", "up" -> listOf(cx, h * 0.24f, cx, h * 0.78f, if (direction == "prev_reel") 240f else 380f)
            "left" -> listOf(w * 0.82f, h * 0.5f, w * 0.18f, h * 0.5f, 300f)
            "right" -> listOf(w * 0.18f, h * 0.5f, w * 0.82f, h * 0.5f, 300f)
            else -> listOf(cx, h * 0.75f, cx, h * 0.25f, 320f)
        }
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, dur.toLong()))
            .build()
        val ok = dispatchGesture(gesture, null, null)
        val label = when (direction) {
            "next_reel" -> "Next reel/short pe scroll kar diya."
            "prev_reel" -> "Pichli reel/short pe aa gaya."
            else -> "Screen $direction scroll kar di."
        }
        return okOrFail(ok, label)
    }

    fun tapByAlias(aliasKey: String): ActionResult {
        if (isBlocked()) return ActionResult(false, "Banking/UPI apps pe automation blocked hai.")
        val terms = ALIAS_MAP[aliasKey] ?: listOf(aliasKey)
        val root = rootInActiveWindow ?: return ActionResult(false, "Active screen read nahi ho pa rahi.")

        for (term in terms) {
            val node = findNodeByTextOrDesc(root, term, exactFirst = true)
            if (node != null && clickNodeOrParent(node)) {
                return ActionResult(true, "'$aliasKey' button tap kar diya!")
            }
        }
        return ActionResult(false, "Screen pe '$aliasKey' button nahi mila. Sahi page khula hai kya check karo.")
    }

    fun tapByLabel(label: String): ActionResult {
        if (isBlocked()) return ActionResult(false, "Banking/UPI apps pe automation blocked hai.")
        val root = rootInActiveWindow ?: return ActionResult(false, "Active screen read nahi ho pa rahi.")
        val node = findNodeByTextOrDesc(root, label, exactFirst = true)
            ?: return ActionResult(false, "Screen pe '$label' nahi mila.")
        return okOrFail(clickNodeOrParent(node), "'$label' pe tap kar diya.")
    }

    fun typeText(text: String, sendAfter: Boolean): ActionResult {
        if (isBlocked()) return ActionResult(false, "Banking/UPI apps pe typing blocked hai.")
        val root = rootInActiveWindow ?: return ActionResult(false, "Active screen nahi mili.")
        val inputNode = findEditableNode(root)
            ?: return ActionResult(false, "Koi text box / chat box screen pe open nahi hai.")

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        inputNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val typed = inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!typed) return ActionResult(false, "Text box me type nahi ho paya.")
        if (sendAfter) {
            handler.postDelayed({ clickWhatsAppSendOrAlias() }, 450L)
            return ActionResult(true, "'$text' type karke send kar raha hoon.")
        }
        return ActionResult(true, "'$text' type kar diya.")
    }

    fun scheduleOpenReelsTab() {
        retryAction(maxAttempts = 10, delayMs = 550L, action = {
            if (!activePackage().contains("instagram")) return@retryAction false
            val root = rootInActiveWindow ?: return@retryAction false
            val reelsNode = findNodeByTextOrDesc(root, "Reels", exactFirst = true)
                ?: findNodeByTextOrDesc(root, "Reel", exactFirst = true)
                ?: return@retryAction false
            clickNodeOrParent(reelsNode)
        })
    }

    fun scheduleOpenShortsTab() {
        retryAction(maxAttempts = 10, delayMs = 550L, action = {
            if (!activePackage().contains("youtube")) return@retryAction false
            val root = rootInActiveWindow ?: return@retryAction false
            val shortsNode = findNodeByTextOrDesc(root, "Shorts", exactFirst = true)
                ?: return@retryAction false
            clickNodeOrParent(shortsNode)
        })
    }

    /**
     * Smart retry polling loop for WhatsApp auto-send (uses rootInActiveWindow packageName
     * so Realme UI 6.0 mic-dot / SystemUI events NEVER break detection!).
     */
    fun scheduleWhatsAppSendAfterOpen(message: String, targetName: String = "", resolvedByPhone: Boolean = true) {
        if (resolvedByPhone) {
            retryAction(maxAttempts = 14, delayMs = 550L, action = {
                if (isBlocked()) return@retryAction true
                if (!activePackage().contains("whatsapp")) return@retryAction false
                // First try clicking prefilled Send button
                if (clickWhatsAppSendOrAlias()) return@retryAction true
                // If input box is visible and empty, fill it & click Send
                val root = rootInActiveWindow ?: return@retryAction false
                val box = findEditableNode(root)
                if (box != null && box.text.isNullOrBlank() && message.isNotBlank()) {
                    val args = Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, message)
                    }
                    box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    handler.postDelayed({ clickWhatsAppSendOrAlias() }, 450L)
                    return@retryAction true
                }
                false
            })
        } else {
            // Contact wasn't matched by number — search inside WhatsApp UI!
            retryAction(maxAttempts = 12, delayMs = 600L, action = {
                if (!activePackage().contains("whatsapp")) return@retryAction false
                val root = rootInActiveWindow ?: return@retryAction false
                val searchBtn = findByViewId(root, "com.whatsapp:id/menuitem_search")
                    ?: findByViewId(root, "com.whatsapp:id/search_bar")
                    ?: findNodeByTextOrDesc(root, "Search", true)
                    ?: return@retryAction false
                if (!clickNodeOrParent(searchBtn)) return@retryAction false
                handler.postDelayed({
                    typeText(targetName, sendAfter = false)
                    handler.postDelayed({
                        if (tapByLabel(targetName).ok) {
                            handler.postDelayed({
                                if (message.isNotBlank()) typeText(message, sendAfter = true)
                            }, 800L)
                        }
                    }, 1000L)
                }, 500L)
                true
            })
        }
    }

    fun scheduleCallButtonAfterOpen(video: Boolean) {
        retryAction(maxAttempts = 12, delayMs = 550L, action = {
            if (!activePackage().contains("whatsapp")) return@retryAction false
            val root = rootInActiveWindow ?: return@retryAction false
            val id = if (video) "com.whatsapp:id/menuitem_video_call" else "com.whatsapp:id/menuitem_call"
            val byId = findByViewId(root, id)
            if (byId != null && clickNodeOrParent(byId)) return@retryAction true
            tapByAlias(if (video) "video_call" else "voice_call").ok
        })
    }

    private fun clickWhatsAppSendOrAlias(): Boolean {
        val root = rootInActiveWindow ?: return false
        for (id in listOf("com.whatsapp:id/send", "com.whatsapp.w4b:id/send")) {
            val n = findByViewId(root, id)
            if (n != null && clickNodeOrParent(n)) return true
        }
        return tapByAlias("send").ok
    }

    fun triggerDeleteOrUnsendMenu(forEveryone: Boolean): ActionResult {
        if (isBlocked()) return ActionResult(false, "Banking/UPI apps pe blocked hai.")
        val root = rootInActiveWindow ?: return ActionResult(false, "Screen read nahi ho rahi.")

        if (forEveryone && tapByLabel("Delete for everyone").ok) {
            return ActionResult(true, "'Delete for everyone' tap kar diya!")
        }
        if (tapByAlias("unsend").ok) return ActionResult(true, "Unsend button tap kar diya!")
        if (tapByAlias("delete").ok) {
            handler.postDelayed({ if (forEveryone) tapByLabel("Delete for everyone") }, 450L)
            return ActionResult(true, "Delete menu khol diya.")
        }

        val candidate = findBottomRightMessageBubble(root)
        if (candidate != null) {
            val rect = Rect()
            candidate.getBoundsInScreen(rect)
            longPress(rect.exactCenterX(), rect.exactCenterY())
            handler.postDelayed({
                if (tapByAlias("unsend").ok) return@postDelayed
                if (tapByAlias("delete").ok) {
                    handler.postDelayed({ if (forEveryone) tapByLabel("Delete for everyone") }, 450L)
                }
            }, 650L)
            return ActionResult(true, "Last message select karke delete/unsend try kar raha hoon.")
        }
        return ActionResult(false, "Message select karke 'unsend' ya 'delete' bolo.")
    }

    fun scheduleOpenInstagramDmAndRun(targetName: String, message: String?, isCall: Boolean, video: Boolean) {
        retryAction(maxAttempts = 12, delayMs = 600L, action = {
            if (!activePackage().contains("instagram")) return@retryAction false
            if (!tapByLabel("Messages").ok && !tapByLabel("Direct").ok && !tapByLabel("Chats").ok) return@retryAction false
            handler.postDelayed({
                if (targetName.isNotBlank()) {
                    tapByLabel(targetName)
                    handler.postDelayed({
                        if (isCall) tapByAlias(if (video) "video_call" else "voice_call")
                        else if (!message.isNullOrBlank()) typeText(message, true)
                    }, 950L)
                }
            }, 1150L)
            true
        })
    }

    fun buildSanitizedUiSnapshot(): String {
        if (isBlocked()) return "BLOCKED_SENSITIVE_APP"
        val root = rootInActiveWindow ?: return "NO_ACTIVE_WINDOW"
        val sb = StringBuilder("pkg=${activePackage()}\n")
        val seen = LinkedHashSet<String>()
        collectLabels(root, seen, 0)
        seen.take(45).forEach { sb.append("- ").append(it).append('\n') }
        return sb.toString()
    }

    private fun retryAction(
        maxAttempts: Int,
        delayMs: Long,
        action: () -> Boolean,
        onExhausted: () -> Unit = {}
    ) {
        var attempt = 0
        val runnable = object : Runnable {
            override fun run() {
                attempt++
                if (action()) return
                if (attempt < maxAttempts) handler.postDelayed(this, delayMs)
                else onExhausted()
            }
        }
        handler.postDelayed(runnable, delayMs)
    }

    private fun findByViewId(root: AccessibilityNodeInfo, id: String): AccessibilityNodeInfo? {
        return try {
            root.findAccessibilityNodeInfosByViewId(id)?.firstOrNull()
        } catch (_: Exception) {
            null
        }
    }

    private fun collectLabels(node: AccessibilityNodeInfo?, out: MutableSet<String>, depth: Int) {
        if (node == null || depth > 10 || out.size >= 45) return
        val txt = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        if (txt.isNotEmpty() && txt.length <= 60) out.add(if (node.isClickable) "[btn] $txt" else txt)
        else if (desc.isNotEmpty() && desc.length <= 60) out.add(if (node.isClickable) "[btn] $desc" else desc)
        for (i in 0 until node.childCount) collectLabels(node.getChild(i), out, depth + 1)
    }

    private fun findEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (root.isEditable) return root
        val cls = root.className?.toString().orEmpty()
        if (cls.contains("EditText")) return root
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            findEditableNode(child)?.let { return it }
        }
        return null
    }

    private fun findNodeByTextOrDesc(
        root: AccessibilityNodeInfo,
        query: String,
        exactFirst: Boolean
    ): AccessibilityNodeInfo? {
        val q = query.lowercase().trim()
        val exact = mutableListOf<AccessibilityNodeInfo>()
        val partial = mutableListOf<AccessibilityNodeInfo>()
        walkMatch(root, q, exact, partial)
        return if (exactFirst) exact.firstOrNull() ?: partial.firstOrNull() else partial.firstOrNull() ?: exact.firstOrNull()
    }

    private fun walkMatch(
        node: AccessibilityNodeInfo?,
        q: String,
        exact: MutableList<AccessibilityNodeInfo>,
        partial: MutableList<AccessibilityNodeInfo>
    ) {
        if (node == null) return
        val t = node.text?.toString()?.lowercase()?.trim().orEmpty()
        val d = node.contentDescription?.toString()?.lowercase()?.trim().orEmpty()
        if (t == q || d == q) exact.add(node)
        else if ((t.isNotEmpty() && t.contains(q)) || (d.isNotEmpty() && d.contains(q))) partial.add(node)
        for (i in 0 until node.childCount) walkMatch(node.getChild(i), q, exact, partial)
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var hops = 0
        while (cur != null && hops < 5) {
            if (cur.isClickable) {
                return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            cur = cur.parent
            hops++
        }
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (!rect.isEmpty) {
            val path = Path().apply { moveTo(rect.exactCenterX(), rect.exactCenterY()) }
            val g = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 60L))
                .build()
            return dispatchGesture(g, null, null)
        }
        return false
    }

    private fun findBottomRightMessageBubble(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val dm = resources.displayMetrics
        var best: AccessibilityNodeInfo? = null
        var bestY = 0
        fun walk(node: AccessibilityNodeInfo?) {
            if (node == null) return
            val text = node.text?.toString().orEmpty()
            if (text.isNotBlank()) {
                val r = Rect()
                node.getBoundsInScreen(r)
                val isLowerArea = r.bottom < dm.heightPixels * 0.86 && r.top > dm.heightPixels * 0.18
                val isRightish = r.centerX() >= dm.widthPixels * 0.45
                if (isLowerArea && isRightish && r.bottom > bestY) {
                    bestY = r.bottom
                    best = node
                }
            }
            for (i in 0 until node.childCount) walk(node.getChild(i))
        }
        walk(root)
        return best
    }

    private fun longPress(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 650L))
            .build()
        return dispatchGesture(g, null, null)
    }

    private fun okOrFail(ok: Boolean, successMsg: String): ActionResult {
        return if (ok) ActionResult(true, successMsg)
        else ActionResult(false, "Action execute nahi hua. Accessibility permission check karo.")
    }
}
