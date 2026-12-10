package org.supersimpledaydream.core.input

/** A physical controller slot. Hand assignment is a runtime setting. */
enum class DeviceSlot { LEFT, RIGHT, GAMEPAD }

enum class ButtonControl {
    TOUCHPAD_CLICK,
    APP,
    HOME,
    VOLUME_UP,
    VOLUME_DOWN,
    A,
    B,
    X,
    Y,
    MENU,
    SYSTEM,
    BUMPER_LEFT,
    BUMPER_RIGHT,
    STICK_CLICK,
    DPAD_UP,
    DPAD_DOWN,
    DPAD_LEFT,
    DPAD_RIGHT,
}

enum class AxisControl {
    TRIGGER,
    GRIP,
    STICK_X,
    STICK_Y,
    TOUCHPAD_X,
    TOUCHPAD_Y,
}

/** One physical control on one device. */
sealed interface PhysicalInput {
    val device: DeviceSlot

    data class Button(
        override val device: DeviceSlot,
        val control: ButtonControl,
    ) : PhysicalInput

    data class Axis(
        override val device: DeviceSlot,
        val control: AxisControl,
    ) : PhysicalInput
}
