package org.supersimpledaydream.core.shell

private fun assertTrue(condition: Boolean, message: String) {
    if (!condition) throw AssertionError(message)
}

fun runRunningAppStackTests() {
    tracksTheCurrentApp()
    relaunchMovesToTop()
    closingRevealsPrevious()
    println("  shell:   3 tests passed")
}

private fun tracksTheCurrentApp() {
    val stack = RunningAppStack()
    assertTrue(stack.current == null, "empty stack")
    stack.launched("a")
    assertTrue(stack.current == "a", "first app")
    stack.launched("b")
    assertTrue(stack.current == "b", "second app")
    assertTrue(stack.all == listOf("a", "b"), "order: ${stack.all}")
}

private fun relaunchMovesToTop() {
    val stack = RunningAppStack()
    stack.launched("a")
    stack.launched("b")
    stack.launched("a")
    assertTrue(stack.all == listOf("b", "a"), "no duplicates: ${stack.all}")
}

private fun closingRevealsPrevious() {
    val stack = RunningAppStack()
    stack.launched("a")
    stack.launched("b")
    stack.closed("b")
    assertTrue(stack.current == "a", "previous app is current")
    stack.clear()
    assertTrue(stack.current == null, "cleared")
}
