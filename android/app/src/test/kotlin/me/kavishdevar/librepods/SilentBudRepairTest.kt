package me.kavishdevar.librepods

import android.bluetooth.BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC
import android.bluetooth.BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import me.kavishdevar.librepods.services.SilentBudRepair
import me.kavishdevar.librepods.services.SoundStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

class SilentBudRepairTest {
    private class Stream(private var codec: Int?) : SoundStream {
        val chosen = mutableListOf<Int>()
        override fun codec() = codec
        override fun choose(codec: Int): Boolean {
            if (this.codec == null) return false
            this.codec = codec
            chosen += codec
            return true
        }
    }

    private val wait = 60.milliseconds

    @Test
    fun `the sound goes another way for a while, then as before`() = runBlocking {
        val stream = Stream(SOURCE_CODEC_TYPE_AAC)
        val start = TimeSource.Monotonic.markNow()
        SilentBudRepair(wait).run(stream)
        assertEquals(listOf(SOURCE_CODEC_TYPE_SBC, SOURCE_CODEC_TYPE_AAC), stream.chosen)
        // too soon, and one of the buds is silent again
        assertTrue(start.elapsedNow() >= wait)

        val other = Stream(SOURCE_CODEC_TYPE_SBC)
        SilentBudRepair(wait).run(other)
        assertEquals(listOf(SOURCE_CODEC_TYPE_AAC, SOURCE_CODEC_TYPE_SBC), other.chosen)
    }

    @Test
    fun `it still goes back to the right one when an app records again in between`() = runBlocking {
        val stream = Stream(SOURCE_CODEC_TYPE_AAC)
        val repair = SilentBudRepair(wait)
        val interrupted = launch { repair.run(stream) }
        delay(wait / 3)
        interrupted.cancel()
        interrupted.join()
        assertEquals(SOURCE_CODEC_TYPE_SBC, stream.codec())

        repair.run(stream)
        assertEquals(SOURCE_CODEC_TYPE_AAC, stream.codec())
        // and the next time starts from there
        repair.run(stream)
        assertEquals(SOURCE_CODEC_TYPE_AAC, stream.codec())
    }

    @Test
    fun `nothing happens to headphones that don't play`() = runBlocking {
        val stream = Stream(null)
        SilentBudRepair(wait).run(stream)
        assertEquals(emptyList<Int>(), stream.chosen)
    }
}
