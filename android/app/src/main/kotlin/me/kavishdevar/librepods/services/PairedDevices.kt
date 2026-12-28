package me.kavishdevar.librepods.services

import android.content.SharedPreferences
import me.kavishdevar.librepods.core.bluetooth.MacAddress

/** The paired AirPods and their names, because Android doesn't tell them while Bluetooth is off. */
internal class PairedDevices(private val preferences: SharedPreferences) {
    fun load(): Map<MacAddress, String> = preferences.all.mapNotNull { (address, name) ->
        val mac = runCatching { MacAddress(address) }.getOrNull() ?: return@mapNotNull null
        mac to name.toString()
    }.toMap()

    fun save(names: Map<MacAddress, String>) {
        if (names == load()) return
        preferences.edit().apply {
            clear()
            names.forEach { (mac, name) -> putString(mac.value, name) }
        }.apply()
    }
}
