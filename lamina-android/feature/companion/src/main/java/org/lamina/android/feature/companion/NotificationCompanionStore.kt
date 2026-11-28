package org.lamina.android.feature.companion

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.lamina.android.core.model.CompanionNotificationItem
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local-only in-memory notification companion store (Phase 3).
 * Notification payloads are never persisted to unencrypted logs or transmitted off-device.
 */
@Singleton
class NotificationCompanionStore @Inject constructor() {

    private val _listenerConnected = MutableStateFlow(false)
    val listenerConnected: StateFlow<Boolean> = _listenerConnected.asStateFlow()

    private val _notifications = MutableStateFlow<List<CompanionNotificationItem>>(emptyList())
    val notifications: StateFlow<List<CompanionNotificationItem>> = _notifications.asStateFlow()

    private val _lastDisconnectEpochMs = MutableStateFlow(0L)
    val lastDisconnectEpochMs: StateFlow<Long> = _lastDisconnectEpochMs.asStateFlow()

    private var activeServiceDismissCallback: ((String) -> Unit)? = null

    fun attachListener(
        initialItems: List<CompanionNotificationItem>,
        dismissHandler: (String) -> Unit,
    ) {
        activeServiceDismissCallback = dismissHandler
        _listenerConnected.value = true
        _notifications.value = initialItems.sortedByDescending { it.postTimeMs }
    }

    fun onNotificationPosted(item: CompanionNotificationItem) {
        val current = _notifications.value.filterNot { it.key == item.key }
        _notifications.value = (listOf(item) + current).sortedByDescending { it.postTimeMs }.take(80)
    }

    fun onNotificationRemoved(key: String) {
        _notifications.value = _notifications.value.filterNot { it.key == key }
    }

    fun onListenerDisconnected() {
        _listenerConnected.value = false
        _lastDisconnectEpochMs.value = System.currentTimeMillis()
        activeServiceDismissCallback = null
        // Clear volatile notification cache immediately when access is revoked or listener detaches
        _notifications.value = emptyList()
    }

    fun dismissNotification(key: String): Boolean {
        val handler = activeServiceDismissCallback ?: return false
        return runCatching {
            handler(key)
            true
        }.getOrDefault(false)
    }

    companion object {
        fun filterAndRedact(
            items: List<CompanionNotificationItem>,
            blockedPackages: Set<String>,
            redactSensitiveText: Boolean,
        ): List<CompanionNotificationItem> {
            return items
                .filterNot { it.packageName in blockedPackages }
                .map { item ->
                    if (redactSensitiveText) {
                        item.copy(text = "Notification content hidden (privacy redaction active)")
                    } else {
                        item
                    }
                }
        }
    }
}
