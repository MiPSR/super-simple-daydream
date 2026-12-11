package org.supersimpledaydream.core.input

import kotlin.math.abs

private fun assertClose(expected: Float, actual: Float, message: String, tolerance: Float = 1e-4f) {
    if (abs(expected - actual) > tolerance) {
        throw AssertionError("$message: expected $expected, got $actual")
    }
}

private fun assertTrue(condition: Boolean, message: String) {
    if (!condition) throw AssertionError(message)
}

fun runControllerSessionTests() {
    mergesTwoDaydreamControllers()
    mergesGamepadAndDaydream()
    ignoresSlotWithoutProfile()
    profileCanBeReplaced()
    println("  session: 4 tests passed")
}

private fun mergesTwoDaydreamControllers() {
    val session = ControllerSession(
        mapOf(
            DeviceSlot.LEFT to DefaultProfiles.dualDaydream,
            DeviceSlot.RIGHT to DefaultProfiles.dualDaydream,
        ),
    )
    session.update(
        DeviceSlot.LEFT,
        mapOf(PhysicalInput.Button(DeviceSlot.LEFT, ButtonControl.TOUCHPAD_CLICK) to 1f),
    )
    session.update(
        DeviceSlot.RIGHT,
        mapOf(PhysicalInput.Button(DeviceSlot.RIGHT, ButtonControl.TOUCHPAD_CLICK) to 1f),
    )

    val actions = session.actions()
    assertClose(1f, actions.getValue(VirtualAction.LEFT_TRIGGER), "left trigger")
    assertClose(1f, actions.getValue(VirtualAction.RIGHT_TRIGGER), "right trigger")
}

private fun mergesGamepadAndDaydream() {
    val session = ControllerSession(
        mapOf(
            DeviceSlot.RIGHT to DefaultProfiles.singleDaydreamRight,
            DeviceSlot.GAMEPAD to DefaultProfiles.xbox,
        ),
    )
    session.update(
        DeviceSlot.RIGHT,
        mapOf(PhysicalInput.Button(DeviceSlot.RIGHT, ButtonControl.VOLUME_DOWN) to 1f),
    )
    session.update(
        DeviceSlot.GAMEPAD,
        mapOf(PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.A) to 1f),
    )

    val actions = session.actions()
    assertClose(1f, actions.getValue(VirtualAction.RIGHT_GRIP), "daydream grip")
    assertClose(1f, actions.getValue(VirtualAction.GAMEPAD_A), "gamepad A")
}

private fun ignoresSlotWithoutProfile() {
    val session = ControllerSession(mapOf(DeviceSlot.RIGHT to DefaultProfiles.singleDaydreamRight))
    session.update(
        DeviceSlot.GAMEPAD,
        mapOf(PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.A) to 1f),
    )
    assertTrue(session.actions().isEmpty(), "no profile means no output")
}

private fun profileCanBeReplaced() {
    val session = ControllerSession(mapOf(DeviceSlot.RIGHT to DefaultProfiles.singleDaydreamRight))
    session.setProfile(DeviceSlot.RIGHT, DefaultProfiles.dualDaydream)
    session.update(
        DeviceSlot.RIGHT,
        mapOf(PhysicalInput.Button(DeviceSlot.RIGHT, ButtonControl.VOLUME_DOWN) to 1f),
    )
    val actions = session.actions()
    assertClose(1f, actions.getValue(VirtualAction.RIGHT_GRIP), "new profile is used")
}
