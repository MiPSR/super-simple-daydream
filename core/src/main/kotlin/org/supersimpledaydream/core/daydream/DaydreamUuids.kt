package org.supersimpledaydream.core.daydream

import java.util.UUID

/**
 * GATT identifiers used by the Google Daydream controller (Paprika).
 *
 * The controller is a BLE peripheral. The host (our app) is the central and must
 * bond with the controller before pose notifications are delivered on newer
 * firmware.
 */
object DaydreamUuids {
    val SERVICE: UUID = UUID.fromString("0000fe55-0000-1000-8000-00805f9b34fb")
    val DATA_NOTIFICATION: UUID = UUID.fromString("00000001-1000-1000-8000-00805f9b34fb")
    val CONTROL: UUID = UUID.fromString("00000002-1000-1000-8000-00805f9b34fb")
    val BATTERY_MILLIVOLTS: UUID = UUID.fromString("00000003-1000-1000-8000-00805f9b34fb")

    /** Write to [CONTROL] to ask the controller to recenter its fusion. */
    const val CONTROL_RECENTER: Byte = 0x00

    /** Write to [CONTROL] before disconnecting so the controller sleeps. */
    const val CONTROL_DISCONNECT: Byte = 0x01
}
