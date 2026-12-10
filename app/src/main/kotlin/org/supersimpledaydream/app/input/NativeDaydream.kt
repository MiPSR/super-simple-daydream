package org.supersimpledaydream.app.input

/**
 * Feeds raw Daydream pose packets into Monado's virtual BLE backend.
 *
 * The runtime service and this app share one process, so loading
 * libmonado-service.so here gives us the same packet queue the Daydream
 * driver reads from. Silently does nothing when the runtime is unavailable.
 */
object NativeDaydream {
    private var loaded = false
    private external fun nativePushPacket(packet: ByteArray)

    fun push(packet: ByteArray) {
        if (!loaded) {
            loaded = runCatching {
                System.loadLibrary("monado-service")
                true
            }.getOrDefault(false)
        }
        if (!loaded) return
        runCatching { nativePushPacket(packet) }
    }
}
