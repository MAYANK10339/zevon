package com.mayankmandrai.zevon.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.mayankmandrai.zevon.core.ActionResult

/**
 * ZEVON UI Automation Service.
 * Executes user-commanded taps, typing, Reels/Shorts scrolling, global actions,
 * and WhatsApp/Instagram/YouTube UI macros.
 *
 * Security: Strictly blocks reading/interacting with banking, UPI, password manager,
 * and lock-screen PIN/credential packages.
 */
class ZevonAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ZevonAccessibilityService? = null
            private set

        @Volatile
        var currentPackage: String = ""
            private set

        fun isEnabled(): Boolean = instance != null

        private val BLOCKED_PACKAGES = setOf(
            "com.google.android.apps.nbu.paisa.user", // GPay
            "com.phonepe.app",                        // PhonePe
            "net.one97.paytm",                        // Paytm
            "in.org.npci.upiapp",                     // BHIM
            "com.sbi.lotusintouch",                   // YONO SBI
            "com.csam.icici.bank.imobile",            // iMobile
            "com.snapwork.hdfc",                      // HDFC
            "com.axis.mobile",                        // Axis
            "com.msf.kbank.mobile",                   // Kotak
            "com.x8bit.bitwarden",                    // Bitwarden
            "com.agilebits.onepassword",              // 1Password
            "com.android.systemui.keyguard"
        )

        private val ALIAS_MAP = mapOf(
            "like" to listOf("like", "like button", "like this", "double tap to like"),
            "subscribe" to listOf("subscribe"),
            "follow" to listOf("follow"),
            "comment" to listOf("comment", "comments", "add a comment", "reply"),
            "share" to listOf("share"),
            "send" to listOf("send", "post", "submit"),
            "video_call" to listOf("video call", "start video call", "video"),
            "voice_call" to listOf("voice call", "audio call", "call"),
            "delete" to listOf("delete", "delete for everyone", "delete message"),
            "unsend" to listOf("unsend", "unsend message", "delete for everyone"),
            "search" to listOf("search", "search icon")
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

    private fun isBlocked(pkg: String = currentPackage): Boolean {
        val p = pkg.lowercase()
        if (p in BLOCKED_PACKAGES) return true
        if (p.contains("bank") || p.contains("upi") || p.contains("paytm") || p.contains("password")) return true
        return false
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
                } else {
                    ActionResult(false, "Lock action Android 9+ me supported hai.")
                }
            }
            "screenshot" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    okOrFail(performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT), "Screenshot le liya!")
                } else {
                    ActionResult(false, "Screenshot Android 9+ me supported hai.")
                }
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
        if (!typed) {
            return ActionResult(false, "Text box me type nahi ho paya.")
        }
        if (sendAfter) {
            handler.postDelayed({
                tapByAlias("send")
            }, 350L)
            return ActionResult(true, "'$text' type karke send kar raha hoon.")
        }
        return ActionResult(true, "'$text' type kar diya.")
    }

    fun scheduleWhatsAppSendAfterOpen(message: String) {
        handler.postDelayed({
            if (isBlocked()) return@postDelayed
            // Deep link usually prefills message, so first try clicking Send directly
            val sendRes = tapByAlias("send")
            if (!sendRes.ok && message.isNotBlank()) {
                typeText(message, true)
            }
        }, 1600L)
    }

    fun scheduleCallButtonAfterOpen(video: Boolean) {
        handler.postDelayed({
            if (isBlocked()) return@postDelayed
            tapByAlias(if (video) "video_call" else "voice_call")
        }, 1500L)
    }

    fun triggerDeleteOrUnsendMenu(forEveryone: Boolean): ActionResult {
        if (isBlocked()) return ActionResult(false, "Banking/UPI apps pe blocked hai.")
        val root = rootInActiveWindow ?: return ActionResult(false, "Screen read nahi ho rahi.")

        // First try if Delete / Unsend menu is already visible on screen
        if (forEveryone && tapByLabel("Delete for everyone").ok) {
            return ActionResult(true, "'Delete for everyone' tap kar diya!")
        }
        if (tapByAlias("unsend").ok) {
            return ActionResult(true, "Unsend button tap kar diya!")
        }
        if (tapByAlias("delete").ok) {
            handler.postDelayed({
                if (forEveryone) tapByLabel("Delete for everyone")
            }, 400L)
            return ActionResult(true, "Delete menu khol diya.")
        }

        // Otherwise long-press the bottom-most message bubble on the right side (sent by user)
        val candidate = findBottomRightMessageBubble(root)
        if (candidate != null) {
            val rect = Rect()
            candidate.getBoundsInScreen(rect)
            longPress(rect.exactCenterX(), rect.exactCenterY())
            handler.postDelayed({
                if (tapByAlias("unsend").ok) return@postDelayed
                if (tapByAlias("delete").ok) {
                    handler.postDelayed({
                        if (forEveryone) tapByLabel("Delete for everyone")
                    }, 450L)
                }
            }, 650L)
            return ActionResult(true, "Last message select karke delete/unsend try kar raha hoon.")
        }
        return ActionResult(false, "Message select karke 'unsend' ya 'delete' bolo.")
    }

    fun scheduleOpenInstagramDmAndRun(targetName: String, message: String?, isCall: Boolean, video: Boolean) {
        // Opens Instagram then attempts tapping DM icon -> search target -> type/call
        handler.postDelayed({
            if (isBlocked()) return@postDelayed
            tapByLabel("Messages")
            handler.postDelayed({
                if (targetName.isNotBlank()) {
                    tapByLabel(targetName)
                    handler.postDelayed({
                        if (isCall) {
                            tapByAlias(if (video) "video_call" else "voice_call")
                        } else if (!message.isNullOrBlank()) {
                            typeText(message, true)
                        }
                    }, 900L)
                }
            }, 1100L)
        }, 1600L)
    }

    fun buildSanitizedUiSnapshot(): String {
        if (isBlocked()) return "BLOCKED_SENSITIVE_APP"
        val root = rootInActiveWindow ?: return "NO_ACTIVE_WINDOW"
        val sb = StringBuilder("pkg=$currentPackage\n")
        val seen = LinkedHashSet<String>()
        collectLabels(root, seen, 0)
        seen.take(45).forEach { sb.append("- ").append(it).append('\n') }
        return sb.toString()
    }

    private fun collectLabels(node: AccessibilityNodeInfo?, out: MutableSet<String>, depth: Int) {
        if (node == null || depth > 10 || out.size >= 45) return
        val txt = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        if (txt.isNotEmpty() && txt.length <= 60) out.add(if (node.isClickable) "[btn] $txt" else txt)
        else if (desc.isNotEmpty() && desc.length <= 60) out.add(if (node.isClickable) "[btn] $desc" else desc)
        for (i in 0 until node.childCount) {
            collectLabels(node.getChild(i), out, depth + 1)
        }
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
        if (t == q || d == q) {
            exact.add(node)
        } else if ((t.isNotEmpty() && t.contains(q)) || (d.isNotEmpty() && d.contains(q))) {
            partial.add(node)
        }
        for (i in 0 until node.childCount) {
            walkMatch(node.getChild(i), q, exact, partial)
        }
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
        // Gesture tap fallback at node bounds center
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
