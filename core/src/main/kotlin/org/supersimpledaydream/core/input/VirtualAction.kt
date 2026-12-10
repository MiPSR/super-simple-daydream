package org.supersimpledaydream.core.input

/**
 * A semantic controller action. These map onto the OpenXR action paths (and
 * from there onto the WiVRn device ids) in the runtime layer.
 */
enum class VirtualAction(val kind: Kind) {
    LEFT_TRIGGER(Kind.AXIS),
    LEFT_GRIP(Kind.AXIS),
    LEFT_STICK_X(Kind.AXIS),
    LEFT_STICK_Y(Kind.AXIS),
    RIGHT_TRIGGER(Kind.AXIS),
    RIGHT_GRIP(Kind.AXIS),
    RIGHT_STICK_X(Kind.AXIS),
    RIGHT_STICK_Y(Kind.AXIS),

    LEFT_STICK_CLICK(Kind.BUTTON),
    RIGHT_STICK_CLICK(Kind.BUTTON),
    LEFT_MENU(Kind.BUTTON),
    RIGHT_MENU(Kind.BUTTON),
    LEFT_SYSTEM(Kind.BUTTON),
    RIGHT_SYSTEM(Kind.BUTTON),
    LEFT_A(Kind.BUTTON),
    LEFT_B(Kind.BUTTON),
    RIGHT_A(Kind.BUTTON),
    RIGHT_B(Kind.BUTTON),

    GAMEPAD_A(Kind.BUTTON),
    GAMEPAD_B(Kind.BUTTON),
    GAMEPAD_X(Kind.BUTTON),
    GAMEPAD_Y(Kind.BUTTON),
    GAMEPAD_MENU(Kind.BUTTON),
    GAMEPAD_VIEW(Kind.BUTTON),
    GAMEPAD_STICK_LEFT_CLICK(Kind.BUTTON),
    GAMEPAD_STICK_RIGHT_CLICK(Kind.BUTTON),

    DPAD_UP(Kind.BUTTON),
    DPAD_DOWN(Kind.BUTTON),
    DPAD_LEFT(Kind.BUTTON),
    DPAD_RIGHT(Kind.BUTTON),

    GAMEPAD_LEFT_X(Kind.AXIS),
    GAMEPAD_LEFT_Y(Kind.AXIS),
    GAMEPAD_RIGHT_X(Kind.AXIS),
    GAMEPAD_RIGHT_Y(Kind.AXIS),
    GAMEPAD_TRIGGER_LEFT(Kind.AXIS),
    GAMEPAD_TRIGGER_RIGHT(Kind.AXIS);

    enum class Kind { BUTTON, AXIS }
}
