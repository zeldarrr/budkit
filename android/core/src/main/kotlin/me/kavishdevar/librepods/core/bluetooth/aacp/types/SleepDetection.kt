package me.kavishdevar.librepods.core.bluetooth.aacp.types

/**
 * Reads the payload of a sleep detection update.
 *
 * It isn't documented. These two were seen with AirPods Pro 3, the second one right after taking them off:
 * ```
 * 07 00 02 02 02 50 48 32 32
 * 07 00 02 00 00 50 48 00 00
 * ```
 * So after the length there's the number of AirPods, then a state for each, their battery levels, and a value that
 * follows the state. AirPods also send this when nobody is asleep: the state is 0 then.
 */
fun isAsleep(payload: ByteArray): Boolean {
    val count = payload.getOrNull(2)?.toInt() ?: return false
    if (count !in 1..2 || payload.size < 3 + count) return false
    return (3 until 3 + count).any { payload[it] != 0.toByte() }
}
