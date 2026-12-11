package org.supersimpledaydream.app.overlay

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import org.supersimpledaydream.app.input.NativeDaydream
import org.supersimpledaydream.app.shell.VrShellActivity

/**
 * The in-VR dock drawn on top of running VR apps.
 *
 * A second OpenXR session (XR_EXTX_overlay) in our own process, served by
 * the same out-of-process runtime that hosts the streamed app. The dock
 * image is rendered here with Canvas and pushed to the native layer; the
 * native side hit-tests the aim ray and reports clicks.
 */
class OverlayController(private val context: Context) {
    private var started = false

    /** Button order matches [DOCK_REGIONS]. */
    private val buttons = listOf(
        DockButton("Recenter", "\u21BB"),
        DockButton("Close app", "\u2715"),
        DockButton("Settings", "\u2699"),
    )

    fun start() {
        if (started) return
        started = true
        nativeStart(context)
        pushDock()
        nativeSetVisible(false)
    }

    fun stop() {
        if (!started) return
        started = false
        nativeStop()
    }

    fun setVisible(visible: Boolean) {
        if (started) nativeSetVisible(visible)
    }

    /** Called from the native frame loop on a trigger click. */
    @Suppress("unused")
    fun onDockClick(region: Int) {
        when (region) {
            REGION_RECENTER -> NativeDaydream.recenter()
            REGION_CLOSE -> {
                // The stream keeps its task alive in the background; the
                // shell takes the foreground back and the client's
                // session stops rendering until it is launched again.
                val shell = Intent(context, VrShellActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(shell)
            }
            REGION_SETTINGS -> {
                // Placeholder until the settings window exists in VR.
            }
        }
    }

    private fun pushDock() {
        val bitmap = Bitmap.createBitmap(DOCK_WIDTH_PX, DOCK_HEIGHT_PX, Bitmap.Config.ARGB_8888)
        renderDock(Canvas(bitmap))
        val pixels = IntArray(DOCK_WIDTH_PX * DOCK_HEIGHT_PX)
        bitmap.getPixels(pixels, 0, DOCK_WIDTH_PX, 0, 0, DOCK_WIDTH_PX, DOCK_HEIGHT_PX)
        nativeSetDockBitmap(DOCK_WIDTH_PX, DOCK_HEIGHT_PX, pixels)
        nativeSetDockRegions(DOCK_REGIONS)
        bitmap.recycle()
    }

    /**
     * A dark rounded bar with three round buttons, Quest 1 style: rounded
     * icons, no title bar, labels under the glyphs.
     */
    private fun renderDock(canvas: Canvas) {
        val w = DOCK_WIDTH_PX.toFloat()
        val h = DOCK_HEIGHT_PX.toFloat()
        val radius = h * 0.35f

        val background = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(216, 24, 26, 32)
        }
        canvas.drawRoundRect(RectF(8f, 8f, w - 8f, h - 8f), radius, radius, background)

        val buttonRadius = h * 0.30f
        val centerY = h * 0.44f
        val columns = buttons.size
        for ((index, button) in buttons.withIndex()) {
            val cx = w * (index + 1f) / (columns + 1f)

            val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(230, 56, 60, 72)
            }
            canvas.drawCircle(cx, centerY, buttonRadius, icon)

            val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = buttonRadius * 1.1f
                textAlign = Paint.Align.CENTER
            }
            val glyphY = centerY - (glyph.ascent() + glyph.descent()) / 2f
            canvas.drawText(button.glyph, cx, glyphY, glyph)

            val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(210, 220, 224, 236)
                textSize = h * 0.11f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(button.label, cx, h * 0.86f, label)
        }
    }

    private data class DockButton(val label: String, val glyph: String)

    private external fun nativeStart(context: Context)
    private external fun nativeStop()
    private external fun nativeSetVisible(visible: Boolean)
    private external fun nativeSetDockBitmap(width: Int, height: Int, pixels: IntArray)
    private external fun nativeSetDockRegions(regions: FloatArray)

    companion object {
        /** Must match the native swapchain. */
        const val DOCK_WIDTH_PX = 1024
        const val DOCK_HEIGHT_PX = 288

        const val REGION_RECENTER = 0
        const val REGION_CLOSE = 1
        const val REGION_SETTINGS = 2

        /**
         * Hit rectangles in normalized dock coordinates (u0, v0, u1, v1),
         * v measured from the top, one per button column at 1/4, 2/4 and
         * 3/4 of the bar. Keep in sync with [renderDock].
         */
        private val DOCK_REGIONS = floatArrayOf(
            0.25f - BUTTON_HALF, 0.05f, 0.25f + BUTTON_HALF, 0.95f,
            0.50f - BUTTON_HALF, 0.05f, 0.50f + BUTTON_HALF, 0.95f,
            0.75f - BUTTON_HALF, 0.05f, 0.75f + BUTTON_HALF, 0.95f,
        )
        private const val BUTTON_HALF = 0.09f

        init {
            System.loadLibrary("ssd_overlay")
        }
    }
}
