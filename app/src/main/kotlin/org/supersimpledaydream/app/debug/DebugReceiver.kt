package org.supersimpledaydream.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.supersimpledaydream.app.input.NativeDaydream

/**
 * Debug-only packet injector used to test the runtime input chain over adb.
 *
 * adb shell am broadcast -a org.supersimpledaydream.app.DEBUG_PUSH \
 *   -n org.supersimpledaydream.app/.debug.DebugReceiver --es packet <40 hex chars>
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val hex = intent.getStringExtra(EXTRA_PACKET) ?: return
        val bytes = runCatching {
            hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        }.getOrNull() ?: return
        NativeDaydream.push(bytes)
    }

    companion object {
        const val ACTION = "org.supersimpledaydream.app.DEBUG_PUSH"
        const val EXTRA_PACKET = "packet"
    }
}
