package com.mayankmandrai.zevon.notifications

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.mayankmandrai.zevon.core.ActionResult

class ZevonNotificationListener : NotificationListenerService() {

    data class NotifEntry(
        val appName: String,
        val pkg: String,
        val title: String,
        val text: String,
        val timeMs: Long,
        val replyAction: Notification.Action?,
        val remoteInput: RemoteInput?
    )

    companion object {
        @Volatile
        var instance: ZevonNotificationListener? = null
            private set

        private val recent = ArrayDeque<NotifEntry>()
        private const val MAX_ITEMS = 25

        private val WATCHED_APPS = mapOf(
            "com.whatsapp" to "WhatsApp",
            "com.whatsapp.w4b" to "WhatsApp Business",
            "com.instagram.android" to "Instagram",
            "org.telegram.messenger" to "Telegram",
            "com.google.android.apps.messaging" to "Messages",
            "com.android.mms" to "Messages"
        )

        fun isEnabled(context: android.content.Context? = null): Boolean {
            if (instance != null) return true
            if (context == null) return false
            return try {
                androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(context)
                    .contains(context.packageName)
            } catch (_: Exception) {
                false
            }
        }

        fun getRecent(limit: Int = 5): List<NotifEntry> = synchronized(recent) {
            recent.take(limit)
        }

        fun replyLatest(message: String): ActionResult {
            val ctx = instance ?: return ActionResult(false, "Notification access enable nahi hai.")
            val entry = synchronized(recent) { recent.firstOrNull { it.replyAction != null && it.remoteInput != null } }
                ?: return ActionResult(false, "Reply karne ke liye koi recent message notification nahi mila.")
            return try {
                val intent = Intent()
                val bundle = Bundle().apply {
                    putCharSequence(entry.remoteInput!!.resultKey, message)
                }
                RemoteInput.addResultsToIntent(arrayOf(entry.remoteInput), intent, bundle)
                entry.replyAction!!.actionIntent.send(ctx, 0, intent)
                ActionResult(true, "${entry.appName} pe ${entry.title} ko reply bhej diya: '$message'")
            } catch (e: PendingIntent.CanceledException) {
                ActionResult(false, "Reply expired ho gaya.")
            } catch (e: Exception) {
                ActionResult(false, "Reply send fail: ${e.message}")
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (instance === this) instance = null
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val item = sbn ?: return
        val pkg = item.packageName ?: return
        val appLabel = WATCHED_APPS[pkg] ?: return
        val extras = item.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val body = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        if (title.isEmpty() || body.isEmpty()) return
        if (body.equals("Checking for new messages", true)) return

        var replyAction: Notification.Action? = null
        var remoteInput: RemoteInput? = null
        item.notification.actions?.forEach { action ->
            val ri = action.remoteInputs?.firstOrNull()
            if (ri != null && replyAction == null) {
                replyAction = action
                remoteInput = ri
            }
        }

        synchronized(recent) {
            recent.addFirst(
                NotifEntry(
                    appName = appLabel,
                    pkg = pkg,
                    title = title,
                    text = body,
                    timeMs = System.currentTimeMillis(),
                    replyAction = replyAction,
                    remoteInput = remoteInput
                )
            )
            while (recent.size > MAX_ITEMS) recent.removeLast()
        }
    }
}
