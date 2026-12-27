/*
    LibrePods - AirPods liberated from Apple’s ecosystem
    Copyright (C) 2025 LibrePods contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/

package me.kavishdevar.librepods.findmy

import me.kavishdevar.librepods.core.devices.AppleState
import me.kavishdevar.librepods.core.devices.Battery
import me.kavishdevar.librepods.core.devices.BatteryComponent
import me.kavishdevar.librepods.core.devices.BatteryStatus
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.DeviceComponent

enum class BudSide { LEFT, RIGHT }

enum class BudPlace {
    WORN,
    OUT,
    CASE,

    /** The other bud doesn't receive it anymore: it's too far, in the closed case, or its battery is empty. */
    UNREACHABLE
}

data class BudPlaces(val left: BudPlace, val right: BudPlace) {
    operator fun get(side: BudSide) = if (side == BudSide.LEFT) left else right
}

/** null for AirPods Max, and until AirPods told where the buds are. */
fun AppleState.budPlaces(): BudPlaces? {
    fun place(component: DeviceComponent, batteryComponent: BatteryComponent): BudPlace? {
        val status = componentState.find { it.component == component }?.status ?: return null
        val battery = battery.find { it.component == batteryComponent }
        return when {
            status == ComponentStatus.IN_CASE || battery?.isCharging == true -> BudPlace.CASE
            status == ComponentStatus.DISCONNECTED || battery?.status == BatteryStatus.DISCONNECTED -> BudPlace.UNREACHABLE
            status == ComponentStatus.IN_EAR -> BudPlace.WORN
            else -> BudPlace.OUT
        }
    }
    return BudPlaces(
        left = place(DeviceComponent.LEFT, BatteryComponent.LEFT) ?: return null,
        right = place(DeviceComponent.RIGHT, BatteryComponent.RIGHT) ?: return null
    )
}

private val Battery.isCharging: Boolean
    get() = status == BatteryStatus.CHARGING || status == BatteryStatus.OPTIMIZED_CHARGING

/**
 * Tells a bud that fell from one that was put away. AirPods don't say it, but someone who still wears the other bud and
 * moves away from it does: it was worn, it hasn't been in the case since, and the other one can't reach it anymore.
 */
class LostBudDetector {
    private class Bud {
        var place: BudPlace? = null

        /** Whether it was in an ear since it was last in the case. */
        var wasWorn = false
        var isReported = false
    }

    private val buds = BudSide.entries.associateWith { Bud() }

    /** The buds that just left an ear while the other one stays in. That's where they'll be if they fell. */
    var justRemoved: List<BudSide> = emptyList()
        private set

    /** The bud that is lost if nothing changes in the next seconds. It can also be out of reach for a moment. */
    var missing: BudSide? = null
        private set

    /** The buds that were reported as lost and that are back. */
    var found: List<BudSide> = emptyList()
        private set

    fun update(places: BudPlaces) {
        val removed = mutableListOf<BudSide>()
        val back = mutableListOf<BudSide>()
        missing = null

        for ((side, bud) in buds) {
            val place = places[side]
            val isOtherWorn = places[if (side == BudSide.LEFT) BudSide.RIGHT else BudSide.LEFT] == BudPlace.WORN

            if (bud.place == BudPlace.WORN && place != BudPlace.WORN && place != BudPlace.CASE && isOtherWorn) removed += side
            when (place) {
                BudPlace.WORN -> bud.wasWorn = true
                BudPlace.CASE -> bud.wasWorn = false
                else -> {}
            }
            if (place != BudPlace.UNREACHABLE && bud.isReported) {
                bud.isReported = false
                back += side
            }
            if (place == BudPlace.UNREACHABLE && bud.wasWorn && !bud.isReported && isOtherWorn) missing = side
            bud.place = place
        }
        justRemoved = removed
        found = back
    }

    /** To call once [side] has been [missing] for long enough. */
    fun report(side: BudSide) {
        buds.getValue(side).isReported = true
        missing = null
    }
}
