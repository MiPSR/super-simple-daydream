package org.supersimpledaydream.app.input

import org.supersimpledaydream.core.input.ControllerProfile
import org.supersimpledaydream.core.input.DeviceSlot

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
    private external fun nativeSetRuntimeHand(hand: Int)
    private external fun nativeRecenter()
    private external fun nativeSetUserHeight(meters: Float)
    private external fun nativeSetControllerHeight(meters: Float)
    private external fun nativeSetControllerProfile(profile: Int)
    private external fun nativeSetControllerForward(meters: Float)
    private external fun nativeSetControllerSide(meters: Float)
    private external fun nativeSetDebugLogs(enabled: Boolean)

    fun push(packet: ByteArray) {
        if (!ensureLoaded()) return
        runCatching { nativePushPacket(packet) }
    }

    fun setIpd(ipdMeters: Float) {
        if (!ensureLoaded()) return
        runCatching { nativeSetRuntimeIpd(ipdMeters) }
    }

    fun setHand(slot: DeviceSlot) {
        if (!ensureLoaded()) return
        runCatching { nativeSetRuntimeHand(if (slot == DeviceSlot.LEFT) 0 else 1) }
    }

    fun recenter() {
        if (!ensureLoaded()) return
        runCatching { nativeRecenter() }
    }

    fun setUserHeight(heightCm: Float) {
        if (!ensureLoaded()) return
        runCatching { nativeSetUserHeight(heightCm / 100f) }
    }

    fun setControllerHeight(offsetCm: Float) {
        if (!ensureLoaded()) return
        runCatching { nativeSetControllerHeight(offsetCm / 100f) }
    }

    /**
     * Decides which interaction profile apps bind first. Must be set before
     * the runtime probes the controller.
     */
    fun setControllerProfile(profile: ControllerProfile) {
        if (!ensureLoaded()) return
        runCatching { nativeSetControllerProfile(profile.ordinal) }
    }

    /** 3DOF fallback hand position, applied live. */
    fun setControllerOffsets(forwardCm: Float, sideCm: Float) {
        if (!ensureLoaded()) return
        runCatching {
            nativeSetControllerForward(forwardCm / 100f)
            nativeSetControllerSide(sideCm / 100f)
        }
    }

    /** Turns the runtime's SSD debug logging on or off, live. */
    fun setDebugLogs(enabled: Boolean) {
        if (!ensureLoaded()) return
        runCatching { nativeSetDebugLogs(enabled) }
    }

    /**
     * Asks our own compositor to dump the next composed frame. The raw
     * RGBA image lands in the app's files dir; poll [pollScreenshot]
     * for the result.
     */
    fun requestScreenshot() {
        if (!ensureLoaded()) return
        runCatching { nativeRequestScreenshot() }
    }

    /** Returns "WxH" once the dump is ready, or null. */
    fun pollScreenshot(): String? {
        if (!ensureLoaded()) return null
        return runCatching { nativePollScreenshot() }.getOrNull()
    }

    private external fun nativeRequestScreenshot()
    private external fun nativePollScreenshot(): String?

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
