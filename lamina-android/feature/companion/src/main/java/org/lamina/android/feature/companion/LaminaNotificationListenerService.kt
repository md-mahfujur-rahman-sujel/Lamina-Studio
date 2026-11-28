package org.lamina.android.feature.companion

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dagger.hilt.android.EntryPointAccessors
import org.lamina.android.core.model.CompanionNotificationItem

/**
 * Optional local-only Notification Companion listener (Phase 3).
 * Explicitly opt-in via Android Notification Access settings; never replaces the system notification shade
 * and clears its in-memory snapshot immediately when disconnected or revoked.
 */
class LaminaNotificationListenerService : NotificationListenerService() {

    private fun store(): NotificationCompanionStore =
        EntryPointAccessors.fromApplication(applicationContext, CompanionServiceEntryPoint::class.java)
            .notificationCompanionStore()

    override fun onListenerConnected() {
        super.onListenerConnected()
        val initial = runCatching { activeNotifications?.mapNotNull(::mapSbn) }.getOrNull().orEmpty()
        store().attachListener(initialItems = initial) { key ->
            runCatching { cancelNotification(key) }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        val item = sbn?.let(::mapSbn) ?: return
        store().onNotificationPosted(item)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        val key = sbn?.key ?: return
        store().onNotificationRemoved(key)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        store().onListenerDisconnected()
    }

    private fun mapSbn(sbn: StatusBarNotification): CompanionNotificationItem? {
        val notif = sbn.notification ?: return null
        // Ignore system group summary placeholders without readable titles
        if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return null

        val extras = notif.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()

        if (title.isBlank() && text.isBlank()) return null

        val appLabel = runCatching {
            val info = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(sbn.packageName)

        return CompanionNotificationItem(
            key = sbn.key,
            packageName = sbn.packageName,
            appName = appLabel,
            title = title.ifBlank { appLabel },
            text = text,
            postTimeMs = sbn.postTime,
            isOngoing = sbn.isOngoing,
            isClearable = sbn.isClearable,
            category = notif.category.orEmpty().ifBlank { "general" },
        )
    }
}
