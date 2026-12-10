package org.supersimpledaydream.core.math

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Rotation quaternion in [x], [y], [z], [w] order (w is the scalar part).
 */
data class Quat(val x: Float, val y: Float, val z: Float, val w: Float) {
    val length: Float get() = sqrt(x * x + y * y + z * z + w * w)

    fun normalized(): Quat {
        val length = length
        if (length < 1e-8f) return IDENTITY
        return Quat(x / length, y / length, z / length, w / length)
    }

    operator fun times(other: Quat) = Quat(
        w = w * other.w - x * other.x - y * other.y - z * other.z,
        x = w * other.x + x * other.w + y * other.z - z * other.y,
        y = w * other.y - x * other.z + y * other.w + z * other.x,
        z = w * other.z + x * other.y - y * other.x + z * other.w,
    )

    fun conjugate() = Quat(-x, -y, -z, w)

    /** Rotates [v] by this (unit) quaternion. */
    fun rotate(v: Vec3): Vec3 {
        val q = normalized()
        val t = Vec3(
            2f * (q.y * v.z - q.z * v.y),
            2f * (q.z * v.x - q.x * v.z),
            2f * (q.x * v.y - q.y * v.x),
        )
        val cross = Vec3(
            q.y * t.z - q.z * t.y,
            q.z * t.x - q.x * t.z,
            q.x * t.y - q.y * t.x,
        )
        return v + t * q.w + cross
    }

    /** Heading around the +Y axis, in radians. */
    fun yawRadians(): Float = atan2(2f * (w * y + x * z), 1f - 2f * (y * y + z * z))

    companion object {
        val IDENTITY = Quat(0f, 0f, 0f, 1f)

        fun fromYaw(radians: Float): Quat {
            val half = radians / 2f
            return Quat(0f, sin(half), 0f, cos(half))
        }

        fun fromPitch(radians: Float): Quat {
            val half = radians / 2f
            return Quat(sin(half), 0f, 0f, cos(half))
        }

        fun fromRoll(radians: Float): Quat {
            val half = radians / 2f
            return Quat(0f, 0f, sin(half), cos(half))
        }

        /** Intrinsic Y-X-Z rotation, matching Android's azimuth/pitch/roll. */
        fun fromEuler(yaw: Float, pitch: Float, roll: Float): Quat =
            fromYaw(yaw) * fromPitch(pitch) * fromRoll(roll)

        /**
         * Converts a 3x3 rotation matrix in row-major order (Android's sensor
         * convention) to a quaternion.
         */
        fun fromRotationMatrixRowMajor(m: FloatArray): Quat {
            require(m.size == 9) { "expected a 3x3 matrix" }
            val m00 = m[0]
            val m01 = m[1]
            val m02 = m[2]
            val m10 = m[3]
            val m11 = m[4]
            val m12 = m[5]
            val m20 = m[6]
            val m21 = m[7]
            val m22 = m[8]

            val trace = m00 + m11 + m22
            val q = when {
                trace > 0f -> {
                    val s = sqrt(trace + 1f) * 2f
                    Quat((m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s, 0.25f * s)
                }

                m00 > m11 && m00 > m22 -> {
                    val s = sqrt(1f + m00 - m11 - m22) * 2f
                    Quat(0.25f * s, (m01 + m10) / s, (m02 + m20) / s, (m21 - m12) / s)
                }

                m11 > m22 -> {
                    val s = sqrt(1f + m11 - m00 - m22) * 2f
                    Quat((m01 + m10) / s, 0.25f * s, (m12 + m21) / s, (m02 - m20) / s)
                }

                else -> {
                    val s = sqrt(1f + m22 - m00 - m11) * 2f
                    Quat((m02 + m20) / s, (m12 + m21) / s, 0.25f * s, (m10 - m01) / s)
                }
            }
            return q.normalized()
        }

        /**
         * Build a quaternion from a scaled rotation axis (rotation vector).
         *
         * [v] is a rotation vector in radians: its direction is the axis and
         * its length is the rotation angle.
         */
        fun fromRotationVector(v: Vec3): Quat {
            val angle = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
            if (angle < 1e-8f) return IDENTITY
            val half = angle / 2f
            val scale = sin(half) / angle
            return Quat(v.x * scale, v.y * scale, v.z * scale, cos(half))
        }
    }
}
