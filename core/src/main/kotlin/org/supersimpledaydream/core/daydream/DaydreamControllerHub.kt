package org.supersimpledaydream.core.daydream

import org.supersimpledaydream.core.input.ControllerSession
import org.supersimpledaydream.core.input.DeviceSlot

/**
 * Assigns connected Daydream controllers (identified by Bluetooth address) to
 * left/right slots and feeds their packets into a [ControllerSession].
 */
class DaydreamControllerHub(private val session: ControllerSession) {
    private val assignments = LinkedHashMap<String, DeviceSlot>()

    fun assign(address: String, slot: DeviceSlot) {
        val previous = assignments.put(address, slot)
        if (previous != null && previous != slot) session.clear(previous)

        // One controller per slot: evict any other controller holding it.
        val other = assignments.entries.firstOrNull { it.key != address && it.value == slot }
        if (other != null) {
            assignments.remove(other.key)
            session.clear(slot)
        }
    }

    fun slotOf(address: String): DeviceSlot? = assignments[address]

    fun onPacket(address: String, packet: DaydreamPacket) {
        val slot = assignments[address] ?: return
        session.update(slot, DaydreamInputAdapter.snapshot(packet, slot))
    }

    fun onDisconnected(address: String) {
        val slot = assignments.remove(address) ?: return
        session.clear(slot)
    }
}
