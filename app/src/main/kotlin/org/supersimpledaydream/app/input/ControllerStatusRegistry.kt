package org.supersimpledaydream.app.input

import org.supersimpledaydream.app.input.DaydreamControllerManager.ControllerState

/**
 * In-process snapshot of the connected controllers, shared between the
 * foreground input service and the launcher UI.
 */
object ControllerStatusRegistry {
    private val listeners = LinkedHashSet<(List<ControllerState>) -> Unit>()

    @Volatile
    var controllers: List<ControllerState> = emptyList()
        private set

    fun update(value: List<ControllerState>) {
        controllers = value
        listeners.toList().forEach { it(value) }
    }

    fun addListener(listener: (List<ControllerState>) -> Unit) {
        listeners += listener
        listener(controllers)
    }

    fun removeListener(listener: (List<ControllerState>) -> Unit) {
        listeners -= listener
    }
}
