package com.mayankmandrai.zevon.core

import android.content.Context
import com.mayankmandrai.zevon.accessibility.ZevonAccessibilityService
import com.mayankmandrai.zevon.notifications.ZevonNotificationListener
import com.mayankmandrai.zevon.sync.PeerSyncClient

/**
 * Central command orchestrator for ZEVON.
 * Routes parsed offline actions or Gemini AI tool calls to PhoneTools,
 * AccessibilityService, NotificationListener, or PeerSyncClient.
 */
class ZevonExecutor(private val context: Context) {

    private val prefs = ZevonPrefs(context)
    private val tools = PhoneTools(context)
    private val gemini = GeminiAgentClient(prefs)
    private val peer = PeerSyncClient(prefs)

    suspend fun execute(rawCommand: String, fromPeer: Boolean = false): ActionResult {
        val action = LocalNlpRouter.parse(rawCommand)
        return runAction(action, fromPeer)
    }

    private suspend fun runAction(action: ZevonAction, fromPeer: Boolean): ActionResult {
        val acc = ZevonAccessibilityService.instance

        return when (action) {
            is ZevonAction.SpeakOnly -> ActionResult(true, action.reply)
            is ZevonAction.Call -> tools.placeCall(action.target, action.dialOnly)

            is ZevonAction.WhatsAppSend -> {
                val open = tools.openWhatsAppChat(action.target, action.message)
                if (open.ok && acc != null) {
                    acc.scheduleWhatsAppSendAfterOpen(action.message)
                    ActionResult(true, "WhatsApp pe ${action.target} ko '${action.message}' bhej raha hoon!")
                } else if (open.ok) {
                    ActionResult(true, "${open.reply} (Auto-send ke liye Accessibility ON karo.)")
                } else open
            }

            is ZevonAction.WhatsAppCall -> {
                val open = tools.openWhatsAppChat(action.target)
                if (open.ok && acc != null) {
                    acc.scheduleCallButtonAfterOpen(action.video)
                    ActionResult(true, "WhatsApp ${if (action.video) "video" else "voice"} call ${action.target} ko laga raha hoon.")
                } else open
            }

            is ZevonAction.WhatsAppDeleteLast -> {
                acc?.triggerDeleteOrUnsendMenu(action.forEveryone)
                    ?: ActionResult(false, "Message delete/unsend ke liye Accessibility permission ON karo.")
            }

            is ZevonAction.InstagramMessage -> {
                val open = tools.openApp("Instagram")
                if (open.ok && acc != null) {
                    acc.scheduleOpenInstagramDmAndRun(action.target, action.message, isCall = false, video = false)
                    ActionResult(true, "Instagram khol ke ${action.target} ko DM bhejne ki koshish kar raha hoon.")
                } else {
                    ActionResult(open.ok, "Instagram khol diya. Auto-DM ke liye Accessibility ON karo.")
                }
            }

            is ZevonAction.InstagramCall -> {
                val open = tools.openApp("Instagram")
                if (open.ok && acc != null) {
                    acc.scheduleOpenInstagramDmAndRun(action.target, null, isCall = true, video = action.video)
                    ActionResult(true, "Instagram ${if (action.video) "video" else "voice"} call try kar raha hoon.")
                } else open
            }

            is ZevonAction.InstagramUnsend -> {
                acc?.triggerDeleteOrUnsendMenu(forEveryone = true)
                    ?: ActionResult(false, "Instagram unsend ke liye Accessibility ON karo.")
            }

            is ZevonAction.YouTubeSearch -> tools.youtubeSearch(action.query)
            is ZevonAction.GoogleSearch -> tools.googleSearch(action.query)
            is ZevonAction.OpenApp -> tools.openApp(action.appName)
            is ZevonAction.SetAlarm -> tools.setAlarm(action.hour, action.minute, action.label)
            is ZevonAction.SetTimer -> tools.setTimer(action.seconds, action.label)
            is ZevonAction.Torch -> tools.setTorch(action.enabled)
            is ZevonAction.Volume -> tools.adjustVolume(action.mode, action.percent)
            is ZevonAction.Brightness -> tools.openSettings("display")
            is ZevonAction.OpenSettings -> tools.openSettings(action.section)
            is ZevonAction.StopRing -> tools.stopFindPhoneRing()

            is ZevonAction.UiGlobal -> {
                if (action.command == "wake") tools.wakeScreen()
                else acc?.performGlobalCommand(action.command)
                    ?: ActionResult(false, "'${action.command}' ke liye Settings se Accessibility ON karo.")
            }

            is ZevonAction.UiScroll -> {
                acc?.scroll(action.direction)
                    ?: ActionResult(false, "Reels/Shorts scroll karne ke liye Accessibility ON karo.")
            }

            is ZevonAction.UiTapText -> {
                acc?.tapByLabel(action.label)
                    ?: ActionResult(false, "Screen pe tap karne ke liye Accessibility ON karo.")
            }

            is ZevonAction.UiTapAlias -> {
                acc?.tapByAlias(action.aliasGroup)
                    ?: ActionResult(false, "Like/Subscribe/Comment tap karne ke liye Accessibility ON karo.")
            }

            is ZevonAction.UiTypeAndSend -> {
                acc?.typeText(action.text, action.sendAfter)
                    ?: ActionResult(false, "Auto-type karne ke liye Accessibility ON karo.")
            }

            is ZevonAction.BatteryStatus -> {
                val (pct, charging) = tools.getBatteryInfo()
                ActionResult(true, "${prefs.deviceName} ki battery $pct% hai${if (charging) " aur charge ho rahi hai" else ""}.")
            }

            is ZevonAction.TimeAndDate -> ActionResult(true, tools.getTimeAndDateString())

            is ZevonAction.ReadNotifications -> {
                if (!ZevonNotificationListener.isEnabled()) {
                    ActionResult(false, "Messages padhne ke liye Settings me Notification Access ON karo.")
                } else {
                    val items = ZevonNotificationListener.getRecent(4)
                    if (items.isEmpty()) ActionResult(true, "Abhi koi naya WhatsApp/Instagram/SMS message nahi aaya hai.")
                    else {
                        val summary = items.joinToString(" | ") { "${it.appName} (${it.title}): ${it.text}" }
                        ActionResult(true, "Recent messages: $summary")
                    }
                }
            }

            is ZevonAction.ReplyNotification -> ZevonNotificationListener.replyLatest(action.text)

            is ZevonAction.PeerStatus -> {
                if (fromPeer) runAction(ZevonAction.BatteryStatus, true) else peer.getPeerStatus()
            }

            is ZevonAction.PeerRing -> {
                if (fromPeer) tools.startFindPhoneRing() else peer.ringPeer()
            }

            is ZevonAction.PeerClipboard -> {
                val content = action.text ?: tools.getClipboardText()
                if (content.isBlank()) ActionResult(false, "Clipboard khaali hai.")
                else peer.sendClipboard(content)
            }

            is ZevonAction.PeerCommand -> {
                if (fromPeer) ActionResult(false, "Nested peer command ignored.")
                else peer.sendCommand(action.remoteCommand)
            }

            is ZevonAction.NeedsAi -> {
                val snap = acc?.buildSanitizedUiSnapshot().orEmpty()
                val decision = gemini.ask(action.rawInput, snap)
                when (decision.actionType) {
                    "open_app" -> tools.openApp(decision.target)
                    "google_search" -> tools.googleSearch(decision.target)
                    "youtube_search" -> tools.youtubeSearch(decision.target)
                    "call" -> tools.placeCall(decision.target, false)
                    "whatsapp_send" -> {
                        val r = tools.openWhatsAppChat(decision.target, decision.text)
                        if (r.ok) acc?.scheduleWhatsAppSendAfterOpen(decision.text)
                    }
                    "tap_text" -> acc?.tapByLabel(decision.target)
                    "type_send" -> acc?.typeText(decision.text, true)
                    "scroll" -> acc?.scroll(decision.target.ifBlank { "down" })
                    "torch_on" -> tools.setTorch(true)
                    "torch_off" -> tools.setTorch(false)
                    "battery" -> { /* reply below */ }
                    "lock_screen" -> acc?.performGlobalCommand("lock_screen")
                    "peer_ring" -> if (!fromPeer) peer.ringPeer()
                    "peer_status" -> if (!fromPeer) peer.getPeerStatus()
                    "peer_cmd" -> if (!fromPeer) peer.sendCommand(decision.text)
                }
                ActionResult(true, decision.reply)
            }
        }
    }
}
