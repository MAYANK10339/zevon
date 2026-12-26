package com.mayankmandrai.zevon.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.ContactsContract
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.mayankmandrai.zevon.R
import com.mayankmandrai.zevon.accessibility.ZevonAccessibilityService
import com.mayankmandrai.zevon.core.GeminiAgentClient
import com.mayankmandrai.zevon.core.PhoneTools
import com.mayankmandrai.zevon.core.SavedContact
import com.mayankmandrai.zevon.core.WebhookConnector
import com.mayankmandrai.zevon.core.ZevonPrefs
import com.mayankmandrai.zevon.databinding.ActivitySettingsBinding
import com.mayankmandrai.zevon.notifications.ZevonNotificationListener
import com.mayankmandrai.zevon.sync.PeerSyncClient
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: ZevonPrefs
    private lateinit var tools: PhoneTools

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshStatusBadges()
    }

    private val contactPicker = registerForActivityResult(
        ActivityResultContracts.PickContact()
    ) { uri ->
        if (uri != null) fillContactFromUri(uri)
    }

    @SuppressLint("BatteryLife")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = ZevonPrefs(this)
        tools = PhoneTools(this)

        binding.tvMyIp.text = "Is phone ka Sync IP: ${tools.getLocalIpAddress()}:${prefs.syncPort}"
        binding.etDeviceName.setText(prefs.deviceName)
        binding.etPeerName.setText(prefs.peerName)
        binding.etPeerIp.setText(prefs.peerIp)
        binding.etSyncPin.setText(prefs.syncPin)
        binding.etGeminiKey.setText(prefs.geminiApiKey)
        binding.etGeminiModel.setText(prefs.geminiModel)
        binding.swAlwaysOnMic.isChecked = prefs.alwaysOnMic
        binding.swHindiStt.isChecked = prefs.voiceLang == "hi-IN"
        binding.swTts.isChecked = prefs.ttsEnabled
        binding.swFloatingOrb.isChecked = prefs.floatingOrbEnabled

        binding.btnBack.setOnClickListener { finish() }

        // Permission Rows
        binding.rowAppInfo.setOnClickListener { tools.openSettings("app") }
        binding.rowRuntimePerms.setOnClickListener { requestAllRuntimePermissions() }
        binding.rowAccessibility.setOnClickListener { tools.openSettings("accessibility") }
        binding.rowNotifications.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        binding.rowOverlay.setOnClickListener {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        binding.rowBattery.setOnClickListener {
            val pm = getSystemService(PowerManager::class.java)
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } else {
                Toast.makeText(this, "Battery pehle se Unrestricted hai ✓", Toast.LENGTH_SHORT).show()
            }
        }
        binding.rowSmartLock.setOnClickListener { tools.openSettings("smart_lock") }

        // Saved Contacts & Nicknames
        binding.btnPickContact.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                permLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
            } else {
                contactPicker.launch(null)
            }
        }

        binding.btnAddContact.setOnClickListener {
            val name = binding.etContactName.text?.toString().orEmpty().trim()
            val phone = binding.etContactPhone.text?.toString().orEmpty().trim()
            val aliases = binding.etContactAliases.text?.toString().orEmpty().trim()
            if (name.isEmpty() || phone.isEmpty()) {
                Toast.makeText(this, "Name aur Phone Number dono daalo.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.addOrUpdateContact(SavedContact(name, phone, aliases))
            binding.etContactName.setText("")
            binding.etContactPhone.setText("")
            binding.etContactAliases.setText("")
            renderSavedContacts()
            Toast.makeText(this, "Saved: $name ✓", Toast.LENGTH_SHORT).show()
        }

        // Custom Webhook Connectors
        binding.btnAddWebhook.setOnClickListener {
            val name = binding.etHookName.text?.toString().orEmpty().trim()
            val trigger = binding.etHookTrigger.text?.toString().orEmpty().trim()
            val url = binding.etHookUrl.text?.toString().orEmpty().trim()
            if (name.isEmpty() || url.isEmpty()) {
                Toast.makeText(this, "Connector Name aur URL daalo.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.addOrUpdateWebhook(WebhookConnector(name, trigger.ifEmpty { name.lowercase() }, url))
            binding.etHookName.setText("")
            binding.etHookTrigger.setText("")
            binding.etHookUrl.setText("")
            renderWebhooks()
            Toast.makeText(this, "Connector added: $name ✓", Toast.LENGTH_SHORT).show()
        }

        // Gemini AI Test & Save
        binding.btnTestGemini.setOnClickListener {
            savePrefs()
            prefs.cachedWorkingModel = ""
            binding.tvActiveModel.text = "Testing & auto-detecting best live model..."
            lifecycleScope.launch {
                val res = GeminiAgentClient(prefs).testConnection()
                refreshStatusBadges()
                Toast.makeText(this@SettingsActivity, res.reply, Toast.LENGTH_LONG).show()
            }
        }

        binding.btnPingPeer.setOnClickListener {
            savePrefs()
            lifecycleScope.launch {
                val res = PeerSyncClient(prefs).getPeerStatus()
                Toast.makeText(this@SettingsActivity, res.reply, Toast.LENGTH_LONG).show()
            }
        }

        binding.btnSave.setOnClickListener {
            savePrefs()
            Toast.makeText(this, "Settings saved! Owner: Mayank Mandrai", Toast.LENGTH_SHORT).show()
            val svc = Intent(this, com.mayankmandrai.zevon.sync.ZevonForegroundService::class.java).apply {
                action = if (prefs.alwaysOnMic) {
                    com.mayankmandrai.zevon.sync.ZevonForegroundService.ACTION_START_247
                } else {
                    com.mayankmandrai.zevon.sync.ZevonForegroundService.ACTION_STOP_247
                }
            }
            ContextCompat.startForegroundService(this, svc)
            if (prefs.floatingOrbEnabled && Settings.canDrawOverlays(this)) {
                startService(Intent(this, FloatingOverlayService::class.java))
            } else {
                stopService(Intent(this, FloatingOverlayService::class.java))
            }
            refreshStatusBadges()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatusBadges()
        renderSavedContacts()
        renderConnectorsStatus()
        renderWebhooks()
    }

    private fun refreshStatusBadges() {
        val accBound = ZevonAccessibilityService.instance != null
        val accOn = ZevonAccessibilityService.isEnabled(this)
        val notifOn = ZevonNotificationListener.isEnabled(this)
        val overlayOn = Settings.canDrawOverlays(this)
        val batteryOk = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

        val runtimeList = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runtimeList.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val grantedCount = runtimeList.count {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
        val runtimeOk = grantedCount == runtimeList.size

        val connectedCount = listOf(runtimeOk, accBound, notifOn, overlayOn, batteryOk).count { it }
        binding.tvCoreSummary.text = "Core Connected: $connectedCount/5 ${if (connectedCount == 5) "✓ ALL READY!" else "· Owner: Mayank Mandrai"}"
        binding.tvCoreSummary.setBackgroundResource(if (connectedCount == 5) R.drawable.bg_status_green else R.drawable.bg_status_amber)

        applyRowState(
            binding.rowRuntimePerms,
            runtimeOk,
            "✓ Mic / Call / Contacts ($grantedCount/${runtimeList.size} Granted)",
            "○ Mic / Call / Contacts ($grantedCount/${runtimeList.size} · Tap to Allow)"
        )
        applyRowState(
            binding.rowAccessibility,
            accBound,
            "✓ Accessibility LIVE & Bound (Hotspot/WA/Reels Ready)",
            if (accOn) "◐ Accessibility Enabled — OFF→ON once karo (update ke baad)" else "○ Accessibility OFF (Tap to Enable)"
        )
        applyRowState(
            binding.rowNotifications,
            notifOn,
            "✓ Notification Reader Connected",
            "○ Notification Reader OFF (Tap to Enable)"
        )
        applyRowState(
            binding.rowOverlay,
            overlayOn,
            "✓ Floating Orb Overlay Allowed",
            "○ Floating Orb Overlay OFF (Tap to Allow)"
        )
        applyRowState(
            binding.rowBattery,
            batteryOk,
            "✓ Battery Unrestricted (Background Safe)",
            "○ Battery Restricted (Tap to Fix)"
        )

        binding.tvActiveModel.text = if (prefs.cachedWorkingModel.isNotBlank()) {
            "✓ Working: ${prefs.cachedWorkingModel} (${prefs.cachedApiVersion})"
        } else if (prefs.geminiApiKey.isNotBlank()) {
            "Key saved · Tap Test Gemini AI to verify"
        } else {
            "No API key (offline router active)"
        }
        binding.tvActiveModel.setTextColor(
            Color.parseColor(if (prefs.cachedWorkingModel.isNotBlank()) "#10B981" else "#F59E0B")
        )
    }

    private fun applyRowState(view: TextView, isOn: Boolean, onText: String, offText: String) {
        view.text = if (isOn) onText else offText
        view.setBackgroundResource(if (isOn) R.drawable.bg_status_green else R.drawable.bg_status_amber)
        view.setTextColor(Color.parseColor(if (isOn) "#6EE7B7" else "#FDE68A"))
    }

    private fun renderConnectorsStatus() {
        val c = binding.connectorsStatusContainer
        c.removeAllViews()
        val connectors = listOf(
            "WhatsApp" to tools.isPackageInstalled("com.whatsapp"),
            "Instagram" to tools.isPackageInstalled("com.instagram.android"),
            "YouTube" to tools.isPackageInstalled("com.google.android.youtube"),
            "Telegram" to tools.isPackageInstalled("org.telegram.messenger"),
            "Spotify" to tools.isPackageInstalled("com.spotify.music"),
            "Google Maps" to tools.isPackageInstalled("com.google.android.apps.maps"),
            "Gemini AI" to (prefs.geminiApiKey.isNotBlank()),
            "Peer (${prefs.peerName})" to (prefs.peerIp.isNotBlank())
        )
        connectors.forEach { (name, ok) ->
            val tv = TextView(this).apply {
                text = if (ok) "✓ $name · Connected" else "○ $name · Not Connected"
                textSize = 12f
                setTextColor(Color.parseColor(if (ok) "#6EE7B7" else "#FDE68A"))
                setBackgroundResource(if (ok) R.drawable.bg_status_green else R.drawable.bg_status_amber)
                setPadding(24, 16, 24, 16)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 8 }
            }
            c.addView(tv)
        }
    }

    private fun renderSavedContacts() {
        val c = binding.savedContactsContainer
        c.removeAllViews()
        val list = prefs.getSavedContacts()
        if (list.isEmpty()) {
            val empty = TextView(this).apply {
                text = "Abhi koi custom contact saved nahi hai."
                textSize = 12f
                setTextColor(Color.parseColor("#64748B"))
            }
            c.addView(empty)
            return
        }
        list.forEach { item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundResource(R.drawable.bg_status_green)
                setPadding(22, 14, 16, 14)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 8 }
            }
            val info = TextView(this).apply {
                val aliasPart = if (item.aliases.isNotBlank()) " · [${item.aliases}]" else ""
                text = "✓ ${item.name} (${item.phone})$aliasPart"
                textSize = 12f
                setTextColor(Color.parseColor("#EEF4FF"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val del = TextView(this).apply {
                text = "✕"
                textSize = 16f
                setTextColor(Color.parseColor("#F43F5E"))
                setPadding(16, 0, 8, 0)
                setOnClickListener {
                    prefs.removeContact(item.name)
                    renderSavedContacts()
                }
            }
            row.addView(info)
            row.addView(del)
            c.addView(row)
        }
    }

    private fun renderWebhooks() {
        val c = binding.webhooksContainer
        c.removeAllViews()
        val list = prefs.getWebhooks()
        if (list.isEmpty()) return
        list.forEach { hook ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundResource(R.drawable.bg_status_green)
                setPadding(22, 14, 16, 14)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 8 }
            }
            val info = TextView(this).apply {
                text = "⚡ ${hook.name} · say \"${hook.trigger}\""
                textSize = 12f
                setTextColor(Color.parseColor("#EEF4FF"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val del = TextView(this).apply {
                text = "✕"
                textSize = 16f
                setTextColor(Color.parseColor("#F43F5E"))
                setPadding(16, 0, 8, 0)
                setOnClickListener {
                    prefs.removeWebhook(hook.name)
                    renderWebhooks()
                }
            }
            row.addView(info)
            row.addView(del)
            c.addView(row)
        }
    }

    private fun fillContactFromUri(contactUri: Uri) {
        try {
            var displayName = ""
            var id = ""
            contentResolver.query(contactUri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                    val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx).orEmpty()
                    if (idIdx >= 0) id = cursor.getString(idIdx).orEmpty()
                }
            }
            var phone = ""
            if (id.isNotEmpty()) {
                contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                    "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                    arrayOf(id),
                    null
                )?.use { pCursor ->
                    if (pCursor.moveToFirst()) {
                        phone = pCursor.getString(0).orEmpty()
                    }
                }
            }
            binding.etContactName.setText(displayName)
            binding.etContactPhone.setText(phone)
            if (displayName.isNotEmpty()) {
                binding.etContactAliases.setText("${displayName.lowercase()} bhaiya, ${displayName.lowercase()} bhai")
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Contact read nahi hua: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun requestAllRuntimePermissions() {
        val list = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permLauncher.launch(list.toTypedArray())
    }

    private fun savePrefs() {
        prefs.deviceName = binding.etDeviceName.text?.toString().orEmpty().ifBlank { "Realme C55" }
        prefs.peerName = binding.etPeerName.text?.toString().orEmpty().ifBlank { "Poco X6" }
        prefs.peerIp = binding.etPeerIp.text?.toString().orEmpty()
        prefs.syncPin = binding.etSyncPin.text?.toString().orEmpty().ifBlank { "2026" }
        prefs.geminiApiKey = binding.etGeminiKey.text?.toString().orEmpty()
        val m = binding.etGeminiModel.text?.toString().orEmpty().trim()
        prefs.geminiModel = if (m.isBlank() || m == "gemini-2.5-flash") "auto" else m
        prefs.alwaysOnMic = binding.swAlwaysOnMic.isChecked
        prefs.voiceLang = if (binding.swHindiStt.isChecked) "hi-IN" else "en-IN"
        prefs.ttsEnabled = binding.swTts.isChecked
        prefs.floatingOrbEnabled = binding.swFloatingOrb.isChecked
    }
}
