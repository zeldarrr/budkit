@file:Suppress("unused", "UNUSED_PARAMETER")

package android.bluetooth.le

import android.bluetooth.BluetoothDevice
import me.kavishdevar.librepods.simulation.SimulatedTime
import kotlin.time.Duration.Companion.milliseconds

// What the app uses of these classes, see SystemClock in `android/os`.

class ScanRecord(private val appleData: ByteArray?) {
    fun getManufacturerSpecificData(manufacturerId: Int): ByteArray? = appleData.takeIf { manufacturerId == 0x004C }
}

class ScanResult(val device: BluetoothDevice, val scanRecord: ScanRecord?, val rssi: Int)

class ScanSettings(val scanMode: Int, val reportDelay: Long) {
    class Builder {
        private var scanMode = 0
        private var reportDelay = 0L

        fun setScanMode(scanMode: Int) = apply { this.scanMode = scanMode }
        fun setReportDelay(reportDelay: Long) = apply { this.reportDelay = reportDelay }
        fun setMatchMode(matchMode: Int) = this
        fun setCallbackType(callbackType: Int) = this
        fun setNumOfMatches(numOfMatches: Int) = this
        fun build() = ScanSettings(scanMode, reportDelay)
    }
}

class ScanFilter {
    class Builder {
        fun setManufacturerData(manufacturerId: Int, data: ByteArray, mask: ByteArray) = this
        fun build() = ScanFilter()
    }
}

/** With a delay, Android keeps the results until it's over, and for 5 seconds at least, unless the app asks for them. */
class BluetoothLeScanner {
    lateinit var time: SimulatedTime

    /** null while nothing is listened to. */
    var settings: ScanSettings? = null
        private set
    var startCount = 0
        private set

    /** What Android answers to the next attempts. */
    val refusals = ArrayDeque<Exception>()

    private var callback: ScanCallback? = null
    private var waiting = mutableListOf<ScanResult>()

    fun startScan(filters: List<ScanFilter>, settings: ScanSettings, callback: ScanCallback) {
        startCount++
        refusals.removeFirstOrNull()?.let { throw it }
        check(this.callback == null) { "already scanning" }
        this.callback = callback
        this.settings = settings
        if (settings.reportDelay > 0) deliverRegularly(settings)
    }

    fun stopScan(callback: ScanCallback) {
        this.callback = null
        settings = null
        waiting.clear()
    }

    fun flushPendingScanResults(callback: ScanCallback) = deliver()

    /** Android stops by itself. */
    fun fail(errorCode: Int) {
        val callback = callback
        settings = null
        this.callback = null
        callback?.onScanFailed(errorCode)
    }

    fun receive(vararg results: ScanResult) {
        val settings = settings ?: return
        if (settings.reportDelay == 0L) results.forEach { callback?.onScanResult(1, it) } else waiting += results
    }

    private fun deliverRegularly(settings: ScanSettings) {
        time.schedule(settings.reportDelay.coerceAtLeast(5_000).milliseconds) {
            if (this.settings !== settings) return@schedule
            deliver()
            deliverRegularly(settings)
        }
    }

    fun deliver() {
        val results = waiting
        waiting = mutableListOf()
        if (results.isNotEmpty()) callback?.onBatchScanResults(results)
    }
}
