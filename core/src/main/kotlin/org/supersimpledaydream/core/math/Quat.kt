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
