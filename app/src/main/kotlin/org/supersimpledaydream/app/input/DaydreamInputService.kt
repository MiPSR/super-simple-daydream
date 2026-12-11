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
import android.widget.Toast
import org.supersimpledaydream.app.input.DaydreamControllerManager.ControllerState
import org.supersimpledaydream.app.overlay.OverlayController
import org.supersimpledaydream.app.screenshot.ScreenshotBridge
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
    private var lastHomeStable = 0
    private var homeDown = false
    private var homeHoldConsumed = false
    private var lastVolumeUp = false
    private var lastVolumeUpStable = 0
    private var screenshotComboConsumed = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastAssignedHand: DaydreamControllerManager.Hand? = null
    private var overlay: OverlayController? = null
    private var dockVisible = false

    private val holdHandler = Handler(Looper.getMainLooper())
    private val holdRunnable = object : Runnable {
        override fun run() {
            // The hold fired while the button is still down: recenter.
            // The click path is consumed so releasing does not toggle
            // the dock afterwards.
            if (homeDown && !homeHoldConsumed) {
                homeHoldConsumed = true
                if (dockVisible) {
                    dockVisible = false
                    overlay?.setVisible(false)
                }
                NativeDaydream.recenter()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Daydream input", NotificationManager.IMPORTANCE_LOW),
        )
        startForeground(NOTIFICATION_ID, buildNotification("Starting..."), startForegroundTypes())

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
            ACTION_ENABLE_SCREENSHOTS -> {
                val consent = intent.consentExtra()
                if (consent != null) enableScreenshots(consent)
            }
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

    private fun enableScreenshots(consent: Intent) {
        runCatching {
            // Android 14+ requires the mediaProjection foreground type to
            // be active before the projection can be created.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    buildNotification(lastNotificationText ?: "Starting..."),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
                )
            }
            ScreenshotBridge.enable(this, consent)
        }.onFailure { Log.w(TAG, "Cannot enable screenshots", it) }
    }

    /**
     * The service lists mediaProjection in its manifest for the
     * screenshot pipeline, but that type may only be active once the
     * consent is in hand; start with the connected device type alone.
     */
    private fun startForegroundTypes(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else {
            0
        }

    @Suppress("DEPRECATION")
    private fun Intent.consentExtra(): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(EXTRA_CONSENT, Intent::class.java)
        } else {
            getParcelableExtra(EXTRA_CONSENT)
        }

    override fun onDestroy() {
        stopOverlay()
        ScreenshotBridge.shutdown()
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
        if (VrShellActivity.isForeground) {
            // The shell handles home itself (click exits, hold recenters).
            holdHandler.removeCallbacks(holdRunnable)
            homeDown = false
            lastHome = packet.buttons.home
            lastHomeStable = DEBOUNCE_PACKETS
            return
        }

        // Debounce: BLE dropouts make single presses flap, so an edge is
        // only trusted after a few consecutive packets agree.
        val home = packet.buttons.home
        if (home == lastHome) {
            lastHomeStable++
        } else {
            lastHome = home
            lastHomeStable = 1
        }
        if (lastHomeStable < DEBOUNCE_PACKETS) return

        if (home && !homeDown) {
            homeDown = true
            homeHoldConsumed = false
            holdHandler.postDelayed(holdRunnable, HOLD_TO_RECENTER_MILLIS)
        } else if (!home && homeDown) {
            homeDown = false
            holdHandler.removeCallbacks(holdRunnable)
            if (!homeHoldConsumed) {
                // A short click toggles the dock overlay over the app.
                if (overlay != null) {
                    dockVisible = !dockVisible
                    overlay!!.setVisible(dockVisible)
                }
            }
        }

        // Home + volume up = screenshot. The volume up edge is debounced
        // the same way; while home is held it consumes the hold. The
        // combo fires once per volume up press.
        val volumeUp = packet.buttons.volumeUp
        if (volumeUp == lastVolumeUp) {
            lastVolumeUpStable++
        } else {
            lastVolumeUp = volumeUp
            lastVolumeUpStable = 1
        }
        if (lastVolumeUpStable >= DEBOUNCE_PACKETS && volumeUp && homeDown && !screenshotComboConsumed) {
            screenshotComboConsumed = true
            homeHoldConsumed = true
            holdHandler.removeCallbacks(holdRunnable)
            if (!ScreenshotBridge.isReady()) {
                mainHandler.post { toast("Enable screenshots in the app settings first") }
            } else {
                ScreenshotBridge.captureAsync(this) { path ->
                    mainHandler.post { toast(if (path != null) "Screenshot: $path" else "Screenshot failed") }
                }
            }
        }
        if (lastVolumeUpStable >= DEBOUNCE_PACKETS && !volumeUp) {
            screenshotComboConsumed = false
        }
    }

    private fun toast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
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
        const val ACTION_ENABLE_SCREENSHOTS = "org.supersimpledaydream.app.action.ENABLE_SCREENSHOTS"
        const val EXTRA_CONSENT = "consent"
        const val EXTRA_ADDRESS = "org.supersimpledaydream.app.extra.ADDRESS"
        const val EXTRA_HAND = "org.supersimpledaydream.app.extra.HAND"

        private const val TAG = "DaydreamInput"
        private const val CHANNEL_ID = "daydream_input"
        private const val NOTIFICATION_ID = 1

        /** Long press duration before the recenter fires. */
        private const val HOLD_TO_RECENTER_MILLIS = 1200L

        /** Consecutive packets that must agree before a button edge counts. */
        private const val DEBOUNCE_PACKETS = 3
    }
}
