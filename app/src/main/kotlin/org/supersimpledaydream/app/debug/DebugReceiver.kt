package org.supersimpledaydream.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.supersimpledaydream.app.input.DaydreamInputService
import org.supersimpledaydream.app.input.NativeDaydream

/**
 * Debug-only hooks used to drive the runtime input chain over adb.
 *
 * Inject a raw Daydream BLE packet (40 hex chars):
 *
 * adb shell am broadcast -a org.supersimpledaydream.app.DEBUG_PUSH \
 *   -n org.supersimpledaydream.app/.debug.DebugReceiver --es packet <40 hex chars>
 *
 * Toggle the runtime's SSD debug logging (packets, actions, spaces):
 *
 * adb shell am broadcast -a org.supersimpledaydream.app.DEBUG_LOGS \
 *   -n org.supersimpledaydream.app/.debug.DebugReceiver --ez enabled true
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_PUSH -> {
                val hex = intent.getStringExtra(EXTRA_PACKET) ?: return
                val bytes = runCatching {
                    hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                }.getOrNull() ?: return
                NativeDaydream.push(bytes)
            }
            ACTION_LOGS -> NativeDaydream.setDebugLogs(intent.getBooleanExtra(EXTRA_ENABLED, false))
            ACTION_OVERLAY -> {
                val service = Intent(context, DaydreamInputService::class.java)
                    .setAction(intent.getStringExtra(EXTRA_OVERLAY_ACTION) ?: DaydreamInputService.ACTION_OVERLAY_START)
                context.startForegroundService(service)
            }
            ACTION_SCREENSHOT -> {
                // Compositor-side only; the real combo path also saves a
                // PNG through the input service.
                NativeDaydream.requestScreenshot()
            }
        }
    }

    companion object {
        const val ACTION_PUSH = "org.supersimpledaydream.app.DEBUG_PUSH"
        const val EXTRA_PACKET = "packet"
        const val ACTION_LOGS = "org.supersimpledaydream.app.DEBUG_LOGS"
        const val EXTRA_ENABLED = "enabled"
        const val ACTION_OVERLAY = "org.supersimpledaydream.app.DEBUG_OVERLAY"
        const val EXTRA_OVERLAY_ACTION = "overlayAction"
        const val ACTION_SCREENSHOT = "org.supersimpledaydream.app.DEBUG_SCREENSHOT"
    }
}
