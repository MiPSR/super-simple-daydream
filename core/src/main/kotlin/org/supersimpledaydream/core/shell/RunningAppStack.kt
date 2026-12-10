package org.supersimpledaydream.core.shell

/**
 * Tracks which VR app is running for the dock.
 *
 * Launching an app moves it to the top, closing it reveals the previous one.
 */
class RunningAppStack {
    private val stack = ArrayDeque<String>()

    val current: String? get() = stack.lastOrNull()

    val all: List<String> get() = stack.toList()

    fun launched(packageName: String) {
        stack.remove(packageName)
        stack.addLast(packageName)
    }

    fun closed(packageName: String) {
        stack.remove(packageName)
    }

    fun clear() = stack.clear()
}
