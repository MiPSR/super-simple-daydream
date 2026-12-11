package org.supersimpledaydream.core.input

/**
 * Starting points for the mapping UI. All of these are editable at runtime.
 *
 * Axis signs are normalized in the Android input layer; if a stick feels
 * inverted on a device, flip it in the profile.
 */
object DefaultProfiles {
    private const val STICK_DEADZONE = 0.15f

    val singleDaydreamRight: MappingProfile = MappingProfile(
        name = "One Daydream controller (right)",
        bindings = daydreamHand(
            slot = DeviceSlot.RIGHT,
            stickX = VirtualAction.RIGHT_STICK_X,
            stickY = VirtualAction.RIGHT_STICK_Y,
            trigger = VirtualAction.RIGHT_TRIGGER,
            grip = VirtualAction.RIGHT_GRIP,
            aButton = VirtualAction.RIGHT_A,
            bButton = VirtualAction.RIGHT_B,
            system = VirtualAction.RIGHT_SYSTEM,
        ),
    )

    val dualDaydream: MappingProfile = MappingProfile(
        name = "Two Daydream controllers",
        bindings = daydreamHand(
            slot = DeviceSlot.LEFT,
            stickX = VirtualAction.LEFT_STICK_X,
            stickY = VirtualAction.LEFT_STICK_Y,
            trigger = VirtualAction.LEFT_TRIGGER,
            grip = VirtualAction.LEFT_GRIP,
            aButton = VirtualAction.LEFT_A,
            bButton = VirtualAction.LEFT_B,
            system = VirtualAction.LEFT_SYSTEM,
        ) + daydreamHand(
            slot = DeviceSlot.RIGHT,
            stickX = VirtualAction.RIGHT_STICK_X,
            stickY = VirtualAction.RIGHT_STICK_Y,
            trigger = VirtualAction.RIGHT_TRIGGER,
            grip = VirtualAction.RIGHT_GRIP,
            aButton = VirtualAction.RIGHT_A,
            bButton = VirtualAction.RIGHT_B,
            system = VirtualAction.RIGHT_SYSTEM,
        ),
    )

    val xbox: MappingProfile = MappingProfile(
        name = "Xbox / standard gamepad",
        bindings = buildMap {
            put(PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.A), Binding(VirtualAction.GAMEPAD_A))
            put(PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.B), Binding(VirtualAction.GAMEPAD_B))
            put(PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.X), Binding(VirtualAction.GAMEPAD_X))
            put(PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.Y), Binding(VirtualAction.GAMEPAD_Y))
            put(PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.MENU), Binding(VirtualAction.GAMEPAD_MENU))
            put(PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.SYSTEM), Binding(VirtualAction.GAMEPAD_VIEW))
            put(PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.STICK_CLICK), Binding(VirtualAction.GAMEPAD_STICK_LEFT_CLICK))
            put(PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.DPAD_UP), Binding(VirtualAction.DPAD_UP))
            put(PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.DPAD_DOWN), Binding(VirtualAction.DPAD_DOWN))
            put(PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.DPAD_LEFT), Binding(VirtualAction.DPAD_LEFT))
            put(PhysicalInput.Button(DeviceSlot.GAMEPAD, ButtonControl.DPAD_RIGHT), Binding(VirtualAction.DPAD_RIGHT))
            put(PhysicalInput.Axis(DeviceSlot.GAMEPAD, AxisControl.STICK_X), Binding(VirtualAction.GAMEPAD_LEFT_X, deadzone = STICK_DEADZONE))
            put(PhysicalInput.Axis(DeviceSlot.GAMEPAD, AxisControl.STICK_Y), Binding(VirtualAction.GAMEPAD_LEFT_Y, deadzone = STICK_DEADZONE))
            put(PhysicalInput.Axis(DeviceSlot.GAMEPAD, AxisControl.TRIGGER), Binding(VirtualAction.GAMEPAD_TRIGGER_LEFT))
            put(PhysicalInput.Axis(DeviceSlot.GAMEPAD, AxisControl.GRIP), Binding(VirtualAction.GAMEPAD_TRIGGER_RIGHT))
        },
    )

    /**
     * Matches the runtime's default remap: touchpad is trigger and stick,
     * volume down is grab, volume up is A (right) / X (left), the circle
     * button is B (right) / Y (left), home is the system button.
     */
    private fun daydreamHand(
        slot: DeviceSlot,
        stickX: VirtualAction,
        stickY: VirtualAction,
        trigger: VirtualAction,
        grip: VirtualAction,
        aButton: VirtualAction,
        bButton: VirtualAction,
        system: VirtualAction,
    ): Map<PhysicalInput, Binding> = buildMap {
        put(PhysicalInput.Axis(slot, AxisControl.TOUCHPAD_X), Binding(stickX, deadzone = STICK_DEADZONE))
        put(PhysicalInput.Axis(slot, AxisControl.TOUCHPAD_Y), Binding(stickY, invert = true, deadzone = STICK_DEADZONE))
        put(PhysicalInput.Button(slot, ButtonControl.TOUCHPAD_CLICK), Binding(trigger))
        put(PhysicalInput.Button(slot, ButtonControl.VOLUME_DOWN), Binding(grip))
        put(PhysicalInput.Button(slot, ButtonControl.VOLUME_UP), Binding(aButton))
        put(PhysicalInput.Button(slot, ButtonControl.APP), Binding(bButton))
        put(PhysicalInput.Button(slot, ButtonControl.HOME), Binding(system))
    }
}
