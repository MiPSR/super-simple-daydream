package org.supersimpledaydream.core.daydream

import org.supersimpledaydream.core.input.AxisControl
import org.supersimpledaydream.core.input.ButtonControl
import org.supersimpledaydream.core.input.DeviceSlot
import org.supersimpledaydream.core.input.PhysicalInput
import org.supersimpledaydream.core.math.Quat
import org.supersimpledaydream.core.math.Vec3
import kotlin.math.abs

private fun assertClose(expected: Float, actual: Float, message: String, tolerance: Float = 1e-4f) {
    if (abs(expected - actual) > tolerance) {
        throw AssertionError("$message: expected $expected, got $actual")
    }
}

private fun packet(
    touchpad: DaydreamPacket.Touchpad?,
    buttons: DaydreamButtons = DaydreamButtons(),
) = DaydreamPacket(
    timestampMillis = 0,
    payloadIndex = 0,
    orientation = Quat.IDENTITY,
    accelerationG = Vec3.ZERO,
    angularVelocityDegPerSecond = Vec3.ZERO,
    touchpad = touchpad,
    buttons = buttons,
    warnings = Xkf3Warnings(),
)

fun runDaydreamInputAdapterTests() {
    touchpadIsCenteredAndNormalized()
    touchpadCorners()
    buttonsBecomeOnes()
    noTouchIsZero()
    println("  adapter: 4 tests passed")
}

private fun touchpadIsCenteredAndNormalized() {
    val out = DaydreamInputAdapter.snapshot(
        packet(DaydreamPacket.Touchpad(128, 128)),
        DeviceSlot.RIGHT,
    )
    assertClose(
        128f / 255f * 2f - 1f,
        out.getValue(PhysicalInput.Axis(DeviceSlot.RIGHT, AxisControl.TOUCHPAD_X)),
        "center x",
    )
    assertClose(
        128f / 255f * 2f - 1f,
        out.getValue(PhysicalInput.Axis(DeviceSlot.RIGHT, AxisControl.TOUCHPAD_Y)),
        "center y",
    )
}

private fun touchpadCorners() {
    val out = DaydreamInputAdapter.snapshot(
        packet(DaydreamPacket.Touchpad(255, 0)),
        DeviceSlot.LEFT,
    )
    assertClose(
        1f,
        out.getValue(PhysicalInput.Axis(DeviceSlot.LEFT, AxisControl.TOUCHPAD_X)),
        "right edge",
    )
    assertClose(
        -1f,
        out.getValue(PhysicalInput.Axis(DeviceSlot.LEFT, AxisControl.TOUCHPAD_Y)),
        "top edge",
    )
}

private fun buttonsBecomeOnes() {
    val out = DaydreamInputAdapter.snapshot(
        packet(
            touchpad = null,
            buttons = DaydreamButtons(menu = true, home = true, touchpadClick = true),
        ),
        DeviceSlot.RIGHT,
    )
    assertClose(1f, out.getValue(PhysicalInput.Button(DeviceSlot.RIGHT, ButtonControl.APP)), "app")
    assertClose(1f, out.getValue(PhysicalInput.Button(DeviceSlot.RIGHT, ButtonControl.HOME)), "home")
    assertClose(1f, out.getValue(PhysicalInput.Button(DeviceSlot.RIGHT, ButtonControl.TOUCHPAD_CLICK)), "click")
    assertClose(0f, out.getValue(PhysicalInput.Button(DeviceSlot.RIGHT, ButtonControl.VOLUME_UP)), "volume up")
}

private fun noTouchIsZero() {
    val out = DaydreamInputAdapter.snapshot(packet(touchpad = null), DeviceSlot.RIGHT)
    assertClose(0f, out.getValue(PhysicalInput.Axis(DeviceSlot.RIGHT, AxisControl.TOUCHPAD_X)), "no touch x")
    assertClose(0f, out.getValue(PhysicalInput.Axis(DeviceSlot.RIGHT, AxisControl.TOUCHPAD_Y)), "no touch y")
}
