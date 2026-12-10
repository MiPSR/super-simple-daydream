package org.supersimpledaydream.core.daydream

import org.supersimpledaydream.core.input.ControllerSession
import org.supersimpledaydream.core.input.DefaultProfiles
import org.supersimpledaydream.core.input.DeviceSlot
import org.supersimpledaydream.core.input.VirtualAction
import org.supersimpledaydream.core.math.Quat
import org.supersimpledaydream.core.math.Vec3
import kotlin.math.abs

private fun assertClose(expected: Float, actual: Float, message: String, tolerance: Float = 1e-4f) {
    if (abs(expected - actual) > tolerance) {
        throw AssertionError("$message: expected $expected, got $actual")
    }
}

private fun clickPacket() = DaydreamPacket(
    timestampMillis = 0,
    payloadIndex = 0,
    orientation = Quat.IDENTITY,
    accelerationG = Vec3.ZERO,
    angularVelocityDegPerSecond = Vec3.ZERO,
    touchpad = null,
    buttons = DaydreamButtons(touchpadClick = true),
    warnings = Xkf3Warnings(),
)

fun runDaydreamControllerHubTests() {
    twoControllersMapToTwoHands()
    unassignedControllerIsIgnored()
    disconnectClearsSlot()
    reassignmentMovesController()
    println("  hub:     4 tests passed")
}

private fun newHub(): Pair<DaydreamControllerHub, ControllerSession> {
    val session = ControllerSession(
        mapOf(
            DeviceSlot.LEFT to DefaultProfiles.dualDaydream,
            DeviceSlot.RIGHT to DefaultProfiles.dualDaydream,
        ),
    )
    return DaydreamControllerHub(session) to session
}

private fun twoControllersMapToTwoHands() {
    val (hub, session) = newHub()
    hub.assign("aa", DeviceSlot.LEFT)
    hub.assign("bb", DeviceSlot.RIGHT)
    hub.onPacket("aa", clickPacket())
    hub.onPacket("bb", clickPacket())

    val actions = session.actions()
    assertClose(1f, actions.getValue(VirtualAction.LEFT_TRIGGER), "left trigger")
    assertClose(1f, actions.getValue(VirtualAction.RIGHT_TRIGGER), "right trigger")
}

private fun unassignedControllerIsIgnored() {
    val (hub, session) = newHub()
    hub.onPacket("cc", clickPacket())
    if (session.actions().isNotEmpty()) throw AssertionError("unassigned packet must be ignored")
}

private fun disconnectClearsSlot() {
    val (hub, session) = newHub()
    hub.assign("aa", DeviceSlot.LEFT)
    hub.onPacket("aa", clickPacket())
    hub.onDisconnected("aa")
    if (session.actions().isNotEmpty()) throw AssertionError("disconnect must clear the slot")
}

private fun reassignmentMovesController() {
    val (hub, session) = newHub()
    hub.assign("aa", DeviceSlot.RIGHT)
    hub.onPacket("aa", clickPacket())
    hub.assign("aa", DeviceSlot.LEFT)
    hub.onPacket("aa", clickPacket())

    val actions = session.actions()
    assertClose(1f, actions.getValue(VirtualAction.LEFT_TRIGGER), "new hand")
    assertClose(0f, actions[VirtualAction.RIGHT_TRIGGER] ?: 0f, "old hand cleared on next packet")
}
