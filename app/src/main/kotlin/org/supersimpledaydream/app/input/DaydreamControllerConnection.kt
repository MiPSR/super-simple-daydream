package org.supersimpledaydream.app.input

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.util.Log
import org.supersimpledaydream.core.daydream.DaydreamPacket
import org.supersimpledaydream.core.daydream.DaydreamUuids
import java.util.UUID

/** One bonded Daydream controller and its GATT connection. */
@SuppressLint("MissingPermission")
class DaydreamControllerConnection(
    private val context: Context,
    val device: BluetoothDevice,
    private val listener: Listener,
) {
    interface Listener {
        fun onConnected()
        fun onDisconnected()
        fun onPacket(packet: DaydreamPacket)
        fun onBatteryMillivolts(millivolts: Int)
    }

    private var gatt: BluetoothGatt? = null
    private var controlCharacteristic: BluetoothGattCharacteristic? = null
    private var connected = false

    val address: String get() = device.address

    /** True once the GATT layer reports the link up, until it goes down. */
    val isConnected: Boolean get() = connected

    fun connect() {
        if (gatt != null) return
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    fun recenter() = writeControl(DaydreamUuids.CONTROL_RECENTER)

    fun disconnect() {
        connected = false
        writeControl(DaydreamUuids.CONTROL_DISCONNECT)
        gatt?.close()
        gatt = null
    }

    private fun writeControl(value: Byte) {
        val gatt = gatt ?: return
        val characteristic = controlCharacteristic ?: return
        write(gatt, characteristic, byteArrayOf(value))
    }

    private fun write(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(characteristic, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        } else {
            @Suppress("DEPRECATION")
            characteristic.value = value
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(characteristic)
        }
    }

    private fun enableNotifications(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
    ) {
        gatt.setCharacteristicNotification(characteristic, true)
        val descriptor = characteristic.getDescriptor(CLIENT_CHARACTERISTIC_CONFIG) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        } else {
            @Suppress("DEPRECATION")
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            gatt.writeDescriptor(descriptor)
        }
    }

    private fun handleValue(uuid: UUID, value: ByteArray) {
        when (uuid) {
            DaydreamUuids.DATA_NOTIFICATION -> {
                NativeDaydream.push(value)
                runCatching { DaydreamPacket.parse(value) }
                    .onSuccess(listener::onPacket)
                    .onFailure { Log.w(TAG, "Malformed Daydream packet", it) }
            }

            DaydreamUuids.BATTERY_MILLIVOLTS ->
                parseBatteryMillivolts(value)?.let(listener::onBatteryMillivolts)
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            Log.i(TAG, "Connection state $newState (status $status) for ${device.address}")
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> gatt.discoverServices()
                BluetoothProfile.STATE_DISCONNECTED -> {
                    connected = false
                    gatt.close()
                    this@DaydreamControllerConnection.gatt = null
                    listener.onDisconnected()
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.w(TAG, "Service discovery failed: $status")
                return
            }
            val service = gatt.getService(DaydreamUuids.SERVICE) ?: run {
                Log.w(TAG, "Daydream service not found")
                return
            }

            controlCharacteristic = service.getCharacteristic(DaydreamUuids.CONTROL)
            service.getCharacteristic(DaydreamUuids.DATA_NOTIFICATION)?.let {
                enableNotifications(gatt, it)
            }
            service.getCharacteristic(DaydreamUuids.BATTERY_MILLIVOLTS)?.let { battery ->
                if (battery.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) {
                    enableNotifications(gatt, battery)
                } else {
                    gatt.readCharacteristic(battery)
                }
            }

            connected = true
            listener.onConnected()
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            handleValue(characteristic.uuid, value)
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            handleValue(characteristic.uuid, characteristic.value ?: return)
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) handleValue(characteristic.uuid, value)
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            if (status == BluetoothGatt.GATT_SUCCESS) {
                handleValue(characteristic.uuid, characteristic.value ?: return)
            }
        }
    }

    companion object {
        private const val TAG = "DaydreamController"
        private val CLIENT_CHARACTERISTIC_CONFIG: UUID =
            UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        /**
         * The battery characteristic is documented as millivolts but the exact
         * encoding is not confirmed on hardware yet. Assume little-endian u16.
         */
        fun parseBatteryMillivolts(value: ByteArray): Int? = when {
            value.size >= 2 -> (value[0].toInt() and 0xFF) or ((value[1].toInt() and 0xFF) shl 8)
            value.isNotEmpty() -> value[0].toInt() and 0xFF
            else -> null
        }
    }
}
