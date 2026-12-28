package android.os

import me.kavishdevar.librepods.simulation.SimulatedPhone
import java.util.UUID

// Unit tests get empty copies of the classes of Android, but use the ones that are in the tests first.

@Suppress("unused")
object SystemClock {
    @JvmStatic
    fun elapsedRealtime(): Long = SimulatedPhone.now.inWholeMilliseconds

    @JvmStatic
    fun uptimeMillis(): Long = SimulatedPhone.now.inWholeMilliseconds
}

@Suppress("unused")
data class ParcelUuid(val uuid: UUID) {
    companion object {
        @JvmStatic
        fun fromString(uuid: String) = ParcelUuid(UUID.fromString(uuid))
    }
}

class PowerManager {
    var isInteractive = true
}
