package com.mayankmandrai.zevon.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.mayankmandrai.zevon.core.GeminiAgentClient
import com.mayankmandrai.zevon.core.PhoneTools
import com.mayankmandrai.zevon.core.ZevonPrefs
import com.mayankmandrai.zevon.databinding.ActivitySettingsBinding
import com.mayankmandrai.zevon.sync.PeerSyncClient
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: ZevonPrefs
    private lateinit var tools: PhoneTools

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
        binding.tvActiveModel.text = if (prefs.cachedWorkingModel.isNotBlank()) {
            "Active Model: ${prefs.cachedWorkingModel} (${prefs.cachedApiVersion})"
        } else {
            "Active Model: auto-detect"
        }
        binding.swTts.isChecked = prefs.ttsEnabled
        binding.swFloatingOrb.isChecked = prefs.floatingOrbEnabled

        binding.btnBack.setOnClickListener { finish() }

        binding.btnSave.setOnClickListener {
            savePrefs()
            Toast.makeText(this, "Settings saved! Owner: Mayank Mandrai", Toast.LENGTH_SHORT).show()
            if (prefs.floatingOrbEnabled && Settings.canDrawOverlays(this)) {
                startService(Intent(this, FloatingOverlayService::class.java))
            } else {
                stopService(Intent(this, FloatingOverlayService::class.java))
            }
        }

        binding.btnTestGemini.setOnClickListener {
            savePrefs()
            prefs.cachedWorkingModel = ""
            binding.tvActiveModel.text = "Testing & auto-detecting best live model..."
            lifecycleScope.launch {
                val res = GeminiAgentClient(prefs).testConnection()
                binding.tvActiveModel.text = if (res.ok) {
                    "✓ Working: ${res.modelUsed} (${prefs.cachedApiVersion})"
                } else {
                    "✕ Failed: ${res.reply.take(70)}"
                }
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

        binding.btnAppInfo.setOnClickListener { tools.openSettings("app") }
        binding.btnAccessibility.setOnClickListener { tools.openSettings("accessibility") }
        binding.btnNotifications.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        binding.btnOverlay.setOnClickListener {
            val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivity(i)
        }
        binding.btnBattery.setOnClickListener {
            val pm = getSystemService(PowerManager::class.java)
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                startActivity(i)
            } else {
                Toast.makeText(this, "Battery optimization already disabled!", Toast.LENGTH_SHORT).show()
            }
        }
        binding.btnSmartLock.setOnClickListener { tools.openSettings("smart_lock") }
    }

    private fun savePrefs() {
        prefs.deviceName = binding.etDeviceName.text?.toString().orEmpty().ifBlank { "Realme C55" }
        prefs.peerName = binding.etPeerName.text?.toString().orEmpty().ifBlank { "Poco X6" }
        prefs.peerIp = binding.etPeerIp.text?.toString().orEmpty()
        prefs.syncPin = binding.etSyncPin.text?.toString().orEmpty().ifBlank { "2026" }
        prefs.geminiApiKey = binding.etGeminiKey.text?.toString().orEmpty()
        val m = binding.etGeminiModel.text?.toString().orEmpty().trim()
        prefs.geminiModel = if (m.isBlank() || m == "gemini-2.5-flash") "auto" else m
        prefs.ttsEnabled = binding.swTts.isChecked
        prefs.floatingOrbEnabled = binding.swFloatingOrb.isChecked
    }
}
