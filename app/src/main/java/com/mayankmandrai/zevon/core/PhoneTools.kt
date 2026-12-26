package com.mayankmandrai.zevon.core

import android.Manifest
import android.annotation.SuppressLint
import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class PhoneTools(private val context: Context) {

    private val prefs = ZevonPrefs(context)
    private var ringPlayer: MediaPlayer? = null
    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val appAliases = mapOf(
        "whatsapp" to "com.whatsapp",
        "wa" to "com.whatsapp",
        "whatsapp business" to "com.whatsapp.w4b",
        "instagram" to "com.instagram.android",
        "insta" to "com.instagram.android",
        "youtube" to "com.google.android.youtube",
        "yt" to "com.google.android.youtube",
        "telegram" to "org.telegram.messenger",
        "tg" to "org.telegram.messenger",
        "chrome" to "com.android.chrome",
        "browser" to "com.android.chrome",
        "spotify" to "com.spotify.music",
        "music" to "com.spotify.music",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "settings" to "com.android.settings",
        "setting" to "com.android.settings",
        "google" to "com.google.android.googlequicksearchbox",
        "play store" to "com.android.vending",
        "gmail" to "com.google.android.gm"
    )

    companion object {
        private val HONORIFICS = setOf(
            "bhaiya", "bhai", "bhayia", "bhaia", "bhau", "dada", "da",
            "didi", "di", "behen", "sister", "sis", "bro", "brother",
            "ji", "jee", "sir", "mam", "maam", "madam",
            "chacha", "chachi", "mama", "mami", "bua", "fufa", "tau", "tai",
            "uncle", "aunty", "aunt", "dost", "friend", "yaar", "yar",
            "babu", "beta", "number", "phone", "contact", "ka", "ki", "ke", "ko", "mera", "meri", "mere"
        )

        fun normalizeName(raw: String): String {
            val tokens = raw.lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }
            val stripped = tokens.filterNot { it in HONORIFICS }
            return (if (stripped.isNotEmpty()) stripped else tokens).joinToString(" ").trim()
        }
    }

    /**
     * Checks:
     * 1. Raw phone digits
     * 2. User's Custom Saved Contacts / Nickname Aliases (ZEVON Settings)
     * 3. Android Phone Contacts with smart honorific stripping ("rahul bhaiya" -> "Rahul") + fuzzy token match
     */
    fun lookupPhoneNumber(nameOrNumber: String): Pair<String, String>? {
        val raw = nameOrNumber.trim()
        if (raw.isEmpty()) return null
        val digitsOnly = raw.replace(Regex("[\\s\\-()]"), "")
        if (digitsOnly.matches(Regex("^\\+?\\d{6,15}$"))) {
            return digitsOnly to digitsOnly
        }

        val qLower = raw.lowercase(Locale.ROOT)
        val qNorm = normalizeName(raw)
        val qTokens = qNorm.split(" ").filter { it.isNotBlank() }

        // 1. Check Custom Saved Contacts & Aliases FIRST (highest priority!)
        val saved = prefs.getSavedContacts()
        for (c in saved) {
            val nameLower = c.name.lowercase(Locale.ROOT)
            val aliasList = c.aliases.split(",").map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }
            val allTerms = listOf(nameLower) + aliasList
            if (allTerms.any { it == qLower || normalizeName(it) == qNorm && qNorm.isNotEmpty() }) {
                return c.name to c.phone.replace(Regex("[^+\\d]"), "")
            }
        }
        for (c in saved) {
            val nameNorm = normalizeName(c.name)
            val aliasNorms = c.aliases.split(",").map { normalizeName(it) }.filter { it.isNotEmpty() }
            val allNorms = listOf(nameNorm) + aliasNorms
            if (qNorm.isNotEmpty() && allNorms.any { it.contains(qNorm) || qNorm.contains(it) }) {
                return c.name to c.phone.replace(Regex("[^+\\d]"), "")
            }
        }

        // 2. Check Android Phone Contacts with smart honorific stripping + scoring
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }

        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        var bestScore = 0
        var bestMatch: Pair<String, String>? = null
        try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIdx) ?: continue
                    val number = cursor.getString(numIdx) ?: continue
                    val cleanNum = number.replace(Regex("[^+\\d]"), "")
                    val nLower = name.lowercase(Locale.ROOT)
                    val nNorm = normalizeName(name)
                    val nTokens = nNorm.split(" ").filter { it.isNotBlank() }

                    val score = when {
                        nLower == qLower -> 100
                        qNorm.isNotEmpty() && nNorm == qNorm -> 95
                        nLower.contains(qLower) -> 85
                        qNorm.isNotEmpty() && nNorm.startsWith(qNorm) -> 80
                        qNorm.isNotEmpty() && nNorm.contains(qNorm) -> 75
                        qNorm.isNotEmpty() && qNorm.contains(nNorm) && nNorm.length >= 3 -> 70
                        qTokens.isNotEmpty() && qTokens.any { qt -> qt.length >= 3 && nTokens.any { it.startsWith(qt) || qt.startsWith(it) } } -> 60
                        else -> 0
                    }
                    if (score > bestScore) {
                        bestScore = score
                        bestMatch = name to cleanNum
                        if (score == 100) break
                    }
                }
            }
        } catch (_: Exception) {
        }
        return bestMatch
    }

    @SuppressLint("MissingPermission")
    fun placeCall(target: String, dialOnly: Boolean): ActionResult {
        val resolved = lookupPhoneNumber(target)
        val number = resolved?.second
        val display = resolved?.first ?: target

        if (number.isNullOrBlank()) {
            return if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                ActionResult(false, "Contacts permission allow karo ya Settings → Saved Contacts me '$target' add karo.")
            } else {
                ActionResult(false, "'$target' contact nahi mila. Settings → Saved Contacts me add kar do!")
            }
        }

        val canCall = !dialOnly && ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val intent = Intent(if (canCall) Intent.ACTION_CALL else Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:$number")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            ActionResult(true, if (canCall) "$display ko call laga raha hoon." else "$display ka number dialer me khol diya.")
        } catch (e: Exception) {
            ActionResult(false, "Call start nahi hui: ${e.message}")
        }
    }

    /**
     * Uses direct whatsapp://send URI (much faster & bypasses browser resolver on Realme UI 6.0!).
     * ReturnsPair(ActionResult, resolvedNameOrNull)
     */
    fun openWhatsAppChat(target: String, prefillText: String = ""): Pair<ActionResult, Boolean> {
        val resolved = lookupPhoneNumber(target)
        if (resolved != null) {
            var num = resolved.second.replace(Regex("[^\\d]"), "")
            if (num.length == 10) num = "91$num"
            val encoded = URLEncoder.encode(prefillText, "UTF-8")
            val deepUri = if (prefillText.isNotEmpty()) {
                "whatsapp://send?phone=$num&text=$encoded"
            } else {
                "whatsapp://send?phone=$num"
            }
            val directPkg = when {
                isPackageInstalled("com.whatsapp") -> "com.whatsapp"
                isPackageInstalled("com.whatsapp.w4b") -> "com.whatsapp.w4b"
                else -> null
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(deepUri)).apply {
                if (directPkg != null) setPackage(directPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            return try {
                context.startActivity(intent)
                ActionResult(true, "WhatsApp pe ${resolved.first} ki chat khol raha hoon.") to true
            } catch (_: Exception) {
                val web = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://api.whatsapp.com/send?phone=$num" + if (prefillText.isNotEmpty()) "&text=$encoded" else "")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(web)
                    ActionResult(true, "WhatsApp pe ${resolved.first} ki chat khol di.") to true
                } catch (e: Exception) {
                    ActionResult(false, "WhatsApp open nahi hua: ${e.message}") to false
                }
            }
        }
        // Fallback: open WhatsApp directly so Accessibility can search contact name!
        val opened = openApp("WhatsApp")
        return opened to false
    }

    fun isPackageInstalled(pkg: String): Boolean = try {
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: Exception) {
        false
    }

    fun openApp(appName: String): ActionResult {
        val lower = appName.trim().lowercase(Locale.ROOT)
        val pm = context.packageManager

        if (lower == "camera" || lower == "camra") {
            return try {
                context.startActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ActionResult(true, "Camera khol diya.")
            } catch (_: Exception) {
                ActionResult(false, "Camera open nahi ho paya.")
            }
        }

        appAliases[lower]?.let { pkg ->
            pm.getLaunchIntentForPackage(pkg)?.let { launch ->
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return ActionResult(true, "${appName.replaceFirstChar { it.uppercase() }} khol diya.")
            }
        }

        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        for (app in apps) {
            val label = pm.getApplicationLabel(app)?.toString()?.lowercase(Locale.ROOT) ?: continue
            if (label == lower || label.contains(lower)) {
                val launch = pm.getLaunchIntentForPackage(app.packageName) ?: continue
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return ActionResult(true, "${pm.getApplicationLabel(app)} khol diya.")
            }
        }
        return ActionResult(false, "'$appName' app phone me nahi mila.")
    }

    fun openMapsNavigation(destination: String): ActionResult {
        return try {
            val uri = Uri.parse("google.navigation:q=${URLEncoder.encode(destination, "UTF-8")}")
            val i = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.google.android.apps.maps")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(i)
            ActionResult(true, "Google Maps pe '$destination' ka rasta laga diya!")
        } catch (_: Exception) {
            val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=${URLEncoder.encode(destination, "UTF-8")}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(web)
            ActionResult(true, "Maps pe '$destination' khol diya.")
        }
    }

    fun playMusic(query: String): ActionResult {
        return try {
            val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                putExtra(SearchManager.QUERY, query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(i)
            ActionResult(true, "'$query' play kar raha hoon.")
        } catch (_: Exception) {
            youtubeSearch(query)
        }
    }

    fun openInstagramReels(): ActionResult {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/reels/")).apply {
            setPackage("com.instagram.android")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return try {
            context.startActivity(intent)
            ActionResult(true, "Instagram Reels khol raha hoon!")
        } catch (_: Exception) {
            openApp("Instagram")
        }
    }

    fun youtubeSearch(query: String): ActionResult {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
            setPackage("com.google.android.youtube")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return try {
            context.startActivity(viewIntent)
            ActionResult(true, "YouTube pe '$query' search kar diya!")
        } catch (_: Exception) {
            val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(web)
            ActionResult(true, "YouTube pe '$query' search khol diya.")
        }
    }

    fun googleSearch(query: String): ActionResult {
        return try {
            val intent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                putExtra(SearchManager.QUERY, query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ActionResult(true, "Google pe '$query' search kar raha hoon.")
        } catch (_: Exception) {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(web)
            ActionResult(true, "Browser me '$query' search kar diya.")
        }
    }

    fun setAlarm(hour: Int, minute: Int, label: String): ActionResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            ActionResult(true, "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')} ka alarm laga diya.")
        } catch (e: Exception) {
            ActionResult(false, "Alarm set nahi hua: ${e.message}")
        }
    }

    fun setTimer(seconds: Int, label: String): ActionResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            val desc = if (seconds >= 60) "${seconds / 60} minute" else "$seconds second"
            ActionResult(true, "$desc ka timer laga diya.")
        } catch (e: Exception) {
            ActionResult(false, "Timer set nahi hua: ${e.message}")
        }
    }

    fun setTorch(enabled: Boolean): ActionResult {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ActionResult(false, "Flashlight hardware nahi mila.")
            cm.setTorchMode(cameraId, enabled)
            ActionResult(true, if (enabled) "Torch ON kar diya!" else "Torch OFF kar diya!")
        } catch (e: Exception) {
            ActionResult(false, "Torch control fail: ${e.message}")
        }
    }

    fun adjustVolume(mode: String, percent: Int?): ActionResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val stream = AudioManager.STREAM_MUSIC
        val max = am.getStreamMaxVolume(stream)
        return when (mode) {
            "mute" -> {
                am.setStreamVolume(stream, 0, AudioManager.FLAG_SHOW_UI)
                ActionResult(true, "Media volume mute kar diya.")
            }
            "max" -> {
                am.setStreamVolume(stream, max, AudioManager.FLAG_SHOW_UI)
                ActionResult(true, "Volume full (100%) kar diya.")
            }
            "set" -> {
                val target = ((percent ?: 50).coerceIn(0, 100) * max / 100f).toInt()
                am.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
                ActionResult(true, "Volume ${percent}% kar diya.")
            }
            "down" -> {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                am.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                ActionResult(true, "Volume kam kar diya.")
            }
            else -> {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                ActionResult(true, "Volume badha diya.")
            }
        }
    }

    fun openSettings(section: String): ActionResult {
        val intent = when (section) {
            "hotspot" -> Intent().apply {
                component = ComponentName("com.android.settings", "com.android.settings.TetherSettings")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            "wifi" -> Intent(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS)
            "data" -> Intent(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIRELESS_SETTINGS)
            "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            "location" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            "airplane" -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            "display", "darkmode", "autorotate" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            "dnd", "sound" -> Intent(Settings.ACTION_SOUND_SETTINGS)
            "battery" -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            "sync" -> Intent(Settings.ACTION_SYNC_SETTINGS)
            "accessibility" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            "smart_lock" -> Intent(Settings.ACTION_SECURITY_SETTINGS)
            "app" -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            else -> Intent(Settings.ACTION_SETTINGS)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return try {
            context.startActivity(intent)
            ActionResult(true, "${section.replaceFirstChar { it.uppercase() }} settings khol di.")
        } catch (_: Exception) {
            // Fallback for Realme UI/HyperOS custom TetherSettings class names
            val fallback = when (section) {
                "hotspot" -> Intent(Settings.ACTION_WIRELESS_SETTINGS)
                else -> Intent(Settings.ACTION_SETTINGS)
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(fallback)
            ActionResult(true, "${section.replaceFirstChar { it.uppercase() }} settings khol di.")
        }
    }

    suspend fun fireWebhook(hook: WebhookConnector, command: String): ActionResult = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().apply {
                put("connector", hook.name)
                put("trigger", hook.trigger)
                put("command", command)
                put("device", prefs.deviceName)
                put("owner", "Mayank Mandrai")
            }.toString()
            val req = Request.Builder()
                .url(hook.url)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(req).execute().use { res ->
                if (res.isSuccessful) ActionResult(true, "'${hook.name}' connector trigger ho gaya!")
                else ActionResult(false, "'${hook.name}' webhook error (${res.code}).")
            }
        } catch (e: Exception) {
            ActionResult(false, "'${hook.name}' connect nahi hua: ${e.message}")
        }
    }

    fun getBatteryInfo(): Pair<Int, Boolean> {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else -1
        return pct to charging
    }

    fun getTimeAndDateString(): String {
        val df = SimpleDateFormat("hh:mm a, EEEE dd MMM yyyy", Locale("en", "IN"))
        return "Abhi time hai ${df.format(Date())}."
    }

    @Suppress("DEPRECATION")
    fun wakeScreen(): ActionResult {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            val wl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "zevon:wake"
            )
            wl.acquire(4000L)
            ActionResult(true, "Screen jaga di.")
        } catch (e: Exception) {
            ActionResult(false, "Screen wake fail: ${e.message}")
        }
    }

    fun startFindPhoneRing(): ActionResult {
        stopFindPhoneRing()
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
            ActionResult(true, "Find My Phone ring chalu ho gayi! Band karne ke liye 'ring band karo' bolo.")
        } catch (e: Exception) {
            ActionResult(false, "Ring play nahi hui: ${e.message}")
        }
    }

    fun stopFindPhoneRing(): ActionResult {
        return try {
            ringPlayer?.stop()
            ringPlayer?.release()
            ringPlayer = null
            ActionResult(true, "Ring band kar di.")
        } catch (_: Exception) {
            ringPlayer = null
            ActionResult(true, "Ring stopped.")
        }
    }

    fun getClipboardText(): String {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
    }

    fun setClipboardText(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ZEVON", text))
    }

    fun getLocalIpAddress(): String {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "Offline"
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                for (addr in intf.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            return ip
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return "Wi-Fi off"
    }
}
