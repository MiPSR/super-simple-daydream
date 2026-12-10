package org.supersimpledaydream.core.tracking

import org.supersimpledaydream.core.math.Quat
import org.supersimpledaydream.core.math.Vec3
import kotlin.math.PI
import kotlin.math.abs

private fun assertClose(expected: Float, actual: Float, message: String, tolerance: Float = 1e-4f) {
    if (abs(expected - actual) > tolerance) {
        throw AssertionError("$message: expected $expected, got $actual")
    }
}

private fun assertTrue(condition: Boolean, message: String) {
    if (!condition) throw AssertionError(message)
}

private fun pose(yawRadians: Float, x: Float = 0f, y: Float = 0f, z: Float = 0f) =
    Pose(position = Vec3(x, y, z), orientation = Quat.fromYaw(yawRadians))

fun runRecenterableTrackingTests() {
    recenterCancelsYaw()
    recenterKeepsRelativeYaw()
    positionLockKeepsPosition()
    rotationLockFreezesPose()
    unlockResumesTracking()
    lockCycles()
    println("  tracking: 6 tests passed")
}

private fun recenterCancelsYaw() {
    val tracking = RecenterableTracking()
    val initial = pose((40f * PI / 180f).toFloat())
    tracking.recenter(initial)
    val out = tracking.process(initial)
    assertClose(0f, out.orientation.yawRadians(), "recentered yaw")
}

private fun recenterKeepsRelativeYaw() {
    val tracking = RecenterableTracking()
    tracking.recenter(pose((40f * PI / 180f).toFloat()))
    val out = tracking.process(pose((50f * PI / 180f).toFloat()))
    assertClose((10f * PI / 180f).toFloat(), out.orientation.yawRadians(), "relative yaw")
}

private fun positionLockKeepsPosition() {
    val tracking = RecenterableTracking()
    tracking.process(pose(0f, 1f, 2f, 3f))
    tracking.cycleLock()

    val out = tracking.process(pose((30f * PI / 180f).toFloat(), 4f, 5f, 6f))
    assertClose(1f, out.position.x, "locked x")
    assertClose(2f, out.position.y, "locked y")
    assertClose(3f, out.position.z, "locked z")
    assertClose((30f * PI / 180f).toFloat(), out.orientation.yawRadians(), "rotation still tracks")
}

private fun rotationLockFreezesPose() {
    val tracking = RecenterableTracking()
    tracking.process(pose(0f, 1f, 2f, 3f))
    tracking.cycleLock()
    tracking.process(pose((30f * PI / 180f).toFloat(), 4f, 5f, 6f))
    tracking.cycleLock()

    val out = tracking.process(pose((60f * PI / 180f).toFloat(), 7f, 8f, 9f))
    assertClose(1f, out.position.x, "frozen x")
    assertClose((30f * PI / 180f).toFloat(), out.orientation.yawRadians(), "frozen rotation")
}

private fun unlockResumesTracking() {
    val tracking = RecenterableTracking()
    tracking.process(pose(0f, 1f, 2f, 3f))
    tracking.cycleLock()
    tracking.cycleLock()
    tracking.cycleLock()

    val out = tracking.process(pose((60f * PI / 180f).toFloat(), 7f, 8f, 9f))
    assertClose(7f, out.position.x, "resumed x")
    assertClose((60f * PI / 180f).toFloat(), out.orientation.yawRadians(), "resumed yaw")
}

private fun lockCycles() {
    val tracking = RecenterableTracking()
    assertTrue(tracking.cycleLock() == LockState.POSITION, "step 1")
    assertTrue(tracking.cycleLock() == LockState.POSITION_AND_ROTATION, "step 2")
    assertTrue(tracking.cycleLock() == LockState.UNLOCKED, "step 3")
}
