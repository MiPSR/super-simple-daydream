package org.supersimpledaydream.core.display

import kotlin.math.roundToInt

enum class Eye { LEFT, RIGHT }

data class Viewport(val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * Panel usage and IPD, the two priority display settings.
 *
 * The panel is split into two eye viewports side by side. Usage percentages
 * crop the whole used area symmetrically and the remaining area is centered.
 */
data class DisplaySettings(
    val panelWidth: Int,
    val panelHeight: Int,
    val horizontalUsage: Float = 1f,
    val verticalUsage: Float = 1f,
    val ipdMeters: Float = 0.064f,
) {
    init {
        require(panelWidth > 0 && panelHeight > 0) { "panel size must be positive" }
        require(horizontalUsage in MIN_USAGE..1f) { "horizontal usage out of range" }
        require(verticalUsage in MIN_USAGE..1f) { "vertical usage out of range" }
        require(ipdMeters >= 0f) { "IPD must not be negative" }
    }

    val usedWidth: Int
        get() = (panelWidth * horizontalUsage).roundToInt().coerceIn(1, panelWidth)

    val usedHeight: Int
        get() = (panelHeight * verticalUsage).roundToInt().coerceIn(1, panelHeight)

    val leftMargin: Int get() = (panelWidth - usedWidth) / 2
    val topMargin: Int get() = (panelHeight - usedHeight) / 2

    fun viewport(eye: Eye): Viewport {
        val eyeWidth = usedWidth / 2
        return when (eye) {
            Eye.LEFT -> Viewport(leftMargin, topMargin, eyeWidth, usedHeight)
            Eye.RIGHT -> Viewport(leftMargin + eyeWidth, topMargin, usedWidth - eyeWidth, usedHeight)
        }
    }

    /** Camera offset from the head center, in meters, along +X (right). */
    fun eyeOffsetMeters(eye: Eye): Float = when (eye) {
        Eye.LEFT -> -ipdMeters / 2f
        Eye.RIGHT -> ipdMeters / 2f
    }

    companion object {
        const val MIN_USAGE = 0.1f
    }
}
