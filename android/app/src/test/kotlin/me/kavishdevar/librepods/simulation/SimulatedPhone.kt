package me.kavishdevar.librepods.simulation

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import org.junit.Assert.assertEquals
import org.junit.rules.ExternalResource
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration

/** The phone that the app runs on, for one test. It fails when something crashed in the background. */
class SimulatedPhone : ExternalResource() {
    val time = SimulatedTime()
    val bluetooth = BluetoothAdapter().also { it.bluetoothLeScanner.time = time }
    private val power = PowerManager()
    val context = object : Context() {}.also {
        it.services[BluetoothManager::class.java] = BluetoothManager(bluetooth)
        it.services[PowerManager::class.java] = power
    }
    private val airPods = CopyOnWriteArrayList<SimulatedAirPods>()

    override fun before() {
        current = this
    }

    fun airPods(configure: SimulatedAirPods.() -> Unit = {}) =
        SimulatedAirPods(this, address = "AC:BC:32:00:00:%02X".format(airPods.size + 1)).apply(configure).also { airPods += it }

    fun advance(by: Duration) = time.advance(by)

    fun turnScreen(isOn: Boolean) {
        power.isInteractive = isOn
        broadcast(if (isOn) Intent.ACTION_SCREEN_ON else Intent.ACTION_SCREEN_OFF)
    }

    fun turnBluetooth(isOn: Boolean) {
        bluetooth.isEnabled = isOn
        broadcast(BluetoothAdapter.ACTION_STATE_CHANGED, if (isOn) BluetoothAdapter.STATE_ON else BluetoothAdapter.STATE_OFF)
    }

    private fun broadcast(action: String, extra: Int = 0) {
        val intent = object : Intent() {
            override fun getAction() = action
            override fun getIntExtra(name: String?, defaultValue: Int) = extra
        }
        context.receivers.toList().forEach { it.onReceive(context, intent) }
        time.settle()
    }

    override fun after() {
        airPods.forEach { it.app.onConnectionLost() }
        time.settle()
        time.stop()
        current = null
        assertEquals(emptyList<Throwable>(), time.crashes)
    }

    companion object {
        @Volatile
        private var current: SimulatedPhone? = null

        val now: Duration
            get() = current?.time?.now ?: Duration.ZERO
    }
}
