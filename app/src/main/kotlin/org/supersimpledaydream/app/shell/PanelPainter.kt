package org.supersimpledaydream.app.shell

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import org.supersimpledaydream.core.shell.PanelLayout
import org.supersimpledaydream.core.shell.UiRect
import org.supersimpledaydream.core.tracking.LockState

/** Draws the launcher panel texture with Android Canvas. */
class PanelPainter(private val width: Int, private val height: Int) {
    private val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2141414.toInt() }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width * 0.003f
        color = 0xFF3C3C3C.toInt()
    }
    private val rowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF242424.toInt() }
    private val rowBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width * 0.002f
        color = 0xFF333333.toInt()
    }
    private val dockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0E0E0E.toInt() }
    private val buttonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2A2A2A.toInt() }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = height * 0.034f
        typeface = Typeface.create("sans", Typeface.NORMAL)
    }
    private val buttonTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = height * 0.026f
        typeface = Typeface.create("sans", Typeface.NORMAL)
    }
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFB0B0B0.toInt()
        textSize = height * 0.022f
        typeface = Typeface.create("sans", Typeface.NORMAL)
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun draw(
        layout: PanelLayout,
        lockState: LockState,
        icons: Map<String, Bitmap?> = emptyMap(),
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val radius = width * 0.035f

        canvas.drawRoundRect(
            layout.panel.left, layout.panel.top, layout.panel.right, layout.panel.bottom,
            radius, radius, panelPaint,
        )
        canvas.drawRoundRect(
            layout.panel.left, layout.panel.top, layout.panel.right, layout.panel.bottom,
            radius, radius, borderPaint,
        )

        canvas.drawText(
            "APPS",
            layout.panel.left + width * 0.04f,
            layout.panel.top + height * 0.055f,
            smallPaint,
        )
        val status = lockLabel(lockState)
        canvas.drawText(
            status,
            layout.panel.right - width * 0.04f - smallPaint.measureText(status),
            layout.panel.top + height * 0.055f,
            smallPaint,
        )

        layout.entries.forEach { entry ->
            val r = entry.rect
            val rowRadius = radius * 0.5f
            canvas.drawRoundRect(r.left, r.top, r.right, r.bottom, rowRadius, rowRadius, rowPaint)
            canvas.drawRoundRect(r.left, r.top, r.right, r.bottom, rowRadius, rowRadius, rowBorderPaint)

            var textLeft = r.left + width * 0.03f
            icons[entry.id]?.let { icon ->
                val iconSize = r.height * 0.7f
                val iconTop = r.top + (r.height - iconSize) / 2f
                canvas.drawBitmap(
                    icon,
                    null,
                    RectF(textLeft, iconTop, textLeft + iconSize, iconTop + iconSize),
                    iconPaint,
                )
                textLeft += iconSize + width * 0.02f
            }

            canvas.drawText(
                entry.label,
                textLeft,
                r.top + r.height / 2f - (textPaint.ascent() + textPaint.descent()) / 2f,
                textPaint,
            )
        }

        if (layout.entries.isNotEmpty()) {
            if (layout.canScrollUp) {
                canvas.drawText("▲", layout.panel.right - width * 0.06f, layout.entries.first().rect.top, smallPaint)
            }
            if (layout.canScrollDown) {
                canvas.drawText("▼", layout.panel.right - width * 0.06f, layout.dock.top - height * 0.01f, smallPaint)
            }
        }

        val dockRadius = radius * 0.6f
        canvas.drawRoundRect(
            layout.dock.left, layout.dock.top, layout.dock.right, layout.dock.bottom,
            dockRadius, dockRadius, dockPaint,
        )
        drawDockButton(canvas, layout.recenter, "Recenter")
        drawDockButton(canvas, layout.lock, if (lockState == LockState.UNLOCKED) "Lock" else "Locked")
        drawDockButton(canvas, layout.exit, "Exit")

        return bitmap
    }

    private fun drawDockButton(canvas: Canvas, rect: UiRect, label: String) {
        val radius = width * 0.02f
        canvas.drawRoundRect(rect.left, rect.top, rect.right, rect.bottom, radius, radius, buttonPaint)
        val x = rect.left + (rect.width - buttonTextPaint.measureText(label)) / 2f
        val y = rect.top + rect.height / 2f - (buttonTextPaint.ascent() + buttonTextPaint.descent()) / 2f
        canvas.drawText(label, x, y, buttonTextPaint)
    }

    private fun lockLabel(state: LockState): String = when (state) {
        LockState.UNLOCKED -> "LOCK: OFF"
        LockState.POSITION -> "LOCK: POSITION"
        LockState.POSITION_AND_ROTATION -> "LOCK: POSITION + ROTATION"
    }
}
