package org.supersimpledaydream.core.settings

import org.supersimpledaydream.core.input.ControllerProfile
import org.supersimpledaydream.core.input.DeviceSlot
import org.supersimpledaydream.core.tracking.LockState
import kotlin.math.abs

private fun assertTrue(condition: Boolean, message: String) {
    if (!condition) throw AssertionError(message)
}

private fun assertClose(expected: Float, actual: Float, message: String, tolerance: Float = 1e-5f) {
    if (abs(expected - actual) > tolerance) {
        throw AssertionError("$message: expected $expected, got $actual")
    }
}

fun runAppSettingsTests() {
    defaults()
    roundTrip()
    invalidValuesFallBack()
    unknownKeysIgnored()
    println("  settings: 4 tests passed")
}

private fun defaults() {
    val settings = AppSettings()
    assertClose(1f, settings.display.horizontalUsage, "default horizontal")
    assertTrue(settings.display.requestedRefreshRateHz == null, "no default refresh rate")
    assertTrue(settings.tracking.lockState == LockState.UNLOCKED, "default lock")
    assertTrue(
        settings.input.controllerProfile == ControllerProfile.TOUCH,
        "default controller profile is touch",
    )
    assertTrue(settings.mappings[DeviceSlot.RIGHT] == "dualDaydream", "default mapping")
}

private fun roundTrip() {
    val original = AppSettings(
        display = DisplayPreferences(
            horizontalUsage = 0.8f,
            verticalUsage = 0.9f,
            ipdMeters = 0.07f,
            requestedRefreshRateHz = 90f,
            foveationEnabled = false,
            distortionK1 = 0.2f,
            distortionK2 = 0.05f,
        ),
        tracking = TrackingPreferences(lockState = LockState.POSITION, recenterOnStart = false),
        input = InputPreferences(
            userHeightCm = 183f,
            controllerHeightOffsetCm = 12f,
            controllerForwardOffsetCm = 30f,
            controllerSideOffsetCm = 15f,
            controllerProfile = ControllerProfile.SIMPLE,
        ),
        mappings = AppSettings.DEFAULT_MAPPINGS + (DeviceSlot.RIGHT to "singleDaydreamRight"),
        hands = mapOf("AA:BB:CC:DD:EE:FF" to DeviceSlot.LEFT),
    )

    val restored = AppSettings.fromMap(original.toMap())
    assertTrue(restored == original, "round trip equality: $restored")
}

private fun invalidValuesFallBack() {
    val restored = AppSettings.fromMap(
        mapOf(
            AppSettings.KEY_HORIZONTAL_USAGE to "not a float",
            AppSettings.KEY_VERTICAL_USAGE to "42",
            AppSettings.KEY_IPD to "-3",
            AppSettings.KEY_REFRESH_RATE to "0",
            AppSettings.KEY_LOCK_STATE to "NOPE",
            AppSettings.KEY_DISTORTION_K1 to "9",
            AppSettings.KEY_USER_HEIGHT to "999",
            AppSettings.KEY_CONTROLLER_HEIGHT to "-999",
            AppSettings.KEY_CONTROLLER_FORWARD to "999",
            AppSettings.KEY_CONTROLLER_SIDE to "999",
            AppSettings.KEY_CONTROLLER_PROFILE to "NOPE",
        ),
    )
    assertClose(1f, restored.display.horizontalUsage, "invalid float keeps default")
    assertClose(1f, restored.display.verticalUsage, "usage clamped")
    assertClose(0f, restored.display.ipdMeters, "IPD clamped")
    assertClose(0.6f, restored.display.distortionK1, "distortion clamped")
    assertClose(220f, restored.input.userHeightCm, "height clamped")
    assertClose(-100f, restored.input.controllerHeightOffsetCm, "controller height clamped")
    assertClose(100f, restored.input.controllerForwardOffsetCm, "controller forward clamped")
    assertClose(60f, restored.input.controllerSideOffsetCm, "controller side clamped")
    assertTrue(restored.display.requestedRefreshRateHz == null, "zero rate is no request")
    assertTrue(restored.tracking.lockState == LockState.UNLOCKED, "unknown lock falls back")
    assertTrue(
        restored.input.controllerProfile == ControllerProfile.TOUCH,
        "unknown profile falls back",
    )
}

private fun unknownKeysIgnored() {
    val restored = AppSettings.fromMap(mapOf("something.else" to "value"))
    assertTrue(restored == AppSettings(), "unknown keys do not change settings")
}
