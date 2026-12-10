package org.supersimpledaydream.app.input

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import org.supersimpledaydream.app.input.DaydreamControllerManager.ControllerState
import org.supersimpledaydream.app.settings.SettingsRepository

/**
 * Keeps the Daydream BLE connections alive while other apps (WiVRn, games)
 * are in the foreground.
 */
class DaydreamInputService : Service(), DaydreamControllerManager.Listener {
    private var manager: DaydreamControllerManager? = null
    private lateinit var notificationManager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Daydream input", NotificationManager.IMPORTANCE_LOW),
        )
        startForeground(NOTIFICATION_ID, buildNotification("Starting..."))

        if (hasBluetoothPermissions()) {
            manager = DaydreamControllerManager(this, this).also { it.start() }
            NativeDaydream.setIpd(SettingsRepository(this).load().display.ipdMeters)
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
        }
        return START_STICKY
    }

    override fun onDestroy() {
        manager?.stop()
        manager = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onControllersChanged(controllers: List<ControllerState>) {
        ControllerStatusRegistry.update(controllers)
        val text = if (controllers.isEmpty()) {
            "Searching for Daydream controllers"
        } else {
            controllers.joinToString(", ") { controller ->
                val hand = controller.hand.name.lowercase()
                val status = if (controller.connected) "connected" else "pairing"
                "$hand $status"
            }
        }
        notificationManager.notify(NOTIFICATION_ID, buildNotification(text))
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
        const val EXTRA_ADDRESS = "org.supersimpledaydream.app.extra.ADDRESS"

        private const val CHANNEL_ID = "daydream_input"
        private const val NOTIFICATION_ID = 1
    }
}
