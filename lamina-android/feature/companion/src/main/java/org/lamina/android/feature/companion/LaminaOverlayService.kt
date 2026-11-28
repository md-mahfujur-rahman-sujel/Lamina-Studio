package org.lamina.android.feature.companion

import android.app.KeyguardManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Optional floating Control Center edge handle & expandable panel (Phase 3).
 * Security rules:
 * 1. Verifies Settings.canDrawOverlays before attaching any window.
 * 2. Listens for ACTION_SCREEN_OFF / ACTION_USER_PRESENT & KeyguardManager.isKeyguardLocked
 *    so the overlay hides immediately on lock screen and never covers secure auth / PIN / biometric prompts.
 * 3. Provides immediate disable control inside the floating panel.
 */
class LaminaOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var handleView: View? = null
    private var panelView: View? = null
    private var keyguardManager: KeyguardManager? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    collapsePanel()
                    handleView?.visibility = View.GONE
                }
                Intent.ACTION_USER_PRESENT -> {
                    if (Settings.canDrawOverlays(this@LaminaOverlayService) &&
                        keyguardManager?.isKeyguardLocked != true
                    ) {
                        handleView?.visibility = View.VISIBLE
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(screenReceiver, filter)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (keyguardManager?.isKeyguardLocked == true) {
            collapsePanel()
            return START_NOT_STICKY
        }
        attachHandleIfNeeded()
        return START_NOT_STICKY
    }

    private fun attachHandleIfNeeded() {
        if (handleView != null || windowManager == null) return
        val wm = windowManager ?: return
        val params = WindowManager.LayoutParams(
            dp(26),
            dp(86),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = dp(2)
        }

        val pill = View(this).apply {
            contentDescription = "Open Lamina Floating Control Center"
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.argb(196, 15, 23, 42))
                setStroke(dp(1), Color.argb(110, 255, 255, 255))
            }
            setOnClickListener {
                if (keyguardManager?.isKeyguardLocked == true) {
                    collapsePanel()
                } else {
                    togglePanel()
                }
            }
        }
        runCatching {
            wm.addView(pill, params)
            handleView = pill
        }
    }

    private fun togglePanel() {
        if (panelView != null) {
            collapsePanel()
            return
        }
        if (!Settings.canDrawOverlays(this) || keyguardManager?.isKeyguardLocked == true) return
        val wm = windowManager ?: return
        val ep = EntryPointAccessors.fromApplication(applicationContext, CompanionServiceEntryPoint::class.java)
        val bridge = ep.systemControlBridge()
        val snapshot = bridge.captureSnapshot()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(Color.argb(238, 15, 23, 42))
                setStroke(dp(1), Color.argb(90, 255, 255, 255))
            }
        }

        val header = TextView(this).apply {
            text = "Lamina Control Center Overlay"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        }
        val notice = TextView(this).apply {
            text = "Companion panel · Protected Android security windows stay untouched."
            setTextColor(Color.argb(190, 203, 213, 225))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(0, dp(4), 0, dp(12))
        }
        container.addView(header)
        container.addView(notice)

        fun addActionButton(label: String, onClick: () -> Unit) {
            val btn = Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener { onClick() }
            }
            container.addView(btn)
        }

        if (snapshot.torchSupported) {
            addActionButton(if (snapshot.torchEnabled) "Flashlight: ON (Tap to turn off)" else "Flashlight: OFF (Tap to turn on)") {
                bridge.toggleFlashlight()
                collapsePanel()
            }
        }
        addActionButton("Open Wi-Fi Panel") {
            collapsePanel()
            bridge.openWifiShortcut()
        }
        addActionButton("Open Full Lamina Control Center") {
            collapsePanel()
            val intent = Intent().apply {
                component = ComponentName(packageName, "org.lamina.android.MainActivity")
                putExtra(EXTRA_LAMINA_ROUTE, "control_center")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            runCatching { startActivity(intent) }
        }
        addActionButton("Disable Floating Overlay Immediately") {
            scope.launch {
                ep.preferencesDataStore().updateCompanionPreferences { it.copy(overlayEnabled = false) }
            }
            stopSelf()
        }
        addActionButton("Collapse") {
            collapsePanel()
        }

        val panelParams = WindowManager.LayoutParams(
            dp(300),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
        }
        container.setOnClickListener { collapsePanel() }

        runCatching {
            wm.addView(container, panelParams)
            panelView = container
        }
    }

    private fun collapsePanel() {
        panelView?.let { v ->
            runCatching { windowManager?.removeViewImmediate(v) }
        }
        panelView = null
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(screenReceiver) }
        collapsePanel()
        handleView?.let { v ->
            runCatching { windowManager?.removeViewImmediate(v) }
        }
        handleView = null
        scope.cancel()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        collapsePanel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun syncServiceState(context: Context, enabled: Boolean) {
            val serviceIntent = Intent(context, LaminaOverlayService::class.java)
            if (enabled && Settings.canDrawOverlays(context)) {
                runCatching { context.startService(serviceIntent) }
            } else {
                runCatching { context.stopService(serviceIntent) }
            }
        }
    }
}
