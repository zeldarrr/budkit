package me.kavishdevar.librepods.repository

import android.util.Log
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

private val RETRY_DELAY = 30.seconds

/**
 * Saves each new value, one after the other so that the last one is always the one that stays. The storage of the phone can
 * be full: that must not close the app, and what couldn't be saved is tried again.
 */
suspend fun <T> StateFlow<T>.saveChanges(save: suspend (T) -> Unit) {
    var saved = value
    collectLatest { value ->
        while (value != saved) {
            try {
                // once it started, nobody knows whether it's saved until it ends
                withContext(NonCancellable) {
                    save(value)
                    saved = value
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SaveChanges", "couldn't save", e)
                delay(RETRY_DELAY)
            }
        }
    }
}
