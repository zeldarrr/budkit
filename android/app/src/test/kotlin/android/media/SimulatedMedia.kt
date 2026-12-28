@file:Suppress("unused", "UNUSED_PARAMETER")

package android.media

/** The one of Android returns null instead of itself in tests, and MediaController has some from the start. See SystemClock in `android/os`. */
class AudioAttributes private constructor(val usage: Int) {
    class Builder {
        private var usage = 0

        fun setUsage(usage: Int) = apply { this.usage = usage }
        fun setContentType(contentType: Int) = this
        fun setFlags(flags: Int) = this
        fun build() = AudioAttributes(usage)
    }
}
