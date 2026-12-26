package com.mayankmandrai.zevon.core

import com.mayankmandrai.zevon.ZevonApp
import java.util.Locale

/**
 * Fast offline Hinglish / Hindi / English command router for ZEVON.
 * Handles common daily actions instantly without needing internet or an API key.
 */
object LocalNlpRouter {

    fun parse(rawInput: String): ZevonAction {
        val text = rawInput.trim()
        val lower = text.lowercase(Locale.ROOT)
            .replace(Regex("^(hey\\s+|ok\\s+|oye\\s+|hi\\s+|hello\\s+)?zevon[,\\s]*"), "")
            .replace(Regex("^(please|zara|bhai|yaar)\\s+"), "")
            .trim()

        if (lower.isEmpty()) {
            return ZevonAction.SpeakOnly("Haan Mayank, bolo kya karna hai?")
        }

        // Identity & Owner credit
        if (lower.contains("tumhara naam") || lower.contains("your name") ||
            lower.contains("kaun ho") || lower.contains("who are you") ||
            lower.contains("owner") || lower.contains("kisne banaya") ||
            lower.contains("creator") || lower.contains("made you")
        ) {
            return ZevonAction.SpeakOnly(
                "Main ${ZevonApp.ASSISTANT_NAME} hoon — ek dual-phone AI orchestrator. Mera owner aur creator ${ZevonApp.OWNER_NAME} hai."
            )
        }

        // Stop ringing
        if (lower.contains("ring band") || lower.contains("stop ring") || lower.contains("chup ho") || lower.contains("alarm band")) {
            return ZevonAction.StopRing
        }

        // Dual-Phone Sync commands (Realme C55 <-> Poco X6)
        val mentionsPeer = lower.contains("poco") || lower.contains("realme") ||
            lower.contains("dusre phone") || lower.contains("doosre phone") || lower.contains("other phone") ||
            lower.contains("second phone")
        if (mentionsPeer) {
            if (lower.contains("battery") || lower.contains("charge") || lower.contains("status")) {
                return ZevonAction.PeerStatus(if (lower.contains("poco")) "Poco X6" else "Realme C55")
            }
            if (lower.contains("ring") || lower.contains("bajao") || lower.contains("dhundo") || lower.contains("find")) {
                return ZevonAction.PeerRing(if (lower.contains("poco")) "Poco X6" else "Realme C55")
            }
            if (lower.contains("clipboard") || lower.contains("copy bhejo")) {
                val content = text.substringAfter(":", "").trim().ifEmpty { null }
                return ZevonAction.PeerClipboard(content)
            }
            // Relay arbitrary command: e.g. "poco pe youtube kholo"
            val relayRegex = Regex(".*(?:poco(?:\\s+x6)?|realme(?:\\s+c55)?|dusre phone|doosre phone|other phone)\\s+(?:pe|par|me|mein|on)\\s+(.+)", RegexOption.IGNORE_CASE)
            relayRegex.find(text)?.groupValues?.get(1)?.trim()?.let { remoteCmd ->
                if (remoteCmd.isNotEmpty()) return ZevonAction.PeerCommand(remoteCmd)
            }
        }

        // Lock screen honest handling + Screen Wake / Lock
        if (lower.contains("lock kholo") || lower.contains("unlock") || lower.contains("password khol") || lower.contains("pin khol")) {
            return ZevonAction.SpeakOnly(
                "Android security ki wajah se koi bhi app secure PIN/Pattern/Fingerprint lock bypass nahi kar sakta. Main screen jaga sakta hoon ya aapko Extend Unlock (Smart Lock) settings khol deta hoon."
            )
        }
        if (lower.contains("smart lock") || lower.contains("extend unlock")) {
            return ZevonAction.OpenSettings("smart_lock")
        }
        if (lower.contains("screen jagao") || lower.contains("wake screen") || lower.contains("screen on")) {
            return ZevonAction.UiGlobal("wake")
        }
        if (lower.contains("lock karo") || lower.contains("screen lock") || lower.contains("phone lock") || lower.contains("screen band")) {
            return ZevonAction.UiGlobal("lock_screen")
        }

        // Notifications read & reply
        if (lower.contains("notification") || lower.contains("last message") || lower.contains("kiska message") || lower.contains("message padh")) {
            return ZevonAction.ReadNotifications
        }
        Regex("^(?:reply|jawab)(?:\\s+karo|\\s+do|\\s+bhejo)?\\s+(.+)", RegexOption.IGNORE_CASE)
            .find(text)?.let {
                return ZevonAction.ReplyNotification(it.groupValues[1].trim())
            }

        // WhatsApp Video / Voice Call
        if (lower.contains("whatsapp") || lower.contains("wa ")) {
            val isVideo = lower.contains("video call") || lower.contains("video")
            if (lower.contains("delete") || lower.contains("unsend") || lower.contains("hatao")) {
                return ZevonAction.WhatsAppDeleteLast(forEveryone = !lower.contains("for me"))
            }
            if (lower.contains("call")) {
                val target = extractTargetBeforeKeyword(lower, listOf("whatsapp", "wa", "pe", "par", "me", "mein", "ko", "video", "voice", "audio", "call", "karo", "lagao", "do"))
                if (target.isNotEmpty()) return ZevonAction.WhatsAppCall(target, isVideo)
            }
            // WhatsApp message: "whatsapp pe rahul ko message bhejo hello"
            val waMsgRegex = Regex("(?:whatsapp|wa)\\s+(?:pe|par|me|mein)?\\s*(.+?)\\s+ko\\s+(?:message|msg|text)?\\s*(?:bhejo|karo|send|likho)?\\s+(.+)", RegexOption.IGNORE_CASE)
            waMsgRegex.find(text)?.let { m ->
                val target = m.groupValues[1].trim()
                val body = m.groupValues[2].trim().removePrefix("ki ").removePrefix("that ").trim()
                if (target.isNotEmpty() && body.isNotEmpty()) {
                    return ZevonAction.WhatsAppSend(target, body)
                }
            }
            val waAltRegex = Regex("send\\s+whatsapp\\s+(?:message\\s+)?to\\s+(.+?)\\s+(?:saying|text|:)\\s+(.+)", RegexOption.IGNORE_CASE)
            waAltRegex.find(text)?.let { m ->
                return ZevonAction.WhatsAppSend(m.groupValues[1].trim(), m.groupValues[2].trim())
            }
            if (lower.contains("khol") || lower.contains("open")) {
                return ZevonAction.OpenApp("WhatsApp")
            }
        }

        // Instagram commands
        if (lower.contains("instagram") || lower.contains("insta ") || lower == "insta" || lower.contains("reels")) {
            if (lower.contains("reel") && (lower.contains("scroll") || lower.contains("next") || lower.contains("agli") || lower.contains("agla") || lower.contains("niche"))) {
                return ZevonAction.UiScroll("next_reel")
            }
            if (lower.contains("reel") && (lower.contains("pichli") || lower.contains("previous") || lower.contains("up"))) {
                return ZevonAction.UiScroll("prev_reel")
            }
            if (lower.contains("unsend") || lower.contains("delete")) {
                return ZevonAction.InstagramUnsend()
            }
            if (lower.contains("video call") || (lower.contains("call") && !lower.contains("like"))) {
                val target = extractTargetBeforeKeyword(lower, listOf("instagram", "insta", "pe", "par", "me", "mein", "ko", "video", "voice", "audio", "call", "karo", "lagao"))
                if (target.isNotEmpty()) return ZevonAction.InstagramCall(target, lower.contains("video"))
            }
            val igMsgRegex = Regex("(?:instagram|insta)\\s+(?:pe|par|me|mein)?\\s*(.+?)\\s+ko\\s+(?:dm|message|msg)?\\s*(?:bhejo|karo|send)?\\s+(.+)", RegexOption.IGNORE_CASE)
            igMsgRegex.find(text)?.let { m ->
                return ZevonAction.InstagramMessage(m.groupValues[1].trim(), m.groupValues[2].trim())
            }
            if (lower.contains("like")) return ZevonAction.UiTapAlias("like")
            if (lower.contains("follow")) return ZevonAction.UiTapAlias("follow")
            val commentMatch = Regex("comment\\s+(?:karo|likho|post)?\\s+(.+)", RegexOption.IGNORE_CASE).find(text)
            if (commentMatch != null) return ZevonAction.UiTypeAndSend(commentMatch.groupValues[1].trim(), true)
            if (lower.contains("comment")) return ZevonAction.UiTapAlias("comment")
            return ZevonAction.OpenApp("Instagram")
        }

        // YouTube commands
        if (lower.contains("youtube") || lower.contains("yt ")) {
            val ytSearch1 = Regex("(?:youtube|yt)\\s+(?:pe|par|me|mein|on)\\s+(.+?)\\s+(?:search|dhundo|chalao|play|dekho)", RegexOption.IGNORE_CASE).find(text)
            if (ytSearch1 != null) return ZevonAction.YouTubeSearch(ytSearch1.groupValues[1].trim())
            val ytSearch2 = Regex("(?:youtube|yt)\\s+(?:pe|par|search|play)\\s+(.+)", RegexOption.IGNORE_CASE).find(text)
            if (ytSearch2 != null) {
                val q = ytSearch2.groupValues[1].replace(Regex("^(kholo|open|search|karo)\\s+", RegexOption.IGNORE_CASE), "").trim()
                if (q.isNotEmpty() && q.lowercase() !in setOf("kholo", "open")) return ZevonAction.YouTubeSearch(q)
            }
            if (lower.contains("shorts") && (lower.contains("scroll") || lower.contains("next"))) {
                return ZevonAction.UiScroll("next_reel")
            }
            if (lower.contains("subscribe")) return ZevonAction.UiTapAlias("subscribe")
            if (lower.contains("like")) return ZevonAction.UiTapAlias("like")
            return ZevonAction.OpenApp("YouTube")
        }

        // Google Search
        if (lower.contains("google pe") || lower.contains("google par") || lower.contains("google search") || lower.startsWith("search ")) {
            val q = text
                .replace(Regex("^(?:google\\s+(?:pe|par|me|mein)?\\s*)", RegexOption.IGNORE_CASE), "")
                .replace(Regex("(?:search\\s+karo|search\\s+karke\\s+batao|search|dhundo)$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("^(?:search\\s+karo|search|find)\\s+", RegexOption.IGNORE_CASE), "")
                .trim()
            if (q.isNotEmpty()) return ZevonAction.GoogleSearch(q)
        }

        // Alarm & Timer
        if (lower.contains("alarm")) {
            parseAlarmTime(lower)?.let { (h, m) ->
                return ZevonAction.SetAlarm(h, m)
            }
        }
        if (lower.contains("timer")) {
            val numMatch = Regex("(\\d+)\\s*(sec|second|min|minute|ghant|hour|hr)").find(lower)
            if (numMatch != null) {
                val n = numMatch.groupValues[1].toIntOrNull() ?: 1
                val unit = numMatch.groupValues[2]
                val sec = when {
                    unit.startsWith("sec") -> n
                    unit.startsWith("min") -> n * 60
                    else -> n * 3600
                }
                return ZevonAction.SetTimer(sec)
            }
        }

        // Direct Phone Call / Dial
        val callMatch1 = Regex("(.+?)\\s+ko\\s+(?:phone\\s+)?(?:call|dial)\\s*(?:karo|lagao|laga\\s*do)?$", RegexOption.IGNORE_CASE).find(lower)
        if (callMatch1 != null) {
            val target = callMatch1.groupValues[1].trim()
            if (target.isNotEmpty()) return ZevonAction.Call(target, dialOnly = lower.contains("dial"))
        }
        val callMatch2 = Regex("^(?:call|dial|phone lagao)\\s+(.+)$", RegexOption.IGNORE_CASE).find(lower)
        if (callMatch2 != null) {
            return ZevonAction.Call(callMatch2.groupValues[1].trim(), dialOnly = lower.startsWith("dial"))
        }

        // Active screen UI quick controls (like, subscribe, comment, unsend, delete, scroll, tap)
        if (lower == "next reel" || lower == "next short" || lower == "agli reel" || lower == "scroll reel" || lower == "reel scroll") {
            return ZevonAction.UiScroll("next_reel")
        }
        if (lower == "prev reel" || lower == "previous reel" || lower == "pichli reel") {
            return ZevonAction.UiScroll("prev_reel")
        }
        if (lower.contains("scroll down") || lower.contains("niche scroll") || lower.contains("neeche scroll") || lower == "niche jao") {
            return ZevonAction.UiScroll("down")
        }
        if (lower.contains("scroll up") || lower.contains("upar scroll") || lower == "upar jao") {
            return ZevonAction.UiScroll("up")
        }
        if (lower.contains("swipe left")) return ZevonAction.UiScroll("left")
        if (lower.contains("swipe right")) return ZevonAction.UiScroll("right")
        if (lower.contains("subscribe")) return ZevonAction.UiTapAlias("subscribe")
        if (lower.contains("is video ko like") || lower.contains("is reel ko like") || lower == "like" || lower == "like karo") {
            return ZevonAction.UiTapAlias("like")
        }
        if (lower.contains("unsend")) return ZevonAction.UiTapAlias("unsend")
        if (lower.contains("delete for everyone") || lower.contains("message delete")) return ZevonAction.WhatsAppDeleteLast(true)
        if (lower.contains("comment karo") || lower.contains("comment likho")) {
            val body = text.replace(Regex(".*comment\\s+(?:karo|likho)\\s*", RegexOption.IGNORE_CASE), "").trim()
            return if (body.isNotEmpty()) ZevonAction.UiTypeAndSend(body, true) else ZevonAction.UiTapAlias("comment")
        }
        if (lower == "comment" || lower == "comments kholo") return ZevonAction.UiTapAlias("comment")
        if (lower.startsWith("type ") || lower.startsWith("likho ")) {
            val body = text.replace(Regex("^(?:type|likho)\\s+(?:karo\\s+)?", RegexOption.IGNORE_CASE), "").trim()
            return ZevonAction.UiTypeAndSend(body, sendAfter = lower.contains("send"))
        }
        Regex("^(?:tap|click)\\s+(?:on\\s+)?(.+)$", RegexOption.IGNORE_CASE).find(text)?.let {
            return ZevonAction.UiTapText(it.groupValues[1].trim())
        }
        Regex("^(.+?)\\s+(?:pe|par)\\s+(?:tap|click)\\s*(?:karo)?$", RegexOption.IGNORE_CASE).find(text)?.let {
            return ZevonAction.UiTapText(it.groupValues[1].trim())
        }

        // Torch / Flashlight
        if (lower.contains("torch") || lower.contains("flashlight") || lower.contains("flash light")) {
            val off = lower.contains("off") || lower.contains("band") || lower.contains("bujha")
            return ZevonAction.Torch(!off)
        }

        // Volume
        if (lower.contains("volume") || lower.contains("awaaz") || lower.contains("sound") || lower == "mute") {
            Regex("(\\d{1,3})\\s*%?").find(lower)?.groupValues?.get(1)?.toIntOrNull()?.let { pct ->
                return ZevonAction.Volume("set", pct.coerceIn(0, 100))
            }
            return when {
                lower.contains("mute") || lower.contains("silent") || lower.contains("band") -> ZevonAction.Volume("mute")
                lower.contains("full") || lower.contains("max") || lower.contains("100") -> ZevonAction.Volume("max")
                lower.contains("kam") || lower.contains("down") || lower.contains("low") || lower.contains("dhire") -> ZevonAction.Volume("down")
                else -> ZevonAction.Volume("up")
            }
        }

        // Brightness
        if (lower.contains("brightness") || lower.contains("light")) {
            return when {
                lower.contains("kam") || lower.contains("down") -> ZevonAction.Brightness("down")
                lower.contains("badha") || lower.contains("up") || lower.contains("full") -> ZevonAction.Brightness("up")
                else -> ZevonAction.Brightness("settings")
            }
        }

        // System Settings panels
        if (lower.contains("wifi") || lower.contains("wi-fi")) return ZevonAction.OpenSettings("wifi")
        if (lower.contains("bluetooth")) return ZevonAction.OpenSettings("bluetooth")
        if (lower.contains("accessibility setting")) return ZevonAction.OpenSettings("accessibility")

        // Global Navigation
        if (lower.contains("screenshot") || lower.contains("screen shot")) return ZevonAction.UiGlobal("screenshot")
        if (lower == "home" || lower.contains("home jao") || lower.contains("home screen")) return ZevonAction.UiGlobal("home")
        if (lower == "back" || lower.contains("back jao") || lower.contains("peeche jao")) return ZevonAction.UiGlobal("back")
        if (lower.contains("recent")) return ZevonAction.UiGlobal("recents")
        if (lower.contains("notification panel") || lower.contains("notification kholo")) return ZevonAction.UiGlobal("notifications")
        if (lower.contains("quick setting") || lower.contains("control center")) return ZevonAction.UiGlobal("quick_settings")

        // Battery / Time
        if (lower.contains("battery") || lower.contains("charge kitna")) return ZevonAction.BatteryStatus
        if (lower.contains("time") || lower.contains("kitne baje") || lower.contains("date") || lower.contains("aaj ki tarikh")) return ZevonAction.TimeAndDate

        // Open any app: "chrome kholo" / "open spotify"
        val open1 = Regex("^(.+?)\\s+(?:kholo|khol\\s*do|open\\s*karo|chalu\\s*karo)$", RegexOption.IGNORE_CASE).find(lower)
        if (open1 != null) {
            return ZevonAction.OpenApp(open1.groupValues[1].trim())
        }
        val open2 = Regex("^(?:open|launch|start)\\s+(.+)$", RegexOption.IGNORE_CASE).find(lower)
        if (open2 != null) {
            return ZevonAction.OpenApp(open2.groupValues[1].trim())
        }

        // Otherwise hand off to Gemini AI Agent (if configured)
        return ZevonAction.NeedsAi(text)
    }

    private fun extractTargetBeforeKeyword(lower: String, noise: List<String>): String {
        var cleaned = lower
        noise.forEach { word ->
            cleaned = cleaned.replace(Regex("\\b$word\\b"), " ")
        }
        return cleaned.replace(Regex("\\s+"), " ").trim()
    }

    private fun parseAlarmTime(lower: String): Pair<Int, Int>? {
        val m = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|baje)?").find(lower) ?: return null
        var hour = m.groupValues[1].toIntOrNull() ?: return null
        val minute = m.groupValues[2].toIntOrNull() ?: 0
        val suffix = m.groupValues[3]
        if (suffix == "pm" && hour < 12) hour += 12
        if (suffix == "am" && hour == 12) hour = 0
        if ((lower.contains("raat") || lower.contains("shaam") || lower.contains("dopahar")) && hour in 1..11) {
            hour += 12
        }
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour to minute
    }
}
