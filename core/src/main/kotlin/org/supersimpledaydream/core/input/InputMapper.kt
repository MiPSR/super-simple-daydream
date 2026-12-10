package org.supersimpledaydream.core.input

/**
 * How one physical input is turned into a virtual action.
 *
 * [deadzone] is applied before scaling, and only to axis sources. It is
 * rescaled so the remaining range still reaches +/-1.
 */
data class Binding(
    val target: VirtualAction,
    val scale: Float = 1f,
    val offset: Float = 0f,
    val invert: Boolean = false,
    val deadzone: Float = 0f,
)

data class MappingProfile(
    val name: String,
    val bindings: Map<PhysicalInput, Binding>,
) {
    fun withBinding(source: PhysicalInput, binding: Binding): MappingProfile =
        copy(bindings = bindings + (source to binding))
}

/**
 * Applies a [MappingProfile] to a snapshot of physical input values.
 *
 * Button sources are 0 or 1. Axis sources are -1..1 (or 0..1 for triggers).
 * The output is a value per [VirtualAction]: buttons are 0 or 1, axes are
 * clamped to -1..1.
 */
class InputMapper(var profile: MappingProfile) {

    fun map(snapshot: Map<PhysicalInput, Float>): Map<VirtualAction, Float> {
        val axes = LinkedHashMap<VirtualAction, Float>()
        val buttons = LinkedHashMap<VirtualAction, Float>()

        for ((source, binding) in profile.bindings) {
            val raw = snapshot[source] ?: continue
            var value = if (binding.invert) -raw else raw
            value = applyDeadzone(value, binding.deadzone)
            value = (value * binding.scale + binding.offset).coerceIn(-1f, 1f)

            when (binding.target.kind) {
                VirtualAction.Kind.BUTTON -> {
                    val pressed = if (value >= BUTTON_THRESHOLD) 1f else 0f
                    buttons[binding.target] = maxOf(buttons[binding.target] ?: 0f, pressed)
                }

                VirtualAction.Kind.AXIS -> {
                    axes[binding.target] = ((axes[binding.target] ?: 0f) + value).coerceIn(-1f, 1f)
                }
            }
        }

        return axes + buttons
    }

    private fun applyDeadzone(value: Float, deadzone: Float): Float {
        if (deadzone <= 0f) return value
        val magnitude = kotlin.math.abs(value)
        if (magnitude <= deadzone) return 0f
        val sign = if (value < 0f) -1f else 1f
        return sign * ((magnitude - deadzone) / (1f - deadzone)).coerceIn(0f, 1f)
    }

    companion object {
        const val BUTTON_THRESHOLD = 0.5f
    }
}
