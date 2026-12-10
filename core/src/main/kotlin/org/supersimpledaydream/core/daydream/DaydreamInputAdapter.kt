package org.supersimpledaydream.core.daydream

import org.supersimpledaydream.core.input.AxisControl
import org.supersimpledaydream.core.input.ButtonControl
import org.supersimpledaydream.core.input.DeviceSlot
import org.supersimpledaydream.core.input.PhysicalInput

/**
 * Converts a parsed Daydream packet into the generic physical-input snapshot
 * consumed by the remapping engine.
 *
 * Touchpad coordinates are normalized to -1..1 with the origin at the center.
 * Y keeps the touchpad convention (positive is down); invert it in the profile
 * if a stick should move up when the thumb moves up.
 */
object DaydreamInputAdapter {
    fun snapshot(packet: DaydreamPacket, slot: DeviceSlot): Map<PhysicalInput, Float> = buildMap {
        val touch = packet.touchpad
        put(
            PhysicalInput.Axis(slot, AxisControl.TOUCHPAD_X),
            touch?.let { it.normalizedX * 2f - 1f } ?: 0f,
        )
        put(
            PhysicalInput.Axis(slot, AxisControl.TOUCHPAD_Y),
            touch?.let { it.normalizedY * 2f - 1f } ?: 0f,
        )
        put(PhysicalInput.Button(slot, ButtonControl.TOUCHPAD_CLICK), packet.buttons.touchpadClick.toValue())
        put(PhysicalInput.Button(slot, ButtonControl.APP), packet.buttons.menu.toValue())
        put(PhysicalInput.Button(slot, ButtonControl.HOME), packet.buttons.home.toValue())
        put(PhysicalInput.Button(slot, ButtonControl.VOLUME_UP), packet.buttons.volumeUp.toValue())
        put(PhysicalInput.Button(slot, ButtonControl.VOLUME_DOWN), packet.buttons.volumeDown.toValue())
    }

    private fun Boolean.toValue(): Float = if (this) 1f else 0f
}
