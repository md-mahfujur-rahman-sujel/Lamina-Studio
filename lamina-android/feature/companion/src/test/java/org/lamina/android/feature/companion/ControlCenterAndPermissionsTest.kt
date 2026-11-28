package org.lamina.android.feature.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.lamina.android.core.model.CompanionNotificationItem
import org.lamina.android.core.model.RootEnvironmentType

class ControlCenterAndPermissionsTest {

    @Test
    fun `notification store filters blocked packages, redacts text, and clears cache on listener revocation`() {
        val store = NotificationCompanionStore()
        var dismissedKey: String? = null

        val msg1 = CompanionNotificationItem(
            key = "0|com.whatsapp|1|null|1000",
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            title = "Alex",
            text = "Verification code: 994120",
            postTimeMs = 2000L,
            isOngoing = false,
            isClearable = true,
            category = "msg",
        )
        val msg2 = CompanionNotificationItem(
            key = "0|com.bank.app|2|null|1001",
            packageName = "com.bank.app",
            appName = "Bank",
            title = "Statement Ready",
            text = "Balance updated",
            postTimeMs = 1000L,
            isOngoing = false,
            isClearable = true,
            category = "email",
        )

        store.attachListener(listOf(msg2)) { key -> dismissedKey = key }
        assertTrue(store.listenerConnected.value)

        store.onNotificationPosted(msg1)
        assertEquals(2, store.notifications.value.size)

        // Package filter + privacy redaction check
        val filteredRedacted = NotificationCompanionStore.filterAndRedact(
            items = store.notifications.value,
            blockedPackages = setOf("com.bank.app"),
            redactSensitiveText = true,
        )
        assertEquals(1, filteredRedacted.size)
        assertEquals("com.whatsapp", filteredRedacted.first().packageName)
        assertFalse(filteredRedacted.first().text.contains("994120"))

        assertTrue(store.dismissNotification(msg1.key))
        assertEquals(msg1.key, dismissedKey)

        // Revocation / disconnect wipes in-memory cache immediately
        store.onListenerDisconnected()
        assertFalse(store.listenerConnected.value)
        assertTrue(store.notifications.value.isEmpty())
        assertFalse(store.dismissNotification(msg1.key))
    }

    @Test
    fun `permissions dashboard honestly classifies granted vs opt-in vs blocked root policy`() {
        val items = PermissionsDashboardEvaluator.buildDashboardItems(
            PermissionsDashboardEvaluator.LivePermissionSignals(
                canDrawOverlays = false,
                notificationListenerGranted = true,
                discoveredWidgetProviders = 14,
                boundWidgetCount = 3,
                canWriteSystemSettings = false,
                hasDndPolicyAccess = true,
                enabledTileCount = 5,
                totalTileCount = 5,
                rootEnvironment = RootEnvironmentType.MAGISK,
            ),
        )

        assertEquals(6, items.size)
        val overlay = items.first { it.id == "perm-overlay" }
        assertFalse(overlay.isGranted)

        val notif = items.first { it.id == "perm-notifications" }
        assertTrue(notif.isGranted)

        val widgets = items.first { it.id == "perm-widgets" }
        assertTrue(widgets.statusLabel.contains("3 bound"))

        val root = items.first { it.id == "perm-root-readonly" }
        assertFalse(root.isGranted)
        assertTrue(root.statusLabel.contains("authorization required", ignoreCase = true))
    }
}
