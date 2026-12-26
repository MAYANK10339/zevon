package com.mayankmandrai.zevon.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.mayankmandrai.zevon.R
import com.mayankmandrai.zevon.accessibility.ZevonAccessibilityService
import com.mayankmandrai.zevon.core.ChatEntry
import com.mayankmandrai.zevon.core.PhoneTools
import com.mayankmandrai.zevon.core.VoiceEngine
import com.mayankmandrai.zevon.core.ZevonExecutor
import com.mayankmandrai.zevon.core.ZevonPrefs
import com.mayankmandrai.zevon.databinding.ActivityMainBinding
import com.mayankmandrai.zevon.notifications.ZevonNotificationListener
import com.mayankmandrai.zevon.sync.ZevonForegroundService
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: ZevonPrefs
    private lateinit var tools: PhoneTools
    private lateinit var executor: ZevonExecutor
    private lateinit var voice: VoiceEngine
    private lateinit var adapter: ChatAdapter

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        updateStatusStrip()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = ZevonPrefs(this)
        tools = PhoneTools(this)
        executor = ZevonExecutor(this)

        adapter = ChatAdapter(mutableListOf())
        binding.rvChat.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        binding.rvChat.adapter = adapter

        voice = VoiceEngine(
            context = this,
            prefs = prefs,
            onStateChange = { state ->
                runOnUiThread {
                    when (state) {
                        VoiceEngine.State.IDLE -> {
                            binding.zevonOrb.mode = ZevonOrbView.OrbMode.IDLE
                            binding.tvOrbState.text = "ONLINE · TAP ORB TO SPEAK"
                        }
                        VoiceEngine.State.LISTENING -> {
                            binding.zevonOrb.mode = ZevonOrbView.OrbMode.LISTENING
                            binding.tvOrbState.text = "LISTENING..."
                        }
                        VoiceEngine.State.SPEAKING -> {
                            binding.zevonOrb.mode = ZevonOrbView.OrbMode.SPEAKING
                            binding.tvOrbState.text = "SPEAKING..."
                        }
                    }
                }
            },
            onFinalText = { spoken ->
                runOnUiThread { submitCommand(spoken) }
            },
            onPartialText = { partial ->
                runOnUiThread { binding.tvOrbState.text = "\"$partial\"" }
            },
            onError = { err ->
                runOnUiThread {
                    binding.tvOrbState.text = err
                }
            }
        )

        setupQuickChips()
        setupListeners()
        requestRuntimePermissions()
        startSyncService()

        if (intent?.getBooleanExtra("auto_listen", false) == true) {
            binding.zevonOrb.postDelayed({ triggerVoice() }, 300L)
        }

        appendMessage(
            isUser = false,
            text = "System online, Mayank! Main ZEVON hoon (${prefs.deviceName}). Voice ya type se commands do — calls, WhatsApp, Instagram Reels, YouTube, alarm, notifications, ya ${prefs.peerName} sync sab ready hai.",
            tag = "READY"
        )
    }

    override fun onResume() {
        super.onResume()
        updateStatusStrip()
        if (prefs.floatingOrbEnabled && Settings.canDrawOverlays(this)) {
            startService(Intent(this, FloatingOverlayService::class.java))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("auto_listen", false)) {
            triggerVoice()
        }
    }

    override fun onDestroy() {
        voice.release()
        super.onDestroy()
    }

    private fun setupListeners() {
        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.zevonOrb.setOnClickListener { triggerVoice() }
        binding.btnMic.setOnClickListener { triggerVoice() }
        binding.btnSend.setOnClickListener { sendTextBox() }
        binding.etCommand.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendTextBox()
                true
            } else false
        }
    }

    private fun setupQuickChips() {
        val chips = listOf(
            "🔋 Battery" to "battery kitni hai",
            "🔦 Torch ON" to "torch on karo",
            "🔦 Torch OFF" to "torch off karo",
            "📩 Msgs" to "last message padho",
            "🎬 Next Reel" to "next reel",
            "❤️ Like" to "like karo",
            "📸 Screenshot" to "screenshot lo",
            "📱 ${prefs.peerName}" to "${prefs.peerName} ki battery batao",
            "🔔 Ring Peer" to "${prefs.peerName} ko ring karo",
            "👤 Owner" to "tumhara owner kaun hai"
        )
        binding.quickChipsRow.removeAllViews()
        chips.forEach { (label, cmd) ->
            val tv = TextView(this).apply {
                text = label
                setTextColor(Color.parseColor("#EEF4FF"))
                textSize = 12f
                setBackgroundResource(R.drawable.bg_card_dark)
                setPadding(28, 16, 28, 16)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = 14 }
                layoutParams = lp
                setOnClickListener { submitCommand(cmd) }
            }
            binding.quickChipsRow.addView(tv)
        }
    }

    private fun sendTextBox() {
        val txt = binding.etCommand.text?.toString().orEmpty().trim()
        if (txt.isEmpty()) return
        binding.etCommand.setText("")
        submitCommand(txt)
    }

    private fun triggerVoice() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }
        voice.startListening()
    }

    private fun submitCommand(cmd: String) {
        appendMessage(isUser = true, text = cmd)
        binding.zevonOrb.mode = ZevonOrbView.OrbMode.THINKING
        binding.tvOrbState.text = "EXECUTING..."

        lifecycleScope.launch {
            val result = executor.execute(cmd)
            appendMessage(isUser = false, text = result.reply, tag = if (result.ok) "OK" else "INFO")
            binding.zevonOrb.mode = ZevonOrbView.OrbMode.IDLE
            binding.tvOrbState.text = "ONLINE · TAP ORB TO SPEAK"
            voice.speak(result.reply)
        }
    }

    private fun appendMessage(isUser: Boolean, text: String, tag: String = "") {
        adapter.add(ChatEntry(isUser = isUser, text = text, tag = tag))
        binding.rvChat.scrollToPosition(adapter.itemCount - 1)
    }

    private fun updateStatusStrip() {
        binding.tvDeviceBadge.text = prefs.deviceName
        val accOn = ZevonAccessibilityService.isEnabled(this)
        val notifOn = ZevonNotificationListener.isEnabled(this)
        binding.tvAccStatus.text = if (accOn) "● UI: ON" else "○ UI: OFF"
        binding.tvAccStatus.setTextColor(Color.parseColor(if (accOn) "#10B981" else "#F59E0B"))

        binding.tvNotifStatus.text = if (notifOn) "● Notif: ON" else "○ Notif: OFF"
        binding.tvNotifStatus.setTextColor(Color.parseColor(if (notifOn) "#10B981" else "#F59E0B"))

        binding.tvIpStatus.text = "IP: ${tools.getLocalIpAddress()}"
    }

    private fun requestRuntimePermissions() {
        val needed = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permLauncher.launch(missing.toTypedArray())
        }
    }

    private fun startSyncService() {
        try {
            ContextCompat.startForegroundService(this, Intent(this, ZevonForegroundService::class.java))
        } catch (_: Exception) {
        }
    }
}
