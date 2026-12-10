package org.supersimpledaydream.core.display

private fun assertEq(expected: Int, actual: Int, message: String) {
    if (expected != actual) throw AssertionError("$message: expected $expected, got $actual")
}

private fun assertClose(expected: Float, actual: Float, message: String, tolerance: Float = 1e-5f) {
    if (kotlin.math.abs(expected - actual) > tolerance) {
        throw AssertionError("$message: expected $expected, got $actual")
    }
}

private fun assertTrue(condition: Boolean, message: String) {
    if (!condition) throw AssertionError(message)
}

fun runDisplaySettingsTests() {
    fullPanelSplitsEvenly()
    centeredCrop()
    oddWidthKeepsAllPixels()
    ipdOffsets()
    rejectsInvalidUsage()
    refreshRateUsesRealModes()
    println("  display: 6 tests passed")
}

private fun fullPanelSplitsEvenly() {
    val settings = DisplaySettings(panelWidth = 2880, panelHeight = 1600)
    val left = settings.viewport(Eye.LEFT)
    val right = settings.viewport(Eye.RIGHT)
    assertEq(0, left.x, "left x")
    assertEq(0, left.y, "left y")
    assertEq(1440, left.width, "left width")
    assertEq(1600, left.height, "left height")
    assertEq(1440, right.x, "right x")
    assertEq(1440, right.width, "right width")
}

private fun centeredCrop() {
    val settings = DisplaySettings(
        panelWidth = 2880,
        panelHeight = 1600,
        horizontalUsage = 0.5f,
        verticalUsage = 0.5f,
    )
    val left = settings.viewport(Eye.LEFT)
    val right = settings.viewport(Eye.RIGHT)
    assertEq(720, left.x, "left margin")
    assertEq(400, left.y, "top margin")
    assertEq(720, left.width, "left width")
    assertEq(800, left.height, "left height")
    assertEq(1440, right.x, "right x")
    assertEq(720, right.width, "right width")
}

private fun oddWidthKeepsAllPixels() {
    val settings = DisplaySettings(panelWidth = 2881, panelHeight = 1601)
    val left = settings.viewport(Eye.LEFT)
    val right = settings.viewport(Eye.RIGHT)
    assertEq(1440, left.width, "floor half")
    assertEq(1441, right.width, "remaining half")
    assertEq(1440, right.x, "right offset")
    assertEq(2881, left.width + right.width, "no pixel lost")
}

private fun ipdOffsets() {
    val settings = DisplaySettings(panelWidth = 1920, panelHeight = 1080, ipdMeters = 0.064f)
    assertClose(-0.032f, settings.eyeOffsetMeters(Eye.LEFT), "left eye offset")
    assertClose(0.032f, settings.eyeOffsetMeters(Eye.RIGHT), "right eye offset")

    val zeroIpd = settings.copy(ipdMeters = 0f)
    assertClose(0f, zeroIpd.eyeOffsetMeters(Eye.LEFT), "zero IPD")
}

private fun rejectsInvalidUsage() {
    val thrown = try {
        DisplaySettings(panelWidth = 100, panelHeight = 100, horizontalUsage = 0.05f)
        false
    } catch (_: IllegalArgumentException) {
        true
    }
    assertTrue(thrown, "usage below minimum rejected")

    val negativeIpd = try {
        DisplaySettings(panelWidth = 100, panelHeight = 100, ipdMeters = -1f)
        false
    } catch (_: IllegalArgumentException) {
        true
    }
    assertTrue(negativeIpd, "negative IPD rejected")
}

private fun refreshRateUsesRealModes() {
    val cappedTo60 = RefreshRateSelection(availableRatesHz = listOf(60f), currentRateHz = 60f)
    assertClose(60f, cappedTo60.effectiveRateHz, "no request uses current")
    assertClose(60f, cappedTo60.copy(requestedRateHz = 72f).effectiveRateHz, "72 snapped to 60")

    val multiple = RefreshRateSelection(availableRatesHz = listOf(60f, 90f), currentRateHz = 60f)
    assertClose(60f, multiple.copy(requestedRateHz = 72f).effectiveRateHz, "72 snaps to nearest")
    assertClose(90f, multiple.copy(requestedRateHz = 90f).effectiveRateHz, "exact rate")
    assertClose(60f, multiple.copy(availableRatesHz = emptyList(), requestedRateHz = 72f).effectiveRateHz, "unknown modes keep current")
}
