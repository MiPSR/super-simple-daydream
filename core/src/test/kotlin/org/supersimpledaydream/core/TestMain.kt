package org.supersimpledaydream.core

import org.supersimpledaydream.core.daydream.runDaydreamPacketTests
import org.supersimpledaydream.core.input.runInputMapperTests

fun main() {
    println("Running core tests")
    runDaydreamPacketTests()
    runInputMapperTests()
    println("All core tests passed")
}
