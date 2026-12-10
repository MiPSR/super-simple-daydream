package org.supersimpledaydream.core.input

/**
 * Merges the physical inputs of several devices into one virtual action state.
 *
 * Each slot has its own [MappingProfile]. Button actions OR together, axis
 * actions add up and clamp to -1..1.
 */
class ControllerSession(profiles: Map<DeviceSlot, MappingProfile> = emptyMap()) {
    private val mappers = LinkedHashMap<DeviceSlot, InputMapper>()
    private val snapshots = LinkedHashMap<DeviceSlot, Map<PhysicalInput, Float>>()

    init {
        profiles.forEach { (slot, profile) -> mappers[slot] = InputMapper(profile) }
    }

    fun setProfile(slot: DeviceSlot, profile: MappingProfile) {
        mappers[slot] = InputMapper(profile)
    }

    fun update(slot: DeviceSlot, snapshot: Map<PhysicalInput, Float>) {
        snapshots[slot] = snapshot
    }

    fun clear(slot: DeviceSlot) {
        snapshots.remove(slot)
    }

    fun actions(): Map<VirtualAction, Float> {
        val merged = LinkedHashMap<VirtualAction, Float>()
        for ((slot, snapshot) in snapshots) {
            val mapper = mappers[slot] ?: continue
            for ((action, value) in mapper.map(snapshot)) {
                val current = merged[action] ?: 0f
                merged[action] = when (action.kind) {
                    VirtualAction.Kind.BUTTON -> maxOf(current, value)
                    VirtualAction.Kind.AXIS -> (current + value).coerceIn(-1f, 1f)
                }
            }
        }
        return merged
    }
}
