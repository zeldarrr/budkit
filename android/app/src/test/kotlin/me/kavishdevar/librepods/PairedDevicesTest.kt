package me.kavishdevar.librepods

import android.content.SharedPreferences
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.services.PairedDevices
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

class PairedDevicesTest {
    private val stored = mutableMapOf<String, Any?>()
    private var writes = 0

    private val editor: SharedPreferences.Editor by lazy {
        proxy { name, args ->
            when (name) {
                "clear" -> stored.clear()
                "putString" -> stored[args[0] as String] = args[1]
                "apply" -> { writes++; return@proxy null }
                else -> error(name)
            }
            editor
        }
    }
    private val devices = PairedDevices(proxy { name, _ ->
        when (name) {
            "edit" -> editor
            "getAll" -> stored.toMap()
            else -> error(name)
        }
    })

    private val pro = MacAddress("00:11:22:33:44:55")
    private val max = MacAddress("66:77:88:99:AA:BB")

    @Test
    fun `what is saved comes back, without what isn't paired anymore`() {
        devices.save(mapOf(pro to "Pro", max to "Max"))
        assertEquals(mapOf(pro to "Pro", max to "Max"), devices.load())

        devices.save(mapOf(max to "Max"))
        assertEquals(mapOf(max to "Max"), devices.load())

        devices.save(emptyMap())
        assertEquals(emptyMap<MacAddress, String>(), devices.load())
    }

    @Test
    fun `the same devices aren't written again`() {
        repeat(3) { devices.save(mapOf(pro to "Pro")) }
        assertEquals(1, writes)
    }

    @Test
    fun `what can't be read is left out`() {
        stored["not an address"] = "Pro"
        stored[max.value] = "Max"
        assertEquals(mapOf(max to "Max"), devices.load())
    }

    private inline fun <reified T> proxy(crossinline call: (String, Array<Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args -> call(method.name, args ?: emptyArray()) } as T
}
