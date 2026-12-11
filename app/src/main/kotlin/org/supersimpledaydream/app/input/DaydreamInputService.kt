package org.supersimpledaydream.app.input

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import org.supersimpledaydream.app.input.DaydreamControllerManager.ControllerState
import org.supersimpledaydream.app.overlay.OverlayController
import org.supersimpledaydream.app.settings.SettingsRepository
import org.supersimpledaydream.app.shell.VrShellActivity
import org.supersimpledaydream.core.daydream.DaydreamPacket
import org.supersimpledaydream.core.input.DeviceSlot

/**
 * Keeps the Daydream BLE connections alive while other apps (WiVRn, games)
 * are in the foreground.
 */
class DaydreamInputService : Service(), DaydreamControllerManager.Listener {
    private var manager: DaydreamControllerManager? = null
    private lateinit var notificationManager: NotificationManager
    private var lastNotificationText: String? = null
    private var lastHome = false
    private var homeClicks = 0
    private var firstHomeClickAt = 0L
    private var homeDownAt = 0L
    private var homeHoldConsumed = false
    private var lastAssignedHand: DaydreamControllerManager.Hand? = null
    private var overlay: OverlayController? = null
    private var dockVisible = false

    private val holdHandler = Handler(Looper.getMainLooper())
    private val holdRunnable = object : Runnable {
        override fun run() {
            val elapsed = SystemClock.elapsedRealtime() - homeDownAt
            if (elapsed >= HOLD_TO_DOCK_MILLIS) {
                homeHoldConsumed = true
                homeClicks = 0
                if (!VrShellActivity.isForeground) {
                    // Long press while an app runs: the dock overlay
                    // toggles (and recenters when nothing is streamed).
                    if (overlay != null) {
                        dockVisible = !dockVisible
                        overlay!!.setVisible(dockVisible)
                    } else {
                        NativeDaydream.recenter()
                    }
                }
            } else {
                holdHandler.postDelayed(this, HOLD_TICK_MILLIS)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Daydream input", NotificationManager.IMPORTANCE_LOW),
        )
        startForeground(NOTIFICATION_ID, buildNotification("Starting..."))

        if (hasBluetoothPermissions()) {
            manager = DaydreamControllerManager(this, this).also { it.start() }
            val stored = SettingsRepository(this).load()
            NativeDaydream.setIpd(stored.display.ipdMeters)
            NativeDaydream.setUserHeight(stored.input.userHeightCm)
            NativeDaydream.setControllerHeight(stored.input.controllerHeightOffsetCm)
            NativeDaydream.setControllerProfile(stored.input.controllerProfile)
            NativeDaydream.setControllerOffsets(
                stored.input.controllerForwardOffsetCm,
                stored.input.controllerSideOffsetCm,
            )
        } else {
            notificationManager.notify(
                NOTIFICATION_ID,
                buildNotification("Bluetooth permission required"),
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RECENTER -> manager?.recenterAll()
            ACTION_DISCONNECT -> intent.getStringExtra(EXTRA_ADDRESS)?.let { manager?.disconnect(it) }
            ACTION_RECONNECT -> intent.getStringExtra(EXTRA_ADDRESS)?.let { manager?.reconnect(it) }
            ACTION_OVERLAY_START -> startOverlay()
            ACTION_OVERLAY_STOP -> stopOverlay()
            ACTION_ASSIGN_HAND -> {
                val address = intent.getStringExtra(EXTRA_ADDRESS)
                val handName = intent.getStringExtra(EXTRA_HAND)
                val hand = DaydreamControllerManager.Hand.entries.firstOrNull { it.name == handName }
                val slot = DeviceSlot.entries.firstOrNull { it.name == handName }
                if (address != null && hand != null && slot != null) {
                    manager?.assignHand(address, hand)
                    NativeDaydream.setHand(slot)
                }
            }
        }
        return START_STICKY
    }

    private fun startOverlay() {
        if (overlay != null) return
        runCatching {
            overlay = OverlayController(this).also { it.start() }
            dockVisible = false
        }.onFailure { Log.w(TAG, "Cannot start the dock overlay", it) }
    }

    private fun stopOverlay() {
        overlay?.stop()
        overlay = null
        dockVisible = false
    }

    override fun onDestroy() {
        stopOverlay()
        manager?.stop()
        manager = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onControllersChanged(controllers: List<ControllerState>) {
        ControllerStatusRegistry.update(controllers)

        controllers.firstOrNull { it.connected }?.let { controller ->
            if (controller.hand != lastAssignedHand) {
                lastAssignedHand = controller.hand
                NativeDaydream.setHand(
                    if (controller.hand == DaydreamControllerManager.Hand.LEFT) {
                        DeviceSlot.LEFT
                    } else {
                        DeviceSlot.RIGHT
                    },
                )
            }
        }

        controllers.firstOrNull { it.connected && it.packet != null }?.packet?.let(::handleShellShortcut)

        val text = if (controllers.isEmpty()) {
            "Searching for Daydream controllers"
        } else {
            controllers.joinToString(", ") { controller ->
                val hand = controller.hand.name.lowercase()
                val status = if (controller.connected) "connected" else "pairing"
                "$hand $status"
            }
        }
        // Packets arrive many times per second; only touch the notification
        // when the summary actually changes.
        if (text == lastNotificationText) return
        lastNotificationText = text
        notificationManager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun handleShellShortcut(packet: DaydreamPacket) {
        val home = packet.buttons.home
        if (VrShellActivity.isForeground) {
            // The shell handles home itself (click exits, hold recenters).
            holdHandler.removeCallbacks(holdRunnable)
            homeClicks = 0
            lastHome = home
            return
        }

        if (home && !lastHome) {
            homeDownAt = SystemClock.elapsedRealtime()
            homeHoldConsumed = false
            holdHandler.post(holdRunnable)

            val now = homeDownAt
            if (now - firstHomeClickAt > DOUBLE_CLICK_MILLIS) {
                homeClicks = 1
                firstHomeClickAt = now
            } else {
                homeClicks++
            }
            if (homeClicks >= 2) {
                homeClicks = 0
                openShell()
            }
        } else if (!home && lastHome) {
            holdHandler.removeCallbacks(holdRunnable)
            if (homeHoldConsumed) homeClicks = 0
        }
        lastHome = home
    }

    private fun openShell() {
        val intent = Intent(this, VrShellActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
            .onFailure { Log.w(TAG, "Cannot open the VR shell", it) }
    }

    private fun hasBluetoothPermissions(): Boolean {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        return permissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    private fun buildNotification(text: String): Notification =
        Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Super Simple Daydream")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()

    companion object {
        const val ACTION_RECENTER = "org.supersimpledaydream.app.action.RECENTER"
        const val ACTION_DISCONNECT = "org.supersimpledaydream.app.action.DISCONNECT"
        const val ACTION_RECONNECT = "org.supersimpledaydream.app.action.RECONNECT"
        const val ACTION_ASSIGN_HAND = "org.supersimpledaydream.app.action.ASSIGN_HAND"
        const val ACTION_OVERLAY_START = "org.supersimpledaydream.app.action.OVERLAY_START"
        const val ACTION_OVERLAY_STOP = "org.supersimpledaydream.app.action.OVERLAY_STOP"
        const val EXTRA_ADDRESS = "org.supersimpledaydream.app.extra.ADDRESS"
        const val EXTRA_HAND = "org.supersimpledaydream.app.extra.HAND"

        private const val TAG = "DaydreamInput"
        private const val CHANNEL_ID = "daydream_input"
        private const val NOTIFICATION_ID = 1
        private const val DOUBLE_CLICK_MILLIS = 500L
        private const val HOLD_TO_DOCK_MILLIS = 1200L
        private const val HOLD_TICK_MILLIS = 50L
    }
}
