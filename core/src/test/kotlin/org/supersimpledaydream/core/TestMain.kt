package org.supersimpledaydream.core

import org.supersimpledaydream.core.daydream.runDaydreamControllerHubTests
import org.supersimpledaydream.core.daydream.runDaydreamInputAdapterTests
import org.supersimpledaydream.core.daydream.runDaydreamPacketTests
import org.supersimpledaydream.core.display.runDisplaySettingsTests
import org.supersimpledaydream.core.input.runControllerSessionTests
import org.supersimpledaydream.core.input.runInputMapperTests
import org.supersimpledaydream.core.input.runOpenXrPathsTests
import org.supersimpledaydream.core.math.runQuatTests
import org.supersimpledaydream.core.settings.runAppSettingsTests
import org.supersimpledaydream.core.shell.runRunningAppStackTests
import org.supersimpledaydream.core.tracking.runRecenterableTrackingTests

fun main() {
    println("Running core tests")
    runDaydreamPacketTests()
    runDaydreamInputAdapterTests()
    runDaydreamControllerHubTests()
    runInputMapperTests()
    runControllerSessionTests()
    runOpenXrPathsTests()
    runQuatTests()
    runDisplaySettingsTests()
    runAppSettingsTests()
    runRunningAppStackTests()
    runRecenterableTrackingTests()
    println("All core tests passed")
}
