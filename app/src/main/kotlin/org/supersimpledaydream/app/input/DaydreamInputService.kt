package org.supersimpledaydream.app.input

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import org.supersimpledaydream.app.input.DaydreamControllerManager.ControllerState
import org.supersimpledaydream.app.overlay.OverlayController
import org.supersimpledaydream.app.settings.SettingsRepository
import org.supersimpledaydream.app.shell.VrShellActivity
import org.supersimpledaydream.core.daydream.DaydreamPacket
import org.supersimpledaydream.core.input.DeviceSlot
import java.io.File
import java.nio.ByteBuffer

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
            ACTION_OVERLAY_TOGGLE -> toggleOverlayVisibility()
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
        if (overlay == null) {
            runCatching {
                overlay = OverlayController(this).also { it.start() }
                dockVisible = false
            }.onFailure { Log.w(TAG, "Cannot start the dock overlay", it) }
        }
    }

    private fun stopOverlay() {
        overlay?.stop()
        overlay = null
        dockVisible = false
    }

    private fun toggleOverlayVisibility() {
        overlay?.let {
            dockVisible = !dockVisible
            it.setVisible(dockVisible)
            Log.i(TAG, "Dock overlay ${if (dockVisible) "shown" else "hidden"}")
        }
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
            takeScreenshot()
        }
        if (lastVolumeUpStable >= DEBOUNCE_PACKETS && !volumeUp) {
            screenshotComboConsumed = false
        }
    }

    /**
     * Home + volume up: our own compositor dumps the composed frame and
     * we turn it into a PNG in the gallery.
     */
    private fun takeScreenshot() {
        NativeDaydream.requestScreenshot()
        mainHandler.removeCallbacks(screenshotPollRunnable)
        mainHandler.postDelayed(screenshotPollRunnable, SCREENSHOT_POLL_MILLIS)
    }

    private val screenshotPollRunnable = object : Runnable {
        private var attempts = 0

        override fun run() {
            val result = NativeDaydream.pollScreenshot()
            if (result == null) {
                if (++attempts >= SCREENSHOT_POLL_ATTEMPTS) {
                    toast("Screenshot failed")
                } else {
                    mainHandler.postDelayed(this, SCREENSHOT_POLL_MILLIS)
                }
                return
            }
            attempts = 0
            val (width, height) = result.split("x").mapNotNull { it.toIntOrNull() }
            if (width <= 0 || height <= 0) {
                toast("Screenshot failed")
                return
            }
            val raw = File(filesDir, SCREENSHOT_FILE)
            val saved = runCatching { saveScreenshotPng(raw, width, height) }.getOrNull()
            if (saved == null) {
                toast("Screenshot failed")
                return
            }
            toast("Screenshot: $saved")
        }
    }

    private fun saveScreenshotPng(raw: File, width: Int, height: Int): String? {
        val bytes = raw.readBytes()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
        val name = "daydream_${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SuperSimpleDaydream")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        contentResolver.openOutputStream(uri)?.use { stream ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) return null
        } ?: return null
        bitmap.recycle()
        return name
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
        const val ACTION_OVERLAY_TOGGLE = "org.supersimpledaydream.app.action.OVERLAY_TOGGLE"
        const val EXTRA_ADDRESS = "org.supersimpledaydream.app.extra.ADDRESS"
        const val EXTRA_HAND = "org.supersimpledaydream.app.extra.HAND"

        private const val TAG = "DaydreamInput"
        private const val CHANNEL_ID = "daydream_input"
        private const val NOTIFICATION_ID = 1

        /** Long press duration before the recenter fires. */
        private const val HOLD_TO_RECENTER_MILLIS = 1200L

        /** Consecutive packets that must agree before a button edge counts. */
        private const val DEBOUNCE_PACKETS = 3

        /** Compositor screenshot polling. */
        private const val SCREENSHOT_FILE = "ssd_screenshot.rgba"
        private const val SCREENSHOT_POLL_MILLIS = 150L
        private const val SCREENSHOT_POLL_ATTEMPTS = 20
    }
}
