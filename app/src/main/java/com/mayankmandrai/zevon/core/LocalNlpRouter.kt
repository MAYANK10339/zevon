package com.mayankmandrai.zevon.core

import com.mayankmandrai.zevon.ZevonApp
import java.util.Locale

/**
 * Unlocked natural Hinglish / Hindi (Devanagari + Roman) / English command router (v1.3.0).
 *
 * Fixes:
 * - Converts Devanagari Hindi STT output ("यूट्यूब ओपन करो", "राहुल को मैसेज भेजो") -> Hinglish
 * - Messaging works WITHOUT saying "whatsapp" ("rahul ko message bhejo hi", "msg rahul hi")
 * - Dedicated Instagram Reels & YouTube Shorts openers
 * - Flexible YouTube search ("search on youtube X", "youtube pe X", "yt search X")
 */
object LocalNlpRouter {

    private val DEVANAGARI_MAP = listOf(
        "व्हाट्सएप" to "whatsapp", "व्हाट्सऐप" to "whatsapp", "वाट्सएप" to "whatsapp",
        "इंस्टाग्राम" to "instagram", "इंस्टा" to "insta",
        "यूट्यूब" to "youtube", "यू ट्यूब" to "youtube",
        "टेलीग्राम" to "telegram", "स्पॉटिफाई" to "spotify",
        "गूगल" to "google", "क्रोम" to "chrome", "कैमरा" to "camera", "सेटिंग्स" to "settings", "सेटिंग" to "settings",
        "रील्स" to "reels", "रील" to "reel", "शॉर्ट्स" to "shorts", "शॉर्ट" to "short",
        "मैसेज" to "message", "मैसेज़" to "message", "मेसेज" to "message",
        "वीडियो कॉल" to "video call", "वीडियो" to "video", "वॉइस कॉल" to "voice call", "कॉल" to "call", "डायल" to "dial",
        "ओपन" to "open", "खोलो" to "kholo", "खोल दो" to "khol do", "खोल" to "khol",
        "सर्च" to "search", "खोजो" to "search", "चलाओ" to "chalao", "चला" to "chala", "प्ले" to "play", "गाना" to "song",
        "भेजो" to "bhejo", "भेज दो" to "bhej do", "भेज" to "bhej", "लिखो" to "likho",
        "करो" to "karo", "कर दो" to "kardo", "कर" to "kar", "चालू" to "chalu", "बंद" to "band",
        "हॉटस्पॉट" to "hotspot", "वाईफाई" to "wifi", "वाई-फाई" to "wifi", "ब्लूटूथ" to "bluetooth",
        "मोबाइल डेटा" to "mobile data", "डेटा" to "data", "इंटरनेट" to "internet", "नेट" to "net",
        "लोकेशन" to "location", "जीपीएस" to "gps", "डार्क मोड" to "dark mode", "फ्लाइट मोड" to "flight mode", "एयरप्लेन" to "airplane",
        "टॉर्च" to "torch", "फ्लैशलाइट" to "flashlight", "लाइट" to "light",
        "अलार्म" to "alarm", "टाइमर" to "timer", "बैटरी" to "battery", "स्क्रीनशॉट" to "screenshot",
        "आवाज़" to "volume", "आवाज" to "volume", "वॉल्यूम" to "volume", "म्यूट" to "mute", "साइलेंट" to "silent",
        "लाइक" to "like", "सब्सक्राइब" to "subscribe", "फॉलो" to "follow", "कमेंट" to "comment",
        "स्क्रॉल" to "scroll", "नेक्स्ट" to "next", "अगली" to "next", "अगला" to "next", "पिछली" to "prev",
        "नीचे" to "down", "ऊपर" to "up", "डिलीट" to "delete", "अनसेंड" to "unsend",
        "ऑन" to "on", "ऑफ" to "off", "को" to "ko", "पर" to "pe", "पे" to "pe", "में" to "me", "का" to "ka", "की" to "ki", "के" to "ke",
        "और" to "aur", "बजे" to "baje", "सुबह" to "subah", "रात" to "raat", "शाम" to "shaam",
        "मिनट" to "minute", "सेकंड" to "second", "घंटे" to "hour",
        "हाय" to "hi", "हेलो" to "hello", "हे" to "hey", "नमस्ते" to "namaste",
        "ज़ेवॉन" to "zevon", "जेवॉन" to "zevon", "जेवन" to "zevon", "ज़रवॉन" to "zevon", "ज़ेवन" to "zevon",
        "जार्विस" to "jarvis", "जर्विस" to "jarvis", "जारविस" to "jarvis",
        "तुम कौन हो" to "tum kon ho", "कौन हो" to "kon ho", "क्या हाल है" to "kya haal hai", "कैसे हो" to "kaise ho",
        "नोटिफिकेशन" to "notification", "रिप्लाई" to "reply", "जवाब" to "reply",
        "पोको" to "poco", "रियलमी" to "realme", "रिंग" to "ring", "बजाओ" to "bajao", "बताओ" to "batao",
        "होम" to "home", "बैक" to "back", "लॉक" to "lock", "भैया" to "bhaiya", "भाई" to "bhai", "दीदी" to "didi"
    )

    fun normalizeHindiScript(input: String): String {
        var out = input
        for ((hi, en) in DEVANAGARI_MAP) {
            if (out.contains(hi)) out = out.replace(hi, " $en ")
        }
        return out.replace(Regex("\\s+"), " ").trim()
    }

    private val WAKE_PREFIX = Regex(
        "^(?:(?:hey|hi|hello|hlo|ok|okay|oye|sun|suno|bro|bhai|yaar|boss|please|zara|ek\\s+kaam\\s+kar(?:o)?|jara)\\s+)*" +
            "(?:(?:zevon|zervon|zevan|zavon|zivon|jivan|jevon|jebon|javon|jarvis|jarves|jervis|sayon|sevon)[,!\\s]*)*",
        RegexOption.IGNORE_CASE
    )

    private val OPEN_VERBS = listOf(
        "open kar de", "open karde", "open krde", "open kardo", "open krdo",
        "open karo", "open kar", "open kr", "open", "opn",
        "khol do", "kholdo", "khol de", "kholde", "kholo", "khol",
        "chalu kar de", "chalu karde", "chalu karo", "chalu kar", "chalu",
        "chala do", "chalado", "chala de", "chalao", "chala",
        "start karo", "start kar", "start", "launch karo", "launch kar", "launch", "on kar"
    )

    fun parse(rawInput: String): ZevonAction {
        val normalized = normalizeHindiScript(rawInput.trim())
        val cleaned = normalized.replace(WAKE_PREFIX, "").trim()
        val text = if (cleaned.isEmpty()) normalized else cleaned
        val lower = text.lowercase(Locale.ROOT)
            .replace(Regex("[?!.,।]+$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (lower.isEmpty() || lower in setOf("zevon", "zervon", "zevan", "jarvis", "hi", "hello", "hlo", "hey", "oye", "namaste", "ram ram", "salam")) {
            return ZevonAction.SpeakOnly("Haan Mayank! Bolo kya karna hai — main bilkul ready hoon.")
        }

        // Friendly chit-chat offline responses
        if (lower.contains("kaise ho") || lower.contains("kese ho") || lower.contains("kya haal") ||
            lower.contains("how are you") || lower.contains("sab thik") || lower.contains("mast ho")
        ) {
            return ZevonAction.SpeakOnly("Main ekdum mast aur supercharged hoon Mayank! Tum batao, kya karwana hai?")
        }
        if (lower.contains("good morning")) {
            return ZevonAction.SpeakOnly("Good morning Mayank! Aaj ka din zabardast rahe. Koi alarm ya message set karoon?")
        }
        if (lower.contains("good night")) {
            return ZevonAction.SpeakOnly("Good night Mayank! Sone se pehle alarm lagana ho to bol dena.")
        }
        if (lower.contains("thank") || lower.contains("shukriya") || lower.contains("dhanyavad")) {
            return ZevonAction.SpeakOnly("Always ready for you, Mayank!")
        }

        // Identity & Owner credit
        if (lower.contains("tumhara naam") || lower.contains("tera naam") || lower.contains("apna naam") ||
            lower.contains("your name") || lower.contains("naam kya") ||
            lower.contains("kon ho") || lower.contains("kaun ho") || lower.contains("koun ho") ||
            lower.contains("kon h") || lower.contains("kaun h") || lower.contains("who are you") ||
            lower.contains("who r u") || lower.contains("tum kon") || lower.contains("tu kon") ||
            lower.contains("aap kon") || lower.contains("tum kaun") || lower.contains("tu kaun") ||
            lower.contains("intro") || lower.contains("parichay") ||
            lower.contains("owner") || lower.contains("malik") || lower.contains("maalik") ||
            lower.contains("kisne banaya") || lower.contains("kisne bnaya") || lower.contains("banane wala") ||
            lower.contains("creator") || lower.contains("made you")
        ) {
            return ZevonAction.SpeakOnly(
                "Main ${ZevonApp.ASSISTANT_NAME} hoon — ek dual-phone AI orchestrator. Mera owner aur creator ${ZevonApp.OWNER_NAME} hai! Main Realme C55 aur Poco X6 dono pe kaam karta hoon."
            )
        }

        if (lower.contains("kya kya kar") || lower.contains("kya kar sakte") || lower.contains("what can you do") ||
            lower == "help" || lower == "madad" || lower.contains("features")
        ) {
            return ZevonAction.SpeakOnly(
                "Main 24/7 hands-free wake word ('hi zevon' / 'hi jarvis'), calls, WhatsApp/IG messages & video calls, delete/unsend, Reels/Shorts, YouTube/Google search, hotspot/wifi/BT toggles, alarm, torch, notifications, Poco↔Realme sync aur Gemini AI chat — sab kar sakta hoon!"
            )
        }

        // Stop ringing
        if (lower.contains("ring band") || lower.contains("stop ring") || lower.contains("chup ho") || lower.contains("alarm band")) {
            return ZevonAction.StopRing
        }

        // Dual-Phone Sync commands
        val mentionsPeer = lower.contains("poco") || lower.contains("realme") ||
            lower.contains("dusre phone") || lower.contains("doosre phone") || lower.contains("other phone") ||
            lower.contains("second phone")
        if (mentionsPeer) {
            if (lower.contains("battery") || lower.contains("charge") || lower.contains("status") || lower.contains("online")) {
                return ZevonAction.PeerStatus(if (lower.contains("poco")) "Poco X6" else "Realme C55")
            }
            if (lower.contains("ring") || lower.contains("bajao") || lower.contains("baja") || lower.contains("dhundo") || lower.contains("find")) {
                return ZevonAction.PeerRing(if (lower.contains("poco")) "Poco X6" else "Realme C55")
            }
            if (lower.contains("clipboard") || lower.contains("copy bhej")) {
                val content = text.substringAfter(":", "").trim().ifEmpty { null }
                return ZevonAction.PeerClipboard(content)
            }
            val relayRegex = Regex(".*(?:poco(?:\\s+x6)?|realme(?:\\s+c55)?|dusre phone|doosre phone|other phone)\\s+(?:pe|par|me|mein|on)\\s+(.+)", RegexOption.IGNORE_CASE)
            relayRegex.find(text)?.groupValues?.get(1)?.trim()?.let { remoteCmd ->
                if (remoteCmd.isNotEmpty()) return ZevonAction.PeerCommand(remoteCmd)
            }
        }

        // Lock screen honest handling + Wake / Lock
        if (lower.contains("lock khol") || lower.contains("unlock") || lower.contains("password khol") || lower.contains("pin khol")) {
            return ZevonAction.SpeakOnly(
                "Android security ki wajah se koi bhi app secure PIN/Pattern/Fingerprint lock bypass nahi kar sakta. Main screen jaga sakta hoon ya Extend Unlock (Smart Lock) settings khol sakta hoon."
            )
        }
        if (lower.contains("smart lock") || lower.contains("extend unlock")) return ZevonAction.OpenSettings("smart_lock")
        if (lower.contains("screen jaga") || lower.contains("wake screen") || lower.contains("screen on")) return ZevonAction.UiGlobal("wake")
        if (lower.contains("lock kar") || lower.contains("screen lock") || lower.contains("phone lock") || lower.contains("screen band")) return ZevonAction.UiGlobal("lock_screen")

        // Notifications read & reply
        if (lower.contains("notification") || lower.contains("last message") || lower.contains("kiska message") || lower.contains("message padh")) {
            return ZevonAction.ReadNotifications
        }
        Regex("^(?:reply|jawab)(?:\\s+karo|\\s+kar|\\s+do|\\s+bhejo|\\s+bhej)?\\s+(.+)", RegexOption.IGNORE_CASE)
            .find(text)?.let { return ZevonAction.ReplyNotification(it.groupValues[1].trim()) }

        // Instagram commands (with direct Reels tab opener!)
        if (lower.contains("instagram") || lower.contains("insta") || lower.contains("reel")) {
            if (lower.contains("reel") && (lower.contains("scroll") || lower.contains("next") || lower.contains("agli") || lower.contains("agla") || lower.contains("down") || lower.contains("niche") || lower.contains("neeche") || lower.contains("aage"))) {
                return ZevonAction.UiScroll("next_reel")
            }
            if (lower.contains("reel") && (lower.contains("pichli") || lower.contains("previous") || lower.contains("prev") || lower.contains("upar") || lower.contains("up"))) {
                return ZevonAction.UiScroll("prev_reel")
            }
            if (lower.contains("reel") && (hasAnyVerb(lower, OPEN_VERBS) || lower == "reels" || lower == "reel" || lower == "insta reels" || lower == "instagram reels")) {
                return ZevonAction.OpenInstagramReels
            }
            if (lower.contains("unsend") || lower.contains("delete")) return ZevonAction.InstagramUnsend()
            if (lower.contains("video call") || (lower.contains("call") && !lower.contains("like"))) {
                val target = stripNoise(lower, listOf("instagram", "insta", "pe", "par", "me", "mein", "ko", "video", "voice", "audio", "call", "karo", "kar", "lagao", "laga"))
                if (target.isNotEmpty()) return ZevonAction.InstagramCall(target, lower.contains("video"))
            }
            val igMsgRegex = Regex("(?:instagram|insta)\\s+(?:pe|par|me|mein)?\\s*(.+?)\\s+ko\\s+(?:dm|message|msg)?\\s*(?:bhejo|bhej|karo|kar|send)?\\s+(.+)", RegexOption.IGNORE_CASE)
            igMsgRegex.find(text)?.let { m ->
                return ZevonAction.InstagramMessage(m.groupValues[1].trim(), m.groupValues[2].trim())
            }
            if (lower.contains("like")) return ZevonAction.UiTapAlias("like")
            if (lower.contains("follow")) return ZevonAction.UiTapAlias("follow")
            val commentMatch = Regex("comment\\s+(?:karo|kar|likho|likh|post)?\\s+(.+)", RegexOption.IGNORE_CASE).find(text)
            if (commentMatch != null) return ZevonAction.UiTypeAndSend(commentMatch.groupValues[1].trim(), true)
            if (lower.contains("comment")) return ZevonAction.UiTapAlias("comment")
            if (lower.contains("reel")) return ZevonAction.OpenInstagramReels
            return ZevonAction.OpenApp("Instagram")
        }

        // YouTube commands (with Shorts opener + super flexible search!)
        if (lower.contains("youtube") || lower.contains("you tube") || lower.contains("shorts") || Regex("\\byt\\b").containsMatchIn(lower)) {
            if (lower.contains("short") && (lower.contains("scroll") || lower.contains("next") || lower.contains("agli"))) {
                return ZevonAction.UiScroll("next_reel")
            }
            if (lower.contains("short") && (hasAnyVerb(lower, OPEN_VERBS) || lower == "shorts" || lower == "youtube shorts" || lower == "yt shorts")) {
                return ZevonAction.OpenYouTubeShorts
            }
            if (lower.contains("subscribe")) return ZevonAction.UiTapAlias("subscribe")
            if (lower.contains("like")) return ZevonAction.UiTapAlias("like")

            // "search on youtube arijit singh" / "search arijit singh on youtube"
            Regex("^(?:search|play|find)\\s+(?:on\\s+(?:youtube|yt)\\s+)?(.+?)(?:\\s+on\\s+(?:youtube|yt))?$", RegexOption.IGNORE_CASE)
                .find(text)?.let { m ->
                    val q = stripNoise(m.groupValues[1], listOf("youtube", "yt", "on", "pe", "me", "search", "karo", "kar", "open", "kholo"))
                    if (q.isNotEmpty() && !isJustOpenWord(q)) return ZevonAction.YouTubeSearch(q)
                }

            val ytSearch1 = Regex(
                "(?:youtube|you\\s*tube|yt)\\s+(?:open\\s*kar(?:o)?\\s+(?:aur\\s+)?|khol\\s*(?:ke)?\\s*|pe|par|me|mein|on|search|play)?\\s*(.+?)\\s+(?:search|dhundo|dhund|chalao|chala|play|dekho|dikhao|dikha|lagao|laga)\\s*(?:karo|kar|do|de)?$",
                RegexOption.IGNORE_CASE
            ).find(text)
            if (ytSearch1 != null) {
                val q = stripNoise(ytSearch1.groupValues[1], listOf("pe", "par", "me", "mein", "aur", "open", "kholo", "khol"))
                if (q.isNotEmpty() && !isJustOpenWord(q)) return ZevonAction.YouTubeSearch(q)
            }

            val ytSearch2 = Regex("(?:youtube|you\\s*tube|yt)\\s+(?:pe|par|me|mein|search|play)\\s+(.+)", RegexOption.IGNORE_CASE).find(text)
            if (ytSearch2 != null) {
                val q = ytSearch2.groupValues[1]
                    .replace(Regex("^(?:kholo|khol|open|search|karo|kar|play|aur)\\s+", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("\\s+(?:karo|kar|do|de|please)$", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (q.isNotEmpty() && !isJustOpenWord(q)) return ZevonAction.YouTubeSearch(q)
            }

            return ZevonAction.OpenApp("YouTube")
        }

        // WhatsApp explicit commands
        if (lower.contains("whatsapp") || lower.contains("whats app") || Regex("\\bwa\\b").containsMatchIn(lower)) {
            val isVideo = lower.contains("video call") || lower.contains("video")
            if (lower.contains("delete") || lower.contains("unsend") || lower.contains("hatao") || lower.contains("hata")) {
                return ZevonAction.WhatsAppDeleteLast(forEveryone = !lower.contains("for me"))
            }
            if (lower.contains("call")) {
                val target = stripNoise(lower, listOf("whatsapp", "whats", "app", "wa", "pe", "par", "me", "mein", "ko", "video", "voice", "audio", "call", "karo", "kar", "kardo", "lagao", "laga", "do", "de"))
                if (target.isNotEmpty()) return ZevonAction.WhatsAppCall(target, isVideo)
            }
            val waMsgRegex = Regex("(?:whatsapp|whats\\s*app|wa)\\s+(?:pe|par|me|mein)?\\s*(.+?)\\s+ko\\s+(?:message|msg|text)?\\s*(?:bhejo|bhej|karo|kar|send|likho|likh)?\\s*(.+)", RegexOption.IGNORE_CASE)
            waMsgRegex.find(text)?.let { m ->
                val target = m.groupValues[1].trim()
                val body = m.groupValues[2].trim().removePrefix("ki ").removePrefix("that ").trim()
                if (target.isNotEmpty() && body.isNotEmpty()) return ZevonAction.WhatsAppSend(target, body)
            }
            val waAltRegex = Regex("send\\s+(?:whatsapp|wa)\\s+(?:message\\s+)?to\\s+(.+?)\\s+(?:saying|text|:)\\s+(.+)", RegexOption.IGNORE_CASE)
            waAltRegex.find(text)?.let { m ->
                return ZevonAction.WhatsAppSend(m.groupValues[1].trim(), m.groupValues[2].trim())
            }
            return ZevonAction.OpenApp("WhatsApp")
        }

        // Direct Messaging WITHOUT saying "whatsapp" ("rahul ko message bhejo hello", "msg rahul hi", "send message to rahul hello")
        Regex("^(.+?)\\s+ko\\s+(?:message|msg|text)\\s*(?:bhejo|bhej|karo|kar|send|likho|likh)?\\s+(.+)$", RegexOption.IGNORE_CASE)
            .find(text)?.let { m ->
                val target = m.groupValues[1].trim()
                val body = m.groupValues[2].trim().removePrefix("ki ").trim()
                if (target.isNotEmpty() && body.isNotEmpty() && !target.contains("insta", true)) {
                    return ZevonAction.WhatsAppSend(target, body)
                }
            }
        Regex("^(?:message|msg|text|whatsapp)\\s+(?:to\\s+)?(\\S+(?:\\s+bhaiya|\\s+bhai|\\s+didi|\\s+ji)?)\\s+(.+)$", RegexOption.IGNORE_CASE)
            .find(text)?.let { m ->
                val target = m.groupValues[1].trim()
                val body = m.groupValues[2].trim()
                if (target.lowercase() !in setOf("padho", "padh", "open", "kholo", "khol", "delete", "unsend", "me", "pe")) {
                    return ZevonAction.WhatsAppSend(target, body)
                }
            }
        Regex("^send\\s+(?:a\\s+)?(?:message|msg|text)\\s+to\\s+(.+?)\\s+(?:saying|that|:)\\s+(.+)$", RegexOption.IGNORE_CASE)
            .find(text)?.let { m ->
                return ZevonAction.WhatsAppSend(m.groupValues[1].trim(), m.groupValues[2].trim())
            }

        // Google Search
        if (lower.contains("google pe") || lower.contains("google par") || lower.contains("google search") || lower.startsWith("search ")) {
            val q = text
                .replace(Regex("^(?:google\\s+(?:pe|par|me|mein)?\\s*)", RegexOption.IGNORE_CASE), "")
                .replace(Regex("(?:search\\s+karo|search\\s+kar|search\\s+karke\\s+batao|search|dhundo|dhund)$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("^(?:search\\s+karo|search\\s+kar|search|find)\\s+", RegexOption.IGNORE_CASE), "")
                .trim()
            if (q.isNotEmpty()) return ZevonAction.GoogleSearch(q)
        }

        // Alarm & Timer
        if (lower.contains("alarm")) {
            parseAlarmTime(lower)?.let { (h, m) -> return ZevonAction.SetAlarm(h, m) }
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
        val callMatch1 = Regex("(.+?)\\s+ko\\s+(?:phone\\s+)?(?:call|dial)\\s*(?:karo|kar|kardo|lagao|laga|laga\\s*do)?$", RegexOption.IGNORE_CASE).find(lower)
        if (callMatch1 != null) {
            val target = callMatch1.groupValues[1].trim()
            if (target.isNotEmpty()) return ZevonAction.Call(target, dialOnly = lower.contains("dial"))
        }
        val callMatch2 = Regex("^(?:call|dial|phone lagao|phone laga)\\s+(.+)$", RegexOption.IGNORE_CASE).find(lower)
        if (callMatch2 != null) {
            return ZevonAction.Call(callMatch2.groupValues[1].trim(), dialOnly = lower.startsWith("dial"))
        }

        // Active screen UI controls
        if (lower.contains("next reel") || lower.contains("next short") || lower.contains("agli reel") || lower.contains("reel scroll") || lower.contains("scroll reel")) {
            return ZevonAction.UiScroll("next_reel")
        }
        if (lower.contains("prev reel") || lower.contains("previous reel") || lower.contains("pichli reel")) {
            return ZevonAction.UiScroll("prev_reel")
        }
        if (lower.contains("scroll down") || lower.contains("niche scroll") || lower.contains("neeche scroll") || lower == "niche jao" || lower == "niche" || lower == "down") {
            return ZevonAction.UiScroll("down")
        }
        if (lower.contains("scroll up") || lower.contains("upar scroll") || lower == "upar jao" || lower == "upar" || lower == "up") {
            return ZevonAction.UiScroll("up")
        }
        if (lower.contains("swipe left")) return ZevonAction.UiScroll("left")
        if (lower.contains("swipe right")) return ZevonAction.UiScroll("right")
        if (lower.contains("subscribe")) return ZevonAction.UiTapAlias("subscribe")
        if (lower == "like" || lower == "like kar" || lower == "like karo" || lower.contains("is video ko like") || lower.contains("is reel ko like")) {
            return ZevonAction.UiTapAlias("like")
        }
        if (lower.contains("unsend")) return ZevonAction.UiTapAlias("unsend")
        if (lower.contains("delete for everyone") || lower.contains("message delete")) return ZevonAction.WhatsAppDeleteLast(true)
        if (lower.contains("comment kar") || lower.contains("comment likh")) {
            val body = text.replace(Regex(".*comment\\s+(?:karo|kar|likho|likh)\\s*", RegexOption.IGNORE_CASE), "").trim()
            return if (body.isNotEmpty()) ZevonAction.UiTypeAndSend(body, true) else ZevonAction.UiTapAlias("comment")
        }
        if (lower == "comment" || lower.contains("comments khol")) return ZevonAction.UiTapAlias("comment")
        if (lower.startsWith("type ") || lower.startsWith("likho ") || lower.startsWith("likh ")) {
            val body = text.replace(Regex("^(?:type|likho|likh)\\s+(?:karo\\s+|kar\\s+)?", RegexOption.IGNORE_CASE), "").trim()
            return ZevonAction.UiTypeAndSend(body, sendAfter = lower.contains("send") || lower.contains("bhej"))
        }
        Regex("^(?:tap|click)\\s+(?:on\\s+)?(.+)$", RegexOption.IGNORE_CASE).find(text)?.let {
            return ZevonAction.UiTapText(it.groupValues[1].trim())
        }
        Regex("^(.+?)\\s+(?:pe|par)\\s+(?:tap|click)\\s*(?:karo|kar|do|de)?$", RegexOption.IGNORE_CASE).find(text)?.let {
            return ZevonAction.UiTapText(it.groupValues[1].trim())
        }

        // Torch
        if (lower.contains("torch") || lower.contains("flashlight") || lower.contains("flash light")) {
            val off = lower.contains("off") || lower.contains("band") || lower.contains("bujha")
            return ZevonAction.Torch(!off)
        }

        // Volume
        if (lower.contains("volume") || lower.contains("awaaz") || lower.contains("awaz") || lower.contains("sound") || lower == "mute") {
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

        if (lower.contains("brightness")) {
            return when {
                lower.contains("kam") || lower.contains("down") -> ZevonAction.Brightness("down")
                lower.contains("badha") || lower.contains("up") || lower.contains("full") -> ZevonAction.Brightness("up")
                else -> ZevonAction.Brightness("settings")
            }
        }

        // Voice Add Contact
        Regex("^(?:save|add)\\s+contact\\s+(.+?)\\s+(\\+?\\d{6,15})$", RegexOption.IGNORE_CASE).find(text)?.let {
            return ZevonAction.AddContact(it.groupValues[1].trim(), it.groupValues[2].trim())
        }
        Regex("^contact\\s+(?:add|save)\\s*(?:karo|kar)?\\s+(.+?)\\s+(\\+?\\d{6,15})$", RegexOption.IGNORE_CASE).find(text)?.let {
            return ZevonAction.AddContact(it.groupValues[1].trim(), it.groupValues[2].trim())
        }

        // Google Maps Navigation
        Regex("(?:maps?\\s+(?:pe|par|me)\\s+|navigate\\s+to\\s+)(.+?)(?:\\s+ka\\s+rasta|\\s+navigate|\\s+dikhao|\\s+dikha|\\s+chalo)?$", RegexOption.IGNORE_CASE).find(text)?.let {
            val dest = it.groupValues[1].trim()
            if (dest.isNotEmpty() && !isJustOpenWord(dest)) return ZevonAction.MapsNavigate(dest)
        }

        // Play Music
        Regex("^(?:play\\s+song|play|song\\s+chala(?:o)?)\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)?.let {
            val q = it.groupValues[1].trim()
            if (q.isNotEmpty()) return ZevonAction.PlayMusic(q)
        }

        // Quick-Settings ON/OFF Toggles
        val turnOn: Boolean? = when {
            lower.contains(" off") || lower.contains("band") || lower.contains("disable") || lower.contains("hatao") -> false
            lower.contains(" on") || lower.contains("chalu") || lower.contains("enable") || lower.contains("start") || lower.contains("laga") -> true
            else -> null
        }
        when {
            lower.contains("hotspot") || lower.contains("hot spot") || lower.contains("tether") -> return ZevonAction.QuickToggle("hotspot", turnOn)
            lower.contains("wifi") || lower.contains("wi-fi") || lower.contains("wlan") -> return ZevonAction.QuickToggle("wifi", turnOn)
            lower.contains("bluetooth") || lower.contains("bt ") -> return ZevonAction.QuickToggle("bluetooth", turnOn)
            lower.contains("mobile data") || lower.contains("internet on") || lower.contains("internet off") ||
                lower.contains("data on") || lower.contains("data off") || lower.contains("data band") || lower.contains("data chalu") ||
                lower.contains("net on") || lower.contains("net off") || lower.contains("net band") || lower.contains("net chalu") ->
                return ZevonAction.QuickToggle("data", turnOn)
            lower.contains("location") || lower.contains("gps") -> return ZevonAction.QuickToggle("location", turnOn)
            lower.contains("airplane") || lower.contains("aeroplane") || lower.contains("flight mode") -> return ZevonAction.QuickToggle("airplane", turnOn)
            lower.contains("auto rotate") || lower.contains("auto-rotate") || lower.contains("rotation") -> return ZevonAction.QuickToggle("autorotate", turnOn)
            lower.contains("dark mode") || lower.contains("dark theme") -> return ZevonAction.QuickToggle("darkmode", turnOn)
            lower.contains("dnd") || lower.contains("do not disturb") -> return ZevonAction.QuickToggle("dnd", turnOn)
            lower.contains("battery saver") || lower.contains("power saving") -> return ZevonAction.QuickToggle("battery", turnOn)
            lower.contains("auto sync") -> return ZevonAction.QuickToggle("sync", turnOn)
            lower.contains("accessibility setting") -> return ZevonAction.OpenSettings("accessibility")
        }

        // Global Navigation
        if (lower.contains("screenshot") || lower.contains("screen shot")) return ZevonAction.UiGlobal("screenshot")
        if (lower == "home" || lower.contains("home jao") || lower.contains("home screen")) return ZevonAction.UiGlobal("home")
        if (lower == "back" || lower.contains("back jao") || lower.contains("peeche jao")) return ZevonAction.UiGlobal("back")
        if (lower.contains("recent")) return ZevonAction.UiGlobal("recents")
        if (lower.contains("notification panel") || lower.contains("notification khol")) return ZevonAction.UiGlobal("notifications")
        if (lower.contains("quick setting") || lower.contains("control center")) return ZevonAction.UiGlobal("quick_settings")

        // Battery / Time
        if (lower.contains("battery") || lower.contains("charge kitna")) return ZevonAction.BatteryStatus
        if (lower.contains("time") || lower.contains("kitne baje") || lower.contains("date") || lower.contains("aaj ki tarikh")) return ZevonAction.TimeAndDate

        // Open ANY app flexibly
        extractOpenAppName(lower)?.let { app ->
            if (app.length in 2..30) return ZevonAction.OpenApp(app)
        }

        // Everything else goes UNLOCKED to Gemini AI
        return ZevonAction.NeedsAi(normalized)
    }

    private fun hasAnyVerb(lower: String, verbs: List<String>): Boolean =
        verbs.any { lower.contains(it) }

    private fun isJustOpenWord(q: String): Boolean =
        q.lowercase(Locale.ROOT) in setOf("open", "kar", "karo", "khol", "kholo", "de", "do", "chalu", "start", "search", "play")

    private fun extractOpenAppName(lower: String): String? {
        for (verb in OPEN_VERBS) {
            if (lower.endsWith(" $verb")) {
                val app = lower.removeSuffix(" $verb")
                    .replace(Regex("^(mera|meri|mere|app|jara|zara|bhai)\\s+"), "")
                    .trim()
                if (app.isNotEmpty() && app.split(" ").size <= 2) return app
            }
            if (lower.startsWith("$verb ")) {
                val app = lower.removePrefix("$verb ")
                    .replace(Regex("\\s+(app|kar|karo|de|do|please)$"), "")
                    .replace(Regex("^(mera|meri|mere|app)\\s+"), "")
                    .trim()
                if (app.isNotEmpty() && app.split(" ").size <= 2) return app
            }
        }
        return null
    }

    private fun stripNoise(input: String, noise: List<String>): String {
        var cleaned = input.lowercase(Locale.ROOT)
        noise.forEach { word -> cleaned = cleaned.replace(Regex("\\b$word\\b"), " ") }
        return cleaned.replace(Regex("\\s+"), " ").trim()
    }

    private fun parseAlarmTime(lower: String): Pair<Int, Int>? {
        val m = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|baje)?").find(lower) ?: return null
        var hour = m.groupValues[1].toIntOrNull() ?: return null
        val minute = m.groupValues[2].toIntOrNull() ?: 0
        val suffix = m.groupValues[3]
        if (suffix == "pm" && hour < 12) hour += 12
        if (suffix == "am" && hour == 12) hour = 0
        if ((lower.contains("raat") || lower.contains("shaam") || lower.contains("dopahar")) && hour in 1..11) hour += 12
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour to minute
    }
}
