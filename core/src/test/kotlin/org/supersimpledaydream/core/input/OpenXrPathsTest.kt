package org.supersimpledaydream.core.input

private fun assertTrue(condition: Boolean, message: String) {
    if (!condition) throw AssertionError(message)
}

fun runOpenXrPathsTests() {
    everyActionHasAUniquePath()
    pathsMatchTheWiVrnConvention()
    println("  paths:   2 tests passed")
}

private fun everyActionHasAUniquePath() {
    val paths = VirtualAction.entries.map(OpenXrPaths::path)
    assertTrue(paths.toSet().size == paths.size, "all action paths are unique")
    assertTrue(paths.all { it.startsWith("/user/") }, "all paths are user paths")
}

private fun pathsMatchTheWiVrnConvention() {
    assertTrue(
        OpenXrPaths.path(VirtualAction.RIGHT_TRIGGER) == "/user/hand/right/input/trigger/value",
        "right trigger path",
    )
    assertTrue(
        OpenXrPaths.path(VirtualAction.GAMEPAD_LEFT_X) == "/user/gamepad/input/thumbstick_left/x",
        "gamepad stick path",
    )
    assertTrue(
        OpenXrPaths.path(VirtualAction.RIGHT_A) == "/user/hand/right/input/a/click",
        "right primary button path",
    )
}
