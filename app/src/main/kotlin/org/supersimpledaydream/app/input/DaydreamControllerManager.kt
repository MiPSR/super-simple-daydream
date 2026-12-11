package org.supersimpledaydream.app.input

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import org.supersimpledaydream.core.daydream.DaydreamPacket
import org.supersimpledaydream.core.daydream.DaydreamUuids

/**
 * Scans for, bonds with and owns up to two Daydream controllers.
 *
 * No root is involved: this is a normal BLE central role.
 */
@SuppressLint("MissingPermission")
class DaydreamControllerManager(
    private val context: Context,
    private val listener: Listener,
) {
    interface Listener {
        fun onControllersChanged(controllers: List<ControllerState>)
    }

    enum class Hand { LEFT, RIGHT, UNASSIGNED }

    data class ControllerState(
        val address: String,
        val hand: Hand,
        val connected: Boolean = false,
        val packet: DaydreamPacket? = null,
        val batteryMillivolts: Int? = null,
    )

    private val bluetoothManager = context.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter
    private val states = LinkedHashMap<String, ControllerState>()
    private val connections = LinkedHashMap<String, DaydreamControllerConnection>()
    private val knownDevices = LinkedHashMap<String, BluetoothDevice>()
    private val suppressed = LinkedHashSet<String>()
    private var scanning = false
    private var bondReceiverRegistered = false
    private var adapterReceiverRegistered = false

    /** Reconnect backoff state per controller address. */
    private val reconnectAttempts = HashMap<String, Int>()
    private val pendingReconnects = HashMap<String, Runnable>()

    fun start() {
        val adapter = adapter ?: return
        if (!adapter.isEnabled) {
            Log.w(TAG, "Bluetooth is disabled")
        }
        registerBondReceiver()
        registerAdapterReceiver()
        startScan()
    }

    fun stop() {
        cancelAllReconnects()
        stopScan()
        unregisterBondReceiver()
        unregisterAdapterReceiver()
        connections.values.toList().forEach { it.disconnect() }
        connections.clear()
    }

    fun recenter(address: String) = connections[address]?.recenter()

    fun recenterAll() = connections.values.forEach { it.recenter() }

    fun disconnect(address: String) {
        suppressed += address
        connections.remove(address)?.disconnect()
        updateState(address) { it.copy(connected = false, packet = null) }
    }

    fun reconnect(address: String) {
        suppressed -= address
        knownDevices[address]?.let { connect(it) }
    }

    fun assignHand(address: String, hand: Hand) {
        updateState(address) { it.copy(hand = hand) }
    }

    private fun startScan() {
        val scanner = adapter?.bluetoothLeScanner ?: return
        if (scanning) return

        val filters = listOf(
            ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(DaydreamUuids.SERVICE))
                .build(),
        )
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        scanner.startScan(filters, settings, scanCallback)
        scanning = true
    }

    private fun stopScan() {
        if (!scanning) return
        adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        scanning = false
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            knownDevices[device.address] = device
            if (device.address in suppressed) return
            if (connections.containsKey(device.address)) return
            if (connections.size >= MAX_CONTROLLERS) {
                stopScan()
                return
            }
            Log.i(TAG, "Found Daydream controller ${device.address}")
            connect(device)
        }

        override fun onScanFailed(errorCode: Int) {
            Log.w(TAG, "BLE scan failed: $errorCode")
            scanning = false
        }
    }

    private fun connect(device: BluetoothDevice) {
        val connection = connections.getOrPut(device.address) {
            DaydreamControllerConnection(context, device, connectionListener(device.address))
        }
        updateState(device.address) {
            it.copy(hand = if (it.hand == Hand.UNASSIGNED) nextHand() else it.hand)
        }

        if (device.bondState == BluetoothDevice.BOND_BONDED) {
            connection.connect()
        } else {
            Log.i(TAG, "Bonding with ${device.address}")
            device.createBond()
        }
    }

    private fun connectionListener(address: String) = object : DaydreamControllerConnection.Listener {
        override fun onConnected() {
            reconnectAttempts.remove(address)
            cancelReconnect(address)
            updateState(address) { it.copy(connected = true) }
        }

        override fun onDisconnected() {
            updateState(address) { it.copy(connected = false) }
            if (address in suppressed) return
            // Controllers sleep when idle and drop without warning; keep
            // trying forever with a capped backoff, and let the scan catch
            // the controller again once it wakes up and advertises.
            scheduleReconnect(address)
            startScan()
        }

        override fun onPacket(packet: DaydreamPacket) = updateState(address) { it.copy(packet = packet) }
        override fun onBatteryMillivolts(millivolts: Int) =
            updateState(address) { it.copy(batteryMillivolts = millivolts) }
    }

    private fun scheduleReconnect(address: String) {
        cancelReconnect(address)
        val attempt = reconnectAttempts.getOrDefault(address, 0)
        reconnectAttempts[address] = attempt + 1
        val delayMillis = (1000L shl attempt.coerceAtMost(5)).coerceAtMost(MAX_RECONNECT_DELAY_MILLIS)
        Log.i(TAG, "Reconnecting to $address in ${delayMillis}ms (attempt ${attempt + 1})")
        val runnable = Runnable { tryReconnect(address) }
        pendingReconnects[address] = runnable
        mainHandler.postDelayed(runnable, delayMillis)
    }

    private fun cancelReconnect(address: String) {
        pendingReconnects.remove(address)?.let { mainHandler.removeCallbacks(it) }
    }

    private fun cancelAllReconnects() {
        pendingReconnects.values.forEach { mainHandler.removeCallbacks(it) }
        pendingReconnects.clear()
        reconnectAttempts.clear()
    }

    private fun tryReconnect(address: String) {
        pendingReconnects.remove(address)
        if (address in suppressed) return
        val connection = connections[address]
        if (connection == null || connection.isConnected) return
        if (adapter?.isEnabled != true) {
            // The adapter state receiver restarts everything when
            // Bluetooth comes back.
            return
        }
        connection.connect()
    }

    private fun registerAdapterReceiver() {
        if (adapterReceiverRegistered) return
        val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(adapterReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(adapterReceiver, filter)
        }
        adapterReceiverRegistered = true
    }

    private fun unregisterAdapterReceiver() {
        if (!adapterReceiverRegistered) return
        context.unregisterReceiver(adapterReceiver)
        adapterReceiverRegistered = false
    }

    private val adapterReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                BluetoothAdapter.STATE_ON -> {
                    cancelAllReconnects()
                    connections.keys.toList().forEach { scheduleReconnect(it) }
                    startScan()
                }
                BluetoothAdapter.STATE_OFF -> cancelAllReconnects()
            }
        }
    }

    private fun nextHand(): Hand = when {
        states.values.none { it.hand == Hand.RIGHT } -> Hand.RIGHT
        states.values.none { it.hand == Hand.LEFT } -> Hand.LEFT
        else -> Hand.UNASSIGNED
    }

    private fun updateState(address: String, transform: (ControllerState) -> ControllerState) {
        val current = states[address] ?: ControllerState(address, Hand.UNASSIGNED)
        states[address] = transform(current)
        listener.onControllersChanged(states.values.toList())
    }

    private fun registerBondReceiver() {
        if (bondReceiverRegistered) return
        val filter = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(bondReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(bondReceiver, filter)
        }
        bondReceiverRegistered = true
    }

    private fun unregisterBondReceiver() {
        if (!bondReceiverRegistered) return
        context.unregisterReceiver(bondReceiver)
        bondReceiverRegistered = false
    }

    private val bondReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != BluetoothDevice.ACTION_BOND_STATE_CHANGED) return
            val device = intent.bluetoothDevice() ?: return
            val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
            if (bondState == BluetoothDevice.BOND_BONDED) connect(device)
        }
    }

    private fun Intent.bluetoothDevice(): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }

    companion object {
        private const val TAG = "DaydreamManager"
        private const val MAX_CONTROLLERS = 2
        private const val MAX_RECONNECT_DELAY_MILLIS = 30_000L
        private val mainHandler = Handler(Looper.getMainLooper())
    }
}
