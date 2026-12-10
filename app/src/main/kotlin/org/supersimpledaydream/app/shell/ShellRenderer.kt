package org.supersimpledaydream.app.shell

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import org.supersimpledaydream.core.display.DisplaySettings
import org.supersimpledaydream.core.display.Eye
import org.supersimpledaydream.core.math.Quat
import org.supersimpledaydream.core.math.Vec3
import org.supersimpledaydream.core.render.Mat4
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.tan

/**
 * Stereo environment plus a head-locked launcher panel.
 *
 * No lens distortion yet: the image is correct 3D but not pre-distorted for
 * the viewer lenses.
 */
class ShellRenderer : GLSurfaceView.Renderer {
    @Volatile var headQuat: Quat = Quat.IDENTITY
    @Volatile var cursorX: Float = 0.5f
    @Volatile var cursorY: Float = 0.5f
    @Volatile var panelBitmap: Bitmap? = null
    @Volatile var panelVersion: Int = 0
    @Volatile var ipdMeters: Float = 0.064f
    @Volatile var horizontalUsage: Float = 1f
    @Volatile var verticalUsage: Float = 1f

    private var surfaceWidth = 1
    private var surfaceHeight = 1
    private var backgroundProgram = 0
    private var panelProgram = 0
    private var quadBuffer = 0
    private var panelTexture = 0
    private var cursorTexture = 0
    private var uploadedPanelVersion = -1

    private val attribs = HashMap<String, Int>()
    private val uniforms = HashMap<String, Int>()
    private val headMat3 = FloatArray(9)

    private val quadVertices = floatArrayOf(
        -0.5f, -0.5f, 0f, 0f, 1f,
        0.5f, -0.5f, 0f, 1f, 1f,
        0.5f, 0.5f, 0f, 1f, 0f,
        -0.5f, -0.5f, 0f, 0f, 1f,
        0.5f, 0.5f, 0f, 1f, 0f,
        -0.5f, 0.5f, 0f, 0f, 0f,
    )

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        backgroundProgram = link(BACKGROUND_VERTEX, BACKGROUND_FRAGMENT)
        panelProgram = link(PANEL_VERTEX, PANEL_FRAGMENT)

        val buffers = IntArray(1)
        GLES20.glGenBuffers(1, buffers, 0)
        quadBuffer = buffers[0]
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadBuffer)
        val buffer = ByteBuffer
            .allocateDirect(quadVertices.size * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(quadVertices)
        buffer.position(0)
        GLES20.glBufferData(
            GLES20.GL_ARRAY_BUFFER,
            quadVertices.size * Float.SIZE_BYTES,
            buffer,
            GLES20.GL_STATIC_DRAW,
        )

        cursorTexture = createTexture(makeCursorBitmap(CURSOR_SIZE_PX))

        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, surfaceWidth, surfaceHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val bitmap = panelBitmap
        if (bitmap != null && panelVersion != uploadedPanelVersion) {
            if (panelTexture == 0) {
                panelTexture = createTexture(bitmap)
            } else {
                updateTexture(panelTexture, bitmap)
            }
            uploadedPanelVersion = panelVersion
        }

        updateHeadMatrix()

        val display = DisplaySettings(
            panelWidth = surfaceWidth,
            panelHeight = surfaceHeight,
            horizontalUsage = horizontalUsage,
            verticalUsage = verticalUsage,
            ipdMeters = ipdMeters,
        )

        for (eye in Eye.entries) {
            val viewport = display.viewport(eye)
            GLES20.glViewport(
                viewport.x,
                surfaceHeight - viewport.y - viewport.height,
                viewport.width,
                viewport.height,
            )
            val aspect = viewport.width.toFloat() / viewport.height
            val projection = Mat4.perspective(FOV_Y_RADIANS, aspect, 0.05f, 100f)
            val eyeOffset = display.eyeOffsetMeters(eye)

            drawBackground(aspect, eyeOffset)
            drawPanel(projection, eyeOffset)
            drawCursor(projection, eyeOffset)
        }
    }

    private fun updateHeadMatrix() {
        val m = Mat4.rotation(headQuat).values
        headMat3[0] = m[0]
        headMat3[1] = m[1]
        headMat3[2] = m[2]
        headMat3[3] = m[4]
        headMat3[4] = m[5]
        headMat3[5] = m[6]
        headMat3[6] = m[8]
        headMat3[7] = m[9]
        headMat3[8] = m[10]
    }

    private fun drawBackground(aspect: Float, eyeOffset: Float) {
        GLES20.glUseProgram(backgroundProgram)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glUniformMatrix3fv(uniform(backgroundProgram, "uHeadRot"), 1, false, headMat3, 0)
        GLES20.glUniform2f(
            uniform(backgroundProgram, "uTanHalfFov"),
            tan(FOV_Y_RADIANS / 2f) * aspect,
            tan(FOV_Y_RADIANS / 2f),
        )
        val eyeWorld = headQuat.rotate(Vec3(eyeOffset, 0f, 0f))
        GLES20.glUniform3f(
            uniform(backgroundProgram, "uEyeOffset"),
            eyeWorld.x,
            eyeWorld.y,
            eyeWorld.z,
        )
        bindQuad(backgroundProgram, withUv = false)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
    }

    private fun drawPanel(projection: Mat4, eyeOffset: Float) {
        if (panelTexture == 0) return
        GLES20.glEnable(GLES20.GL_BLEND)
        val mvp = projection *
            Mat4.translation(Vec3(-eyeOffset, 0f, 0f)) *
            Mat4.translation(Vec3(0f, 0f, -PANEL_DISTANCE)) *
            Mat4.scale(PANEL_WIDTH, PANEL_HEIGHT, 1f)
        drawTexturedQuad(mvp, panelTexture, floatArrayOf(1f, 1f, 1f, 1f))
    }

    private fun drawCursor(projection: Mat4, eyeOffset: Float) {
        val x = (cursorX - 0.5f) * PANEL_WIDTH
        val y = (0.5f - cursorY) * PANEL_HEIGHT
        val mvp = projection *
            Mat4.translation(Vec3(-eyeOffset, 0f, 0f)) *
            Mat4.translation(Vec3(0f, 0f, -PANEL_DISTANCE)) *
            Mat4.translation(Vec3(x, y, 0.004f)) *
            Mat4.scale(CURSOR_SIZE, CURSOR_SIZE, 1f)
        drawTexturedQuad(mvp, cursorTexture, floatArrayOf(0.30f, 0.64f, 1f, 0.9f))
    }

    private fun drawTexturedQuad(mvp: Mat4, texture: Int, tint: FloatArray) {
        GLES20.glUseProgram(panelProgram)
        GLES20.glUniformMatrix4fv(uniform(panelProgram, "uMvp"), 1, false, mvp.values, 0)
        GLES20.glUniform4fv(uniform(panelProgram, "uTint"), 1, tint, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLES20.glUniform1i(uniform(panelProgram, "uTexture"), 0)
        bindQuad(panelProgram, withUv = true)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
    }

    private fun bindQuad(program: Int, withUv: Boolean) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadBuffer)

        val position = attrib(program, "aPos")
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 3, GLES20.GL_FLOAT, false, STRIDE_BYTES, 0)

        if (withUv) {
            val uv = attrib(program, "aUv")
            GLES20.glEnableVertexAttribArray(uv)
            GLES20.glVertexAttribPointer(uv, 2, GLES20.GL_FLOAT, false, STRIDE_BYTES, 12)
        }
    }

    private fun attrib(program: Int, name: String): Int =
        attribs.getOrPut("$program:$name") { GLES20.glGetAttribLocation(program, name) }

    private fun uniform(program: Int, name: String): Int =
        uniforms.getOrPut("$program:$name") { GLES20.glGetUniformLocation(program, name) }

    private fun createTexture(bitmap: Bitmap): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        updateTexture(ids[0], bitmap)
        return ids[0]
    }

    private fun updateTexture(id: Int, bitmap: Bitmap) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
    }

    private fun makeCursorBitmap(size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawCircle(size / 2f, size / 2f, size / 2.2f, paint)
        return bitmap
    }

    private fun link(vertexSource: String, fragmentSource: String): Int {
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, compile(GLES20.GL_VERTEX_SHADER, vertexSource))
        GLES20.glAttachShader(program, compile(GLES20.GL_FRAGMENT_SHADER, fragmentSource))
        GLES20.glLinkProgram(program)

        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(program)
            GLES20.glDeleteProgram(program)
            throw IllegalStateException("Program link failed: $log")
        }
        return program
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)

        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw IllegalStateException("Shader compile failed: $log\n$source")
        }
        return shader
    }

    companion object {
        private const val STRIDE_BYTES = 5 * Float.SIZE_BYTES
        private val FOV_Y_RADIANS = (90.0 * PI / 180.0).toFloat()
        private const val PANEL_DISTANCE = 1.2f
        private const val PANEL_WIDTH = 1.0f
        private const val PANEL_HEIGHT = 1.0f
        private const val CURSOR_SIZE = 0.02f
        private const val CURSOR_SIZE_PX = 64

        private const val BACKGROUND_VERTEX = """
            attribute vec3 aPos;
            uniform mat3 uHeadRot;
            uniform vec2 uTanHalfFov;
            varying vec3 vDir;
            void main() {
                vec2 ndc = aPos.xy * 2.0;
                vDir = uHeadRot * vec3(ndc.x * uTanHalfFov.x, ndc.y * uTanHalfFov.y, -1.0);
                gl_Position = vec4(ndc, 0.0, 1.0);
            }
        """

        private const val BACKGROUND_FRAGMENT = """
            precision mediump float;
            varying vec3 vDir;
            uniform vec3 uEyeOffset;
            void main() {
                vec3 d = normalize(vDir);
                vec3 sky = mix(vec3(0.30, 0.30, 0.33), vec3(0.10, 0.10, 0.13), clamp(d.y, 0.0, 1.0));
                vec3 color = sky;
                if (d.y < -0.001) {
                    float t = (-1.6 - uEyeOffset.y) / d.y;
                    vec2 p = uEyeOffset.xz + d.xz * t;
                    vec2 cell = abs(fract(p * 2.0 + 0.5) - 0.5);
                    float dist = length(p);
                    float lineWidth = 0.015 + dist * 0.0015;
                    float line = 1.0 - smoothstep(0.0, lineWidth, min(cell.x, cell.y));
                    vec3 floorColor = mix(vec3(0.34, 0.34, 0.36), vec3(0.02), line);
                    float fade = exp(-dist * 0.02);
                    color = mix(vec3(0.16, 0.16, 0.18), floorColor, fade);
                }
                gl_FragColor = vec4(color, 1.0);
            }
        """

        private const val PANEL_VERTEX = """
            attribute vec3 aPos;
            attribute vec2 aUv;
            uniform mat4 uMvp;
            varying vec2 vUv;
            void main() {
                vUv = aUv;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val PANEL_FRAGMENT = """
            precision mediump float;
            varying vec2 vUv;
            uniform sampler2D uTexture;
            uniform vec4 uTint;
            void main() {
                vec4 c = texture2D(uTexture, vUv);
                gl_FragColor = c * uTint;
            }
        """
    }
}
