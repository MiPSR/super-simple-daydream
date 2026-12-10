package org.supersimpledaydream.core.render

import org.supersimpledaydream.core.math.Quat
import org.supersimpledaydream.core.math.Vec3
import kotlin.math.PI
import kotlin.math.abs

private fun assertClose(expected: Float, actual: Float, message: String, tolerance: Float = 1e-4f) {
    if (abs(expected - actual) > tolerance) {
        throw AssertionError("$message: expected $expected, got $actual")
    }
}

private fun assertVec(expected: Vec3, actual: Vec3, message: String) {
    assertClose(expected.x, actual.x, "$message x")
    assertClose(expected.y, actual.y, "$message y")
    assertClose(expected.z, actual.z, "$message z")
}

fun runMat4Tests() {
    identityIsNeutral()
    translationMovesPoints()
    rotationMapsForwardToLeft()
    multiplyAppliesRightFirst()
    perspectiveMapsNearAndFar()
    println("  render:  5 tests passed")
}

private fun identityIsNeutral() {
    val p = Mat4.identity().transformPoint(Vec3(1f, -2f, 3f))
    assertVec(Vec3(1f, -2f, 3f), p, "identity")
}

private fun translationMovesPoints() {
    val m = Mat4.translation(Vec3(1f, 2f, 3f))
    assertVec(Vec3(2f, 4f, 6f), m.transformPoint(Vec3(1f, 2f, 3f)), "translation")
    assertClose(1f, m.values[12], "column-major x")
    assertClose(2f, m.values[13], "column-major y")
    assertClose(3f, m.values[14], "column-major z")
}

private fun rotationMapsForwardToLeft() {
    val rotated = Mat4.rotation(Quat.fromYaw((PI / 2).toFloat()))
        .transformPoint(Vec3(0f, 0f, -1f))
    assertVec(Vec3(-1f, 0f, 0f), rotated, "yaw 90")
}

private fun multiplyAppliesRightFirst() {
    val transform = Mat4.translation(Vec3(10f, 0f, 0f)) * Mat4.rotation(Quat.fromYaw((PI / 2).toFloat()))
    val p = transform.transformPoint(Vec3(0f, 0f, -1f))
    assertVec(Vec3(9f, 0f, 0f), p, "T * R")
}

private fun perspectiveMapsNearAndFar() {
    val m = Mat4.perspective((PI / 2).toFloat(), 1f, 1f, 100f)
    val near = m.transformPoint(Vec3(0f, 0f, -1f))
    val far = m.transformPoint(Vec3(0f, 0f, -100f))
    assertClose(-1f, near.z, "near plane", 1e-3f)
    assertClose(1f, far.z, "far plane", 1e-3f)

    val side = m.transformPoint(Vec3(1f, 0f, -1f))
    assertClose(1f, side.x, "45 degree half angle")
}
