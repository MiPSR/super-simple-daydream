package org.supersimpledaydream.app.runtime

/**
 * Entry point to the native runtime. For now this carries display/tracking
 * settings into the runtime; the Monado-based compositor will consume them.
 */
object NativeRuntime {
    init {
        System.loadLibrary("ssd_runtime")
    }

    private external fun nativeVersion(): String

    private external fun nativeApplyDisplaySettings(
        horizontalUsage: Float,
        verticalUsage: Float,
        ipdMeters: Float,
        foveationEnabled: Boolean,
    )

    private external fun nativeSetRequestedRefreshRate(rateHz: Float)

    private external fun nativeSetLockState(lockState: Int)

    private external fun nativeSettingsSummary(): String

    val version: String get() = nativeVersion()

    val settingsSummary: String get() = nativeSettingsSummary()

    fun applyDisplaySettings(
        horizontalUsage: Float,
        verticalUsage: Float,
        ipdMeters: Float,
        foveationEnabled: Boolean,
    ) = nativeApplyDisplaySettings(horizontalUsage, verticalUsage, ipdMeters, foveationEnabled)

    /** 0 means "no request, use the display's current rate". */
    fun setRequestedRefreshRate(rateHz: Float) = nativeSetRequestedRefreshRate(rateHz)

    fun setLockState(lockState: Int) = nativeSetLockState(lockState)
}
