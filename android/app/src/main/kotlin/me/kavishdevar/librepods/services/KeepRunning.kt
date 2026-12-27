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

package me.kavishdevar.librepods.services

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration.Companion.seconds

/** For what has to go on for as long as the service runs: it starts again when it fails. */
fun CoroutineScope.keepRunning(context: CoroutineContext, block: suspend CoroutineScope.() -> Unit): Job = launch(context) {
    while (true) {
        try {
            coroutineScope(block)
            return@launch
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("KeepRunning", "unexpected error, starting again", e)
            delay(1.seconds)
        }
    }
}

fun CoroutineScope.keepRunning(block: suspend CoroutineScope.() -> Unit): Job = keepRunning(EmptyCoroutineContext, block)
