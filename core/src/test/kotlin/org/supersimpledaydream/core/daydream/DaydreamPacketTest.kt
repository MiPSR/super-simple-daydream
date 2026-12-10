package org.supersimpledaydream.core.daydream

import org.supersimpledaydream.core.math.Quat
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private class BitWriter {
    private val bits = ArrayList<Int>(160)

    fun write(value: Int, count: Int) {
        for (i in count - 1 downTo 0) bits.add((value ushr i) and 1)
    }

    fun writeBoolean(value: Boolean) = write(if (value) 1 else 0, 1)

    fun toByteArray(): ByteArray {
        require(bits.size % 8 == 0) { "bit count must be a multiple of 8" }
        val out = ByteArray(bits.size / 8)
        bits.forEachIndexed { i, bit ->
            if (bit != 0) out[i / 8] = (out[i / 8].toInt() or (1 shl (7 - i % 8))).toByte()
        }
        return out
    }
}

private fun assertTrue(condition: Boolean, message: String) {
    if (!condition) throw AssertionError(message)
}

private fun assertClose(expected: Float, actual: Float, message: String, tolerance: Float = 1e-4f) {
    if (kotlin.math.abs(expected - actual) > tolerance) {
        throw AssertionError("$message: expected $expected, got $actual")
    }
}

private fun assertClose(expected: Int, actual: Int, message: String) {
    if (expected != actual) throw AssertionError("$message: expected $expected, got $actual")
}

private fun syntheticPacket(
    timestamp: Int = 0,
    payloadIndex: Int = 0,
    orientation: Triple<Int, Int, Int> = Triple(0, 0, 0),
    acceleration: Triple<Int, Int, Int> = Triple(0, 0, 0),
    gyroscope: Triple<Int, Int, Int> = Triple(0, 0, 0),
    touchX: Int = 0,
    touchY: Int = 0,
    buttons: List<Boolean> = List(5) { false },
    warnings: List<Boolean> = List(7) { false },
    uninitializedBit: Boolean = false,
): ByteArray = BitWriter().apply {
    write(timestamp, 9)
    write(payloadIndex, 5)
    write(orientation.first, 13)
    write(orientation.second, 13)
    write(orientation.third, 13)
    write(acceleration.first, 13)
    write(acceleration.second, 13)
    write(acceleration.third, 13)
    write(gyroscope.first, 13)
    write(gyroscope.second, 13)
    write(gyroscope.third, 13)
    write(touchX, 8)
    write(touchY, 8)
    buttons.forEach { writeBoolean(it) }
    warnings.forEach { writeBoolean(it) }
    writeBoolean(uninitializedBit)
}.toByteArray()

fun runDaydreamPacketTests() {
    zeroPacketIsNeutral()
    parsesSyntheticPacket()
    handlesNegativeValues()
    timestampWraps()
    rejectsShortPackets()
    println("  daydream: 5 tests passed")
}

private fun zeroPacketIsNeutral() {
    val packet = DaydreamPacket.parse(ByteArray(DaydreamPacket.PACKET_SIZE))
    assertClose(0, packet.timestampMillis, "timestamp")
    assertClose(0, packet.payloadIndex, "payload index")
    assertClose(1f, packet.orientation.w, "identity w")
    assertClose(Quat.IDENTITY.length, packet.orientation.length, "identity length")
    assertTrue(packet.touchpad == null, "no touch")
    assertTrue(!packet.buttons.menu, "menu not pressed")
    assertTrue(!packet.warnings.invalidQuaternion, "no warning")
}

private fun parsesSyntheticPacket() {
    val orientationRaw = Triple(100, -200, 300)
    val accelerationRaw = Triple(400, -500, 600)
    val gyroRaw = Triple(700, -800, 900)
    val bytes = syntheticPacket(
        timestamp = 0x1AB,
        payloadIndex = 17,
        orientation = orientationRaw,
        acceleration = accelerationRaw,
        gyroscope = gyroRaw,
        touchX = 12,
        touchY = 240,
        buttons = listOf(true, false, true, false, true),
        warnings = listOf(false, true, true, false, true, false, true),
        uninitializedBit = true,
    )

    val packet = DaydreamPacket.parse(bytes)
    assertClose(0x1AB, packet.timestampMillis, "timestamp")
    assertClose(17, packet.payloadIndex, "payload index")
    assertClose(12, packet.touchpad!!.x, "touch x")
    assertClose(240, packet.touchpad.y, "touch y")
    assertTrue(packet.buttons.volumeUp && !packet.buttons.volumeDown, "volume")
    assertTrue(packet.buttons.menu && !packet.buttons.home && packet.buttons.touchpadClick, "buttons")
    assertTrue(!packet.warnings.inclinationWarning, "inclination")
    assertTrue(packet.warnings.headingUnreliable, "heading")
    assertTrue(packet.warnings.verticalMagneticField, "vertical field")
    assertTrue(!packet.warnings.magneticFieldMappingActive, "mfm")
    assertTrue(packet.warnings.magneticDistortion, "distortion")
    assertTrue(!packet.warnings.clippingDetected, "clipping")
    assertTrue(packet.warnings.invalidQuaternion, "invalid quat")

    assertClose(accelerationRaw.first / 4095f * 8f, packet.accelerationG.x, "accel x")
    assertClose(accelerationRaw.third / 4095f * 8f, packet.accelerationG.z, "accel z")
    assertClose(gyroRaw.second / 4095f * 2048f, packet.angularVelocityDegPerSecond.y, "gyro y")

    // Independently verify the quaternion against the raw rotation vector.
    val vx = orientationRaw.first / 4095f * 2f * Math.PI.toFloat()
    val vy = orientationRaw.second / 4095f * 2f * Math.PI.toFloat()
    val vz = orientationRaw.third / 4095f * 2f * Math.PI.toFloat()
    val angle = sqrt(vx * vx + vy * vy + vz * vz)
    assertClose(cos(angle / 2f), packet.orientation.w, "quat w", 1e-5f)
    assertClose(1f, packet.orientation.length, "quat unit length", 1e-5f)

    // Rotate the quaternion back into a rotation vector and compare.
    val recoveredAngle = 2f * acos(packet.orientation.w.coerceIn(-1f, 1f))
    val scale = if (recoveredAngle < 1e-6f) 0f else recoveredAngle / sin(recoveredAngle / 2f)
    assertClose(vx, packet.orientation.x * scale, "rotation vector x", 1e-3f)
    assertClose(vy, packet.orientation.y * scale, "rotation vector y", 1e-3f)
    assertClose(vz, packet.orientation.z * scale, "rotation vector z", 1e-3f)
}

private fun handlesNegativeValues() {
    val packet = DaydreamPacket.parse(syntheticPacket(acceleration = Triple(-1, -2048, -4095)))
    assertClose(-1f / 4095f * 8f, packet.accelerationG.x, "negative accel x")
    assertClose(-2048f / 4095f * 8f, packet.accelerationG.y, "negative accel y")
    assertClose(-4095f / 4095f * 8f, packet.accelerationG.z, "negative accel z")
}

private fun timestampWraps() {
    val earlier = DaydreamPacket.parse(syntheticPacket(timestamp = 511))
    val later = DaydreamPacket.parse(syntheticPacket(timestamp = 3))
    assertClose(4, later.timestampDeltaMillis(earlier), "9-bit timestamp wrap")
}

private fun rejectsShortPackets() {
    val thrown = try {
        DaydreamPacket.parse(ByteArray(19))
        false
    } catch (_: IllegalArgumentException) {
        true
    }
    assertTrue(thrown, "19-byte packet must be rejected")
}
