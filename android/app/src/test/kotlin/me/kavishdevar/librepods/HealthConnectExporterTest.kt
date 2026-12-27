package me.kavishdevar.librepods

import me.kavishdevar.librepods.core.data.heartrate.HeartRateSample
import me.kavishdevar.librepods.services.splitAtGaps
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Instant

class HealthConnectExporterTest {
    private fun samples(vararg seconds: Long) =
        seconds.map { HeartRateSample(bpm = 60, timestamp = Instant.fromEpochSeconds(it)) }

    @Test
    fun startsNewRecordAfterPause() = assertEquals(
        listOf(samples(0, 1, 3), samples(60, 61)),
        samples(0, 1, 3, 60, 61).splitAtGaps()
    )

    @Test
    fun nothingToSplit() = assertEquals(emptyList<Any>(), samples().splitAtGaps())
}
