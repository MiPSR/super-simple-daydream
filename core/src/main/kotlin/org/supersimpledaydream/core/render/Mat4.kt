package org.supersimpledaydream.core.render

import org.supersimpledaydream.core.math.Quat
import org.supersimpledaydream.core.math.Vec3

/**
 * 4x4 matrix in OpenGL column-major order: `values[column * 4 + row]`.
 */
class Mat4 private constructor(val values: FloatArray) {
    init {
        require(values.size == 16) { "a 4x4 matrix needs 16 values" }
    }

    operator fun times(other: Mat4): Mat4 {
        val out = FloatArray(16)
        for (c in 0 until 4) {
            for (r in 0 until 4) {
                var sum = 0f
                for (k in 0 until 4) {
                    sum += values[k * 4 + r] * other.values[c * 4 + k]
                }
                out[c * 4 + r] = sum
            }
        }
        return Mat4(out)
    }

    /** Transforms a point (w = 1) and drops w. */
    fun transformPoint(v: Vec3): Vec3 {
        val x = values[0] * v.x + values[4] * v.y + values[8] * v.z + values[12]
        val y = values[1] * v.x + values[5] * v.y + values[9] * v.z + values[13]
        val z = values[2] * v.x + values[6] * v.y + values[10] * v.z + values[14]
        val w = values[3] * v.x + values[7] * v.y + values[11] * v.z + values[15]
        return if (w != 0f && w != 1f) Vec3(x / w, y / w, z / w) else Vec3(x, y, z)
    }

    fun toFloatArray(): FloatArray = values.copyOf()

    companion object {
        fun identity(): Mat4 = Mat4(
            floatArrayOf(
                1f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f,
                0f, 0f, 1f, 0f,
                0f, 0f, 0f, 1f,
            ),
        )

        fun translation(v: Vec3): Mat4 = Mat4(
            floatArrayOf(
                1f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f,
                0f, 0f, 1f, 0f,
                v.x, v.y, v.z, 1f,
            ),
        )

        fun scale(x: Float, y: Float, z: Float): Mat4 = Mat4(
            floatArrayOf(
                x, 0f, 0f, 0f,
                0f, y, 0f, 0f,
                0f, 0f, z, 0f,
                0f, 0f, 0f, 1f,
            ),
        )

        fun rotation(q: Quat): Mat4 {
            val n = q.normalized()
            val x = n.x
            val y = n.y
            val z = n.z
            val w = n.w

            val m00 = 1f - 2f * (y * y + z * z)
            val m01 = 2f * (x * y - z * w)
            val m02 = 2f * (x * z + y * w)
            val m10 = 2f * (x * y + z * w)
            val m11 = 1f - 2f * (x * x + z * z)
            val m12 = 2f * (y * z - x * w)
            val m20 = 2f * (x * z - y * w)
            val m21 = 2f * (y * z + x * w)
            val m22 = 1f - 2f * (x * x + y * y)

            return Mat4(
                floatArrayOf(
                    m00, m10, m20, 0f,
                    m01, m11, m21, 0f,
                    m02, m12, m22, 0f,
                    0f, 0f, 0f, 1f,
                ),
            )
        }

        fun perspective(fovYRadians: Float, aspect: Float, near: Float, far: Float): Mat4 {
            val f = 1f / kotlin.math.tan(fovYRadians / 2f)
            return Mat4(
                floatArrayOf(
                    f / aspect, 0f, 0f, 0f,
                    0f, f, 0f, 0f,
                    0f, 0f, (far + near) / (near - far), -1f,
                    0f, 0f, 2f * far * near / (near - far), 0f,
                ),
            )
        }
    }
}
