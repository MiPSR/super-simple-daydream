package org.supersimpledaydream.core.input

/**
 * The OpenXR action paths that the virtual actions map to.
 *
 * Hand paths follow the conventional controller layout so existing apps bind
 * to them. Gamepad paths match the ones the WiVRn client already uses for
 * `/user/gamepad/...`.
 */
object OpenXrPaths {
    fun path(action: VirtualAction): String = when (action) {
        VirtualAction.LEFT_TRIGGER -> "/user/hand/left/input/trigger/value"
        VirtualAction.LEFT_GRIP -> "/user/hand/left/input/squeeze/value"
        VirtualAction.LEFT_STICK_X -> "/user/hand/left/input/thumbstick/x"
        VirtualAction.LEFT_STICK_Y -> "/user/hand/left/input/thumbstick/y"
        VirtualAction.RIGHT_TRIGGER -> "/user/hand/right/input/trigger/value"
        VirtualAction.RIGHT_GRIP -> "/user/hand/right/input/squeeze/value"
        VirtualAction.RIGHT_STICK_X -> "/user/hand/right/input/thumbstick/x"
        VirtualAction.RIGHT_STICK_Y -> "/user/hand/right/input/thumbstick/y"

        VirtualAction.LEFT_STICK_CLICK -> "/user/hand/left/input/thumbstick/click"
        VirtualAction.RIGHT_STICK_CLICK -> "/user/hand/right/input/thumbstick/click"
        VirtualAction.LEFT_MENU -> "/user/hand/left/input/menu/click"
        VirtualAction.RIGHT_MENU -> "/user/hand/right/input/menu/click"
        VirtualAction.LEFT_SYSTEM -> "/user/hand/left/input/system/click"
        VirtualAction.RIGHT_SYSTEM -> "/user/hand/right/input/system/click"
        VirtualAction.LEFT_A -> "/user/hand/left/input/x/click"
        VirtualAction.LEFT_B -> "/user/hand/left/input/y/click"
        VirtualAction.RIGHT_A -> "/user/hand/right/input/a/click"
        VirtualAction.RIGHT_B -> "/user/hand/right/input/b/click"

        VirtualAction.GAMEPAD_A -> "/user/gamepad/input/a/click"
        VirtualAction.GAMEPAD_B -> "/user/gamepad/input/b/click"
        VirtualAction.GAMEPAD_X -> "/user/gamepad/input/x/click"
        VirtualAction.GAMEPAD_Y -> "/user/gamepad/input/y/click"
        VirtualAction.GAMEPAD_MENU -> "/user/gamepad/input/menu/click"
        VirtualAction.GAMEPAD_VIEW -> "/user/gamepad/input/view/click"
        VirtualAction.GAMEPAD_STICK_LEFT_CLICK -> "/user/gamepad/input/thumbstick_left/click"
        VirtualAction.GAMEPAD_STICK_RIGHT_CLICK -> "/user/gamepad/input/thumbstick_right/click"

        VirtualAction.DPAD_UP -> "/user/gamepad/input/dpad_up/click"
        VirtualAction.DPAD_DOWN -> "/user/gamepad/input/dpad_down/click"
        VirtualAction.DPAD_LEFT -> "/user/gamepad/input/dpad_left/click"
        VirtualAction.DPAD_RIGHT -> "/user/gamepad/input/dpad_right/click"

        VirtualAction.GAMEPAD_LEFT_X -> "/user/gamepad/input/thumbstick_left/x"
        VirtualAction.GAMEPAD_LEFT_Y -> "/user/gamepad/input/thumbstick_left/y"
        VirtualAction.GAMEPAD_RIGHT_X -> "/user/gamepad/input/thumbstick_right/x"
        VirtualAction.GAMEPAD_RIGHT_Y -> "/user/gamepad/input/thumbstick_right/y"
        VirtualAction.GAMEPAD_TRIGGER_LEFT -> "/user/gamepad/input/trigger_left/value"
        VirtualAction.GAMEPAD_TRIGGER_RIGHT -> "/user/gamepad/input/trigger_right/value"
    }
}
