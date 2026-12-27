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

package me.kavishdevar.librepods.tools

import android.content.Context
import androidx.annotation.StringRes
import me.kavishdevar.librepods.appfunctions.AppPage
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.data.StemPressType

/** Something that goes on while the app is closed, until the user stops it. Only one runs at a time, see [ToolService]. */
interface Tool {
    @get:StringRes
    val title: Int

    /** One of the types of foreground services, which gives access to the microphone or to the location. */
    val serviceType: Int

    /** Where it's controlled from. */
    val page: AppPage
    val macAddress: MacAddress?

    /** Those that control the tool while it runs, instead of doing what they usually do. */
    val stemPresses: Set<StemPressType> get() = emptySet()

    suspend fun onStemPress(type: StemPressType) {}

    /** Runs until it's done or cancelled. @param describe changes the text of the notification */
    suspend fun run(context: Context, describe: (String) -> Unit)
}
