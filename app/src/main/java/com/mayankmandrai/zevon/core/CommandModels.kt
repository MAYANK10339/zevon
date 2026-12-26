package com.mayankmandrai.zevon.core

sealed class ZevonAction {
    data class SpeakOnly(val reply: String) : ZevonAction()
    data class Call(val target: String, val dialOnly: Boolean = false) : ZevonAction()
    data class WhatsAppSend(val target: String, val message: String) : ZevonAction()
    data class WhatsAppCall(val target: String, val video: Boolean) : ZevonAction()
    data class WhatsAppDeleteLast(val forEveryone: Boolean = true) : ZevonAction()
    data class InstagramMessage(val target: String, val message: String) : ZevonAction()
    data class InstagramCall(val target: String, val video: Boolean) : ZevonAction()
    data class InstagramUnsend(val target: String? = null) : ZevonAction()
    data class YouTubeSearch(val query: String) : ZevonAction()
    data class GoogleSearch(val query: String) : ZevonAction()
    data class OpenApp(val appName: String) : ZevonAction()
    data class SetAlarm(val hour: Int, val minute: Int, val label: String = "ZEVON Alarm") : ZevonAction()
    data class SetTimer(val seconds: Int, val label: String = "ZEVON Timer") : ZevonAction()
    data class Torch(val enabled: Boolean) : ZevonAction()
    data class Volume(val mode: String, val percent: Int? = null) : ZevonAction() // up, down, mute, max, set
    data class Brightness(val action: String) : ZevonAction() // up, down, settings
    data class OpenSettings(val section: String) : ZevonAction() // wifi, bluetooth, display, lock, smart_lock, accessibility, app
    data class UiGlobal(val command: String) : ZevonAction() // home, back, recents, notifications, quick_settings, screenshot, lock_screen, wake
    data class UiScroll(val direction: String) : ZevonAction() // down, up, left, right, next_reel, prev_reel
    data class UiTapText(val label: String) : ZevonAction()
    data class UiTapAlias(val aliasGroup: String) : ZevonAction() // like, subscribe, comment, share, follow, send, call, video_call, delete, unsend, search
    data class UiTypeAndSend(val text: String, val sendAfter: Boolean = true) : ZevonAction()
    data object BatteryStatus : ZevonAction()
    data object TimeAndDate : ZevonAction()
    data object ReadNotifications : ZevonAction()
    data class ReplyNotification(val text: String) : ZevonAction()
    data object StopRing : ZevonAction()
    data class PeerStatus(val targetPhone: String? = null) : ZevonAction()
    data class PeerRing(val targetPhone: String? = null) : ZevonAction()
    data class PeerClipboard(val text: String? = null) : ZevonAction()
    data class PeerCommand(val remoteCommand: String) : ZevonAction()
    data class NeedsAi(val rawInput: String) : ZevonAction()
}

data class ActionResult(
    val ok: Boolean,
    val reply: String
)

data class ChatEntry(
    val isUser: Boolean,
    val text: String,
    val tag: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
