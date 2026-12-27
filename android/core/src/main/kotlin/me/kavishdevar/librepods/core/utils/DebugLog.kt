package me.kavishdevar.librepods.core.utils

import android.util.Log

/**
 * For messages logged many times per second: [message] is only built when the tag is enabled, with
 * `adb shell setprop log.tag.<tag> DEBUG`.
 */
inline fun debugLog(tag: String, message: () -> String) {
    if (Log.isLoggable(tag, Log.DEBUG)) Log.d(tag, message())
}
