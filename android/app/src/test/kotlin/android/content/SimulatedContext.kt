@file:Suppress("unused", "UNUSED_PARAMETER")

package android.content

/** What the app uses of it in the code that is tested, see SystemClock in `android/os`. Open for ContextWrapper, which is the one of Android. */
abstract class Context {
    val services = mutableMapOf<Class<*>, Any>()
    val receivers = mutableListOf<BroadcastReceiver>()

    @Suppress("UNCHECKED_CAST")
    fun <T> getSystemService(serviceClass: Class<T>): T? = services[serviceClass] as T?

    open fun registerReceiver(receiver: BroadcastReceiver, filter: IntentFilter, flags: Int): Intent? {
        receivers += receiver
        return null
    }

    open fun unregisterReceiver(receiver: BroadcastReceiver) {
        check(receivers.remove(receiver)) { "Receiver not registered" }
    }

    open fun checkSelfPermission(permission: String) = -1
}
