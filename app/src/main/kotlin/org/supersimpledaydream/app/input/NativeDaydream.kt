package org.supersimpledaydream.app.input

/**
 * Feeds Daydream data into Monado's runtime.
 *
 * The runtime service and this app share one process, so loading
 * libmonado-service.so here gives us the same state the runtime drivers read.
 * Silently does nothing when the runtime is unavailable.
 */
object NativeDaydream {
    private var loaded = false
    private external fun nativePushPacket(packet: ByteArray)
    private external fun nativeSetRuntimeIpd(ipdMeters: Float)

    fun push(packet: ByteArray) {
        if (!ensureLoaded()) return
        runCatching { nativePushPacket(packet) }
    }

    fun setIpd(ipdMeters: Float) {
        if (!ensureLoaded()) return
        runCatching { nativeSetRuntimeIpd(ipdMeters) }
    }

    private fun ensureLoaded(): Boolean {
        if (!loaded) {
            loaded = runCatching {
                System.loadLibrary("monado-service")
                true
            }.getOrDefault(false)
        }
        return loaded
    }
}
