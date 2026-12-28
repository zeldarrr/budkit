package android.bluetooth

import android.bluetooth.le.BluetoothLeScanner
import android.os.ParcelUuid
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream

// What the app uses of these classes, see SystemClock in this folder. SimulatedAirPods is what is behind them.

/** A Bluetooth channel, from the side of the phone. */
interface SimulatedChannel : Closeable {
    val isConnected: Boolean
    val inputStream: InputStream
    val outputStream: OutputStream
    fun connect()
}

class BluetoothDevice(val address: String, val name: String?, val alias: String?, val open: (psm: Int) -> SimulatedChannel)

class BluetoothManager(val adapter: BluetoothAdapter)

class BluetoothAdapter {
    var isEnabled = true
    val bluetoothLeScanner = BluetoothLeScanner()

    @Suppress("unused", "UNUSED_PARAMETER")
    fun getProfileProxy(context: android.content.Context, listener: BluetoothProfile.ServiceListener, profile: Int) = false

    companion object {
        const val ACTION_STATE_CHANGED = "android.bluetooth.adapter.action.STATE_CHANGED"
        const val STATE_OFF = 10
        const val STATE_ON = 12
    }
}

/** With the constructor that the app looks for first. */
@Suppress("unused", "UNUSED_PARAMETER")
class BluetoothSocket(
    adapter: BluetoothAdapter, device: BluetoothDevice, type: Int, auth: Boolean, encrypt: Boolean, psm: Int, uuid: ParcelUuid
) : SimulatedChannel by device.open(psm)
