package org.supersimpledaydream.core.math

import kotlin.math.PI
import kotlin.math.abs

private fun assertClose(expected: Float, actual: Float, message: String, tolerance: Float = 1e-4f) {
    if (abs(expected - actual) > tolerance) {
        throw AssertionError("$message: expected $expected, got $actual")
    }
}

fun runQuatTests() {
    yawQuaternionExtractsYaw()
    yawRecenterCancels()
    rotateForwardBy90()
    rotationVectorProducesUnitQuaternion()
    matrixConversionMatchesYaw()
    println("  math:    5 tests passed")
}

private fun yawQuaternionExtractsYaw() {
    assertClose(0.7f, Quat.fromYaw(0.7f).yawRadians(), "yaw round trip")
    assertClose(-0.4f, Quat.fromYaw(-0.4f).yawRadians(), "negative yaw round trip")
}

private fun yawRecenterCancels() {
    val angle = (40f * PI / 180f).toFloat()
    val combined = (Quat.fromYaw(-angle) * Quat.fromYaw(angle)).normalized()
    assertClose(1f, combined.w, "recenter w")
    assertClose(0f, combined.x, "recenter x")
    assertClose(0f, combined.y, "recenter y")
    assertClose(0f, combined.z, "recenter z")
}

private fun rotateForwardBy90() {
    val rotated = Quat.fromYaw((PI / 2).toFloat()).rotate(Vec3(0f, 0f, -1f))
    assertClose(-1f, rotated.x, "forward x")
    assertClose(0f, rotated.y, "forward y")
    assertClose(0f, rotated.z, "forward z")
}

private fun rotationVectorProducesUnitQuaternion() {
    val q = Quat.fromRotationVector(Vec3(0.1f, -0.2f, 0.3f))
    assertClose(1f, q.length, "unit length", 1e-5f)
}

private fun matrixConversionMatchesYaw() {
    val angle = (PI / 2).toFloat()
    val c = kotlin.math.cos(angle)
    val s = kotlin.math.sin(angle)
    // Row-major rotation about +Y by 90 degrees.
    val matrix = floatArrayOf(
        c, 0f, s,
        0f, 1f, 0f,
        -s, 0f, c,
    )
    val q = Quat.fromRotationMatrixRowMajor(matrix)
    assertClose(0f, q.x, "matrix quat x")
    assertClose(kotlin.math.sin(angle / 2f), q.y, "matrix quat y")
    assertClose(0f, q.z, "matrix quat z")
    assertClose(kotlin.math.cos(angle / 2f), q.w, "matrix quat w")

    val identity = Quat.fromRotationMatrixRowMajor(
        floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f),
    )
    assertClose(1f, identity.w, "identity matrix")
}
