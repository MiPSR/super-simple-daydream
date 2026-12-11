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

fun runInputMapperTests() {
    touchpadAxesRespectDeadzoneAndInversion()
    touchpadClickBecomesTrigger()
    axisToButtonUsesThreshold()
    multipleSourcesToButtonStayOne()
    axesSumAndClamp()
    unmappedSourceIsIgnored()
    defaultProfilesAreComplete()
    println("  input:   7 tests passed")
}

private fun touchpadAxesRespectDeadzoneAndInversion() {
    val mapper = InputMapper(
        MappingProfile(
            name = "test",
            bindings = mapOf(
                PhysicalInput.Axis(DeviceSlot.RIGHT, AxisControl.TOUCHPAD_X) to
                    Binding(VirtualAction.RIGHT_STICK_X, deadzone = 0.2f),
                PhysicalInput.Axis(DeviceSlot.RIGHT, AxisControl.TOUCHPAD_Y) to
                    Binding(VirtualAction.RIGHT_STICK_Y, invert = true, deadzone = 0.2f),
            ),
        ),
    )

    val out = mapper.map(
        mapOf(
            PhysicalInput.Axis(DeviceSlot.RIGHT, AxisControl.TOUCHPAD_X) to 0.6f,
            PhysicalInput.Axis(DeviceSlot.RIGHT, AxisControl.TOUCHPAD_Y) to 0.6f,
        ),
    )
    assertClose(0.5f, out.getValue(VirtualAction.RIGHT_STICK_X), "x rescaled after deadzone")
    assertClose(-0.5f, out.getValue(VirtualAction.RIGHT_STICK_Y), "y inverted and rescaled")

    val insideDeadzone = mapper.map(
        mapOf(
            PhysicalInput.Axis(DeviceSlot.RIGHT, AxisControl.TOUCHPAD_X) to 0.1f,
        ),
    )
    assertClose(
        0f,
        insideDeadzone.getValue(VirtualAction.RIGHT_STICK_X),
        "deadzone output is zero",
    )
}

private fun touchpadClickBecomesTrigger() {
    val mapper = InputMapper(DefaultProfiles.singleDaydreamRight)
    val out = mapper.map(
        mapOf(PhysicalInput.Button(DeviceSlot.RIGHT, ButtonControl.TOUCHPAD_CLICK) to 1f),
    )
    assertClose(1f, out.getValue(VirtualAction.RIGHT_TRIGGER), "touchpad click is trigger")
}

private fun axisToButtonUsesThreshold() {
    val mapper = InputMapper(
        MappingProfile(
            name = "test",
            bindings = mapOf(
                PhysicalInput.Axis(DeviceSlot.GAMEPAD, AxisControl.TRIGGER) to Binding(VirtualAction.GAMEPAD_A),
            ),
        ),
    )
    val below = mapper.map(mapOf(PhysicalInput.Axis(DeviceSlot.GAMEPAD, AxisControl.TRIGGER) to 0.49f))
    val atThreshold = mapper.map(mapOf(PhysicalInput.Axis(DeviceSlot.GAMEPAD, AxisControl.TRIGGER) to 0.5f))
    assertClose(0f, below.getValue(VirtualAction.GAMEPAD_A), "below threshold")
    assertClose(1f, atThreshold.getValue(VirtualAction.GAMEPAD_A), "at threshold")
}

private fun multipleSourcesToButtonStayOne() {
    val mapper = InputMapper(
        MappingProfile(
            name = "test",
            bindings = mapOf(
                PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.A) to Binding(VirtualAction.RIGHT_A),
                PhysicalInput.Button(DeviceSlot.RIGHT, ButtonControl.TOUCHPAD_CLICK) to Binding(VirtualAction.RIGHT_A),
            ),
        ),
    )
    val out = mapper.map(
        mapOf(
            PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.A) to 1f,
            PhysicalInput.Button(DeviceSlot.RIGHT, ButtonControl.TOUCHPAD_CLICK) to 1f,
        ),
    )
    assertClose(1f, out.getValue(VirtualAction.RIGHT_A), "buttons OR together")
}

private fun axesSumAndClamp() {
    val mapper = InputMapper(
        MappingProfile(
            name = "test",
            bindings = mapOf(
                PhysicalInput.Axis(DeviceSlot.LEFT, AxisControl.TOUCHPAD_X) to Binding(VirtualAction.RIGHT_STICK_X),
                PhysicalInput.Axis(DeviceSlot.RIGHT, AxisControl.TOUCHPAD_X) to Binding(VirtualAction.RIGHT_STICK_X),
            ),
        ),
    )
    val out = mapper.map(
        mapOf(
            PhysicalInput.Axis(DeviceSlot.LEFT, AxisControl.TOUCHPAD_X) to 0.7f,
            PhysicalInput.Axis(DeviceSlot.RIGHT, AxisControl.TOUCHPAD_X) to 0.7f,
        ),
    )
    assertClose(1f, out.getValue(VirtualAction.RIGHT_STICK_X), "axes sum and clamp")
}

private fun unmappedSourceIsIgnored() {
    val mapper = InputMapper(DefaultProfiles.singleDaydreamRight)
    val out = mapper.map(
        mapOf(PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.A) to 1f),
    )
    assertTrue(out.isEmpty(), "unmapped device produces nothing")
}

private fun defaultProfilesAreComplete() {
    val single = DefaultProfiles.singleDaydreamRight.bindings
    assertTrue(
        single[PhysicalInput.Button(DeviceSlot.RIGHT, ButtonControl.TOUCHPAD_CLICK)]?.target == VirtualAction.RIGHT_TRIGGER,
        "single controller click maps to trigger",
    )

    val dual = DefaultProfiles.dualDaydream.bindings
    assertTrue(dual.size == 14, "dual profile has seven bindings per hand, got ${dual.size}")
    assertTrue(
        dual[PhysicalInput.Button(DeviceSlot.LEFT, ButtonControl.VOLUME_DOWN)]?.target == VirtualAction.LEFT_GRIP,
        "left volume down maps to grip",
    )
    assertTrue(
        dual[PhysicalInput.Button(DeviceSlot.LEFT, ButtonControl.VOLUME_UP)]?.target == VirtualAction.LEFT_A,
        "left volume up maps to the left A/X button",
    )
    assertTrue(
        dual[PhysicalInput.Button(DeviceSlot.RIGHT, ButtonControl.VOLUME_UP)]?.target == VirtualAction.RIGHT_A,
        "right volume up maps to A",
    )
    assertTrue(
        dual[PhysicalInput.Button(DeviceSlot.LEFT, ButtonControl.APP)]?.target == VirtualAction.LEFT_B,
        "left circle button maps to the left B/Y button",
    )
    assertTrue(
        dual[PhysicalInput.Button(DeviceSlot.RIGHT, ButtonControl.APP)]?.target == VirtualAction.RIGHT_B,
        "right circle button maps to B",
    )

    val xbox = DefaultProfiles.xbox.bindings
    assertTrue(
        xbox[PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.A)]?.target == VirtualAction.GAMEPAD_A,
        "xbox A maps to gamepad A",
    )
}
