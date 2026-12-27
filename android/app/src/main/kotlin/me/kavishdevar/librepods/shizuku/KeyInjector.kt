package me.kavishdevar.librepods.shizuku

import android.annotation.SuppressLint
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import java.lang.reflect.Method

private const val TAG = "KeyInjector"

/** Presses keys like `adb shell input keyevent` does, without having to start a new process every time. */
@SuppressLint("PrivateApi")
object KeyInjector {
    private const val INJECT_INPUT_EVENT_MODE_ASYNC = 0

    private val inputManager: Any
    private val injectInputEvent: Method

    init {
        val clazz = Class.forName("android.hardware.input.InputManagerGlobal")
        inputManager = clazz.getMethod("getInstance").invoke(null)!!
        injectInputEvent = clazz.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
    }

    fun press(keyCode: Int): Boolean {
        val time = SystemClock.uptimeMillis()
        return listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).all { action ->
            val event = KeyEvent(
                time, SystemClock.uptimeMillis(), action, keyCode, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0,
                InputDevice.SOURCE_KEYBOARD
            )
            val injected = injectInputEvent.invoke(inputManager, event, INJECT_INPUT_EVENT_MODE_ASYNC) as Boolean
            if (!injected) Log.w(TAG, "key $keyCode was refused")
            injected
        }
    }
}
