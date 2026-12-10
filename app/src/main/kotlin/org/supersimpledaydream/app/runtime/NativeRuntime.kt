package org.supersimpledaydream.app.runtime

/**
 * Entry point to the native runtime. For now this only proves the NDK bridge;
 * the Monado-based runtime will live behind it.
 */
object NativeRuntime {
    init {
        System.loadLibrary("ssd_runtime")
    }

    private external fun nativeVersion(): String

    val version: String get() = nativeVersion()
}
