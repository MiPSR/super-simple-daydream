package org.supersimpledaydream.core.display

import kotlin.math.abs

/**
 * Refresh rate choice.
 *
 * There is deliberately no arbitrary default: when nothing is requested the
 * current panel rate is used, and a request is snapped to the nearest rate the
 * display actually reports. A 60 Hz-capped phone therefore stays at 60.
 */
data class RefreshRateSelection(
    val availableRatesHz: List<Float>,
    val currentRateHz: Float,
    val requestedRateHz: Float? = null,
) {
    init {
        require(currentRateHz > 0f) { "current refresh rate must be positive" }
    }

    val effectiveRateHz: Float
        get() = requestedRateHz?.let(::nearest) ?: currentRateHz

    fun nearest(target: Float): Float =
        availableRatesHz.minByOrNull { abs(it - target) } ?: currentRateHz
}
