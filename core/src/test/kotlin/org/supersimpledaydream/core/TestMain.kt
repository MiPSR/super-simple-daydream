package org.supersimpledaydream.core

import org.supersimpledaydream.core.daydream.runDaydreamPacketTests
import org.supersimpledaydream.core.display.runDisplaySettingsTests
import org.supersimpledaydream.core.input.runInputMapperTests
import org.supersimpledaydream.core.math.runQuatTests
import org.supersimpledaydream.core.tracking.runRecenterableTrackingTests

fun main() {
    println("Running core tests")
    runDaydreamPacketTests()
    runInputMapperTests()
    runQuatTests()
    runDisplaySettingsTests()
    runRecenterableTrackingTests()
    println("All core tests passed")
}
