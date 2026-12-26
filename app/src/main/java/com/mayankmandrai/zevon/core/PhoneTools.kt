package com.mayankmandrai.zevon.core

import android.Manifest
import android.annotation.SuppressLint
import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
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
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PhoneTools(private val context: Context) {

    private var ringPlayer: MediaPlayer? = null

    private val appAliases = mapOf(
        "whatsapp" to "com.whatsapp",
        "whatsapp business" to "com.whatsapp.w4b",
        "instagram" to "com.instagram.android",
        "insta" to "com.instagram.android",
        "youtube" to "com.google.android.youtube",
        "yt" to "com.google.android.youtube",
        "telegram" to "org.telegram.messenger",
        "chrome" to "com.android.chrome",
        "browser" to "com.android.chrome",
        "spotify" to "com.spotify.music",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "settings" to "com.android.settings",
        "google" to "com.google.android.googlequicksearchbox",
        "play store" to "com.android.vending",
        "gmail" to "com.google.android.gm"
    )

    fun lookupPhoneNumber(nameOrNumber: String): Pair<String, String>? {
        val cleaned = nameOrNumber.trim()
        if (cleaned.isEmpty()) return null
        val digitsOnly = cleaned.replace(Regex("[\\s\\-()]"), "")
        if (digitsOnly.matches(Regex("^\\+?\\d{6,15}$"))) {
            return digitsOnly to digitsOnly
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }

        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        var bestMatch: Pair<String, String>? = null
        val q = cleaned.lowercase(Locale.ROOT)
        try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIdx) ?: continue
                    val number = cursor.getString(numIdx) ?: continue
                    val nLower = name.lowercase(Locale.ROOT)
                    if (nLower == q) return name to number.replace(Regex("[^+\\d]"), "")
                    if (bestMatch == null && nLower.contains(q)) {
                        bestMatch = name to number.replace(Regex("[^+\\d]"), "")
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
                ActionResult(false, "Contacts permission allow karo taaki main '$target' ka number dhoond saku.")
            } else {
                ActionResult(false, "'$target' contact nahi mila.")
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

    fun openWhatsAppChat(target: String, prefillText: String = ""): ActionResult {
        val resolved = lookupPhoneNumber(target)
        if (resolved != null) {
            var num = resolved.second.replace(Regex("[^\\d]"), "")
            if (num.length == 10) num = "91$num" // Default India country code
            val encoded = URLEncoder.encode(prefillText, "UTF-8")
            val url = if (prefillText.isNotEmpty()) {
                "https://api.whatsapp.com/send?phone=$num&text=$encoded"
            } else {
                "https://api.whatsapp.com/send?phone=$num"
            }
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                setPackage("com.whatsapp")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.startActivity(intent)
                ActionResult(true, "WhatsApp pe ${resolved.first} ki chat khol di.")
            } catch (_: Exception) {
                // Fallback without package pin (WhatsApp Business or browser)
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    ActionResult(true, "WhatsApp pe ${resolved.first} ki chat khol di.")
                } catch (e: Exception) {
                    ActionResult(false, "WhatsApp open nahi ho paya: ${e.message}")
                }
            }
        }
        return openApp("WhatsApp")
    }

    fun openApp(appName: String): ActionResult {
        val lower = appName.trim().lowercase(Locale.ROOT)
        val pm = context.packageManager

        if (lower == "camera") {
            return try {
                val i = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(i)
                ActionResult(true, "Camera khol diya.")
            } catch (_: Exception) {
                ActionResult(false, "Camera open nahi ho paya.")
            }
        }

        // Known alias lookup first
        appAliases[lower]?.let { pkg ->
            pm.getLaunchIntentForPackage(pkg)?.let { launch ->
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return ActionResult(true, "${appName.replaceFirstChar { it.uppercase() }} khol diya.")
            }
        }

        // Scan installed launcher apps by label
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

    fun youtubeSearch(query: String): ActionResult {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val ytIntent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage("com.google.android.youtube")
            putExtra("query", query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(ytIntent)
            ActionResult(true, "YouTube pe '$query' search kar diya.")
        } catch (_: Exception) {
            try {
                val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(web)
                ActionResult(true, "YouTube pe '$query' search khol diya.")
            } catch (e: Exception) {
                ActionResult(false, "YouTube search fail: ${e.message}")
            }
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
            val hh = hour.toString().padStart(2, '0')
            val mm = minute.toString().padStart(2, '0')
            ActionResult(true, "$hh:$mm ka alarm laga diya.")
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
            ActionResult(true, if (enabled) "Torch on kar diya." else "Torch off kar diya.")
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
        val action = when (section) {
            "wifi" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "smart_lock" -> Settings.ACTION_SECURITY_SETTINGS
            "app" -> {
                val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(i)
                return ActionResult(true, "ZEVON App Info khol diya. Restricted settings allow karne ke liye upar 3-dot menu check karo.")
            }
            else -> Settings.ACTION_SETTINGS
        }
        return try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val label = if (section == "smart_lock") "Security / Extend Unlock settings khol di." else "${section.uppercase()} settings khol di."
            ActionResult(true, label)
        } catch (e: Exception) {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ActionResult(true, "Settings khol di.")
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
