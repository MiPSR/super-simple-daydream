package org.supersimpledaydream.core.daydream

import org.supersimpledaydream.core.math.Quat
import org.supersimpledaydream.core.math.Vec3

/** Buttons reported by the controller. */
data class DaydreamButtons(
    val volumeUp: Boolean = false,
    val volumeDown: Boolean = false,
    val menu: Boolean = false,
    val home: Boolean = false,
    val touchpadClick: Boolean = false,
)

/** Health flags produced by the controller's XKF3 sensor fusion. */
data class Xkf3Warnings(
    val inclinationWarning: Boolean = false,
    val headingUnreliable: Boolean = false,
    val verticalMagneticField: Boolean = false,
    val magneticFieldMappingActive: Boolean = false,
    val magneticDistortion: Boolean = false,
    val clippingDetected: Boolean = false,
    val invalidQuaternion: Boolean = false,
)

/**
 * One 20-byte pose notification from the Daydream controller.
 *
 * Raw values are already converted to SI-ish units (quaternion, g, deg/s) but
 * the touchpad coordinates keep their raw 0..255 range.
 */
data class DaydreamPacket(
    /** Lower 9 bits of the controller uptime in milliseconds. Wraps every 512 ms. */
    val timestampMillis: Int,
    /** Sequence number, wraps at 32. */
    val payloadIndex: Int,
    val orientation: Quat,
    val accelerationG: Vec3,
    val angularVelocityDegPerSecond: Vec3,
    /** Touch position in the 0..255 square, or null when no finger is detected. */
    val touchpad: Touchpad?,
    val buttons: DaydreamButtons,
    val warnings: Xkf3Warnings,
) {
    data class Touchpad(val x: Int, val y: Int) {
        val normalizedX: Float get() = x / 255f
        val normalizedY: Float get() = y / 255f
    }

    val accelerationMetersPerSecondSquared: Vec3
        get() = accelerationG * 9.8f

    val angularVelocityRadPerSecond: Vec3
        get() = angularVelocityDegPerSecond * (Math.PI.toFloat() / 180f)

    /** Milliseconds elapsed since [earlier], handling the 9-bit wrap. */
    fun timestampDeltaMillis(earlier: DaydreamPacket): Int =
        (timestampMillis - earlier.timestampMillis) and TIMESTAMP_MASK

    companion object {
        const val PACKET_SIZE = 20
        private const val TIMESTAMP_MASK = 0x1FF

        fun parse(bytes: ByteArray): DaydreamPacket {
            require(bytes.size >= PACKET_SIZE) {
                "Daydream packet must be at least $PACKET_SIZE bytes, got ${bytes.size}"
            }

            val reader = BitReader(bytes)

            val timestampMillis = reader.readBits(9)
            val payloadIndex = reader.readBits(5)

            val orientationVector = Vec3(
                unpackOrientation(reader.readSigned(13)),
                unpackOrientation(reader.readSigned(13)),
                unpackOrientation(reader.readSigned(13)),
            )

            val accelerationG = Vec3(
                unpackAcceleration(reader.readSigned(13)),
                unpackAcceleration(reader.readSigned(13)),
                unpackAcceleration(reader.readSigned(13)),
            )

            val angularVelocityDegPerSecond = Vec3(
                unpackAngularVelocity(reader.readSigned(13)),
                unpackAngularVelocity(reader.readSigned(13)),
                unpackAngularVelocity(reader.readSigned(13)),
            )

            val touchX = reader.readBits(8)
            val touchY = reader.readBits(8)
            val touchpad = if (touchX == 0 && touchY == 0) null else Touchpad(touchX, touchY)

            val buttons = DaydreamButtons(
                // Field order is volume up, volume down, menu, home, touchpad click.
                volumeUp = reader.readBit(),
                volumeDown = reader.readBit(),
                menu = reader.readBit(),
                home = reader.readBit(),
                touchpadClick = reader.readBit(),
            )

            val warnings = Xkf3Warnings(
                inclinationWarning = reader.readBit(),
                headingUnreliable = reader.readBit(),
                verticalMagneticField = reader.readBit(),
                magneticFieldMappingActive = reader.readBit(),
                magneticDistortion = reader.readBit(),
                clippingDetected = reader.readBit(),
                invalidQuaternion = reader.readBit(),
            )

            // Last bit is documented as possibly-uninitialized memory. Consume it.
            reader.readBit()

            return DaydreamPacket(
                timestampMillis = timestampMillis,
                payloadIndex = payloadIndex,
                orientation = Quat.fromRotationVector(orientationVector),
                accelerationG = accelerationG,
                angularVelocityDegPerSecond = angularVelocityDegPerSecond,
                touchpad = touchpad,
                buttons = buttons,
                warnings = warnings,
            )
        }

        // The controller reports a rotation vector scaled to 13 bits: half a
        // turn per full-scale (4095), i.e. values are expressed in turns.
        private fun unpackOrientation(raw: Int): Float = raw / 4095f * 2f * Math.PI.toFloat()

        // Accelerometer full scale is 8 g.
        private fun unpackAcceleration(raw: Int): Float = raw / 4095f * 8f

        // Gyroscope full scale is 2048 degrees per second.
        private fun unpackAngularVelocity(raw: Int): Float = raw / 4095f * 2048f
    }
}

/** Reads a big-endian bit stream, most significant bit first. */
private class BitReader(private val data: ByteArray) {
    private var bitPosition = 0

    fun readBit(): Boolean = readBits(1) != 0

    fun readBits(count: Int): Int {
        var result = 0
        repeat(count) {
            val byte = data[bitPosition ushr 3].toInt() and 0xFF
            val bit = (byte ushr (7 - (bitPosition and 7))) and 1
            result = (result shl 1) or bit
            bitPosition++
        }
        return result
    }

    /** Reads [count] bits as a two's-complement signed integer. */
    fun readSigned(count: Int): Int {
        val raw = readBits(count)
        val signBit = 1 shl (count - 1)
        return if (raw and signBit != 0) raw - (1 shl count) else raw
    }
}
