package me.kavishdevar.librepods

import me.kavishdevar.librepods.audio.EqCurve
import me.kavishdevar.librepods.audio.EqFilter
import me.kavishdevar.librepods.audio.EqProcessor
import me.kavishdevar.librepods.audio.EqSteps
import me.kavishdevar.librepods.audio.EqText
import me.kavishdevar.librepods.core.data.EqBand
import me.kavishdevar.librepods.core.data.EqBandType
import me.kavishdevar.librepods.core.data.EqTuning
import me.kavishdevar.librepods.core.data.ParametricEq
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin

class ParametricEqualizerTest {
    private val bands = listOf(
        EqBand(EqBandType.LOW_SHELF, 105f, 5.5f, 0.7f),
        EqBand(EqBandType.PEAK, 2_500f, -4f, 1.5f),
        EqBand(EqBandType.HIGH_SHELF, 8_000f, 3f, 0.7f)
    )

    @Test
    fun eachTypeChangesItsFrequencies() {
        val peak = EqFilter(EqBand(EqBandType.PEAK, 1_000f, 6f, 2f), 48_000)
        assertEquals(6f, peak.gainAt(1_000f), 0.01f)
        assertEquals(0f, peak.gainAt(50f), 0.1f)
        assertEquals(0f, peak.gainAt(18_000f), 0.1f)

        val low = EqFilter(EqBand(EqBandType.LOW_SHELF, 200f, 6f, 0.7f), 48_000)
        assertEquals(6f, low.gainAt(20f), 0.1f)
        assertEquals(3f, low.gainAt(200f), 0.1f)
        assertEquals(0f, low.gainAt(5_000f), 0.1f)

        val high = EqFilter(EqBand(EqBandType.HIGH_SHELF, 4_000f, -6f, 0.7f), 48_000)
        assertEquals(0f, high.gainAt(100f), 0.1f)
        assertEquals(-3f, high.gainAt(4_000f), 0.1f)
        assertEquals(-6f, high.gainAt(20_000f), 0.1f)
    }

    @Test
    fun soundFollowsTheCurve() {
        val curve = EqCurve(bands)
        for (frequency in listOf(40f, 105f, 500f, 2_500f, 6_000f, 12_000f)) {
            val input = ShortArray(48_000) { (sin(2 * PI * frequency * (it / 2) / 48_000) * 10_000).toInt().toShort() }
            val output = input.copyOf()
            EqProcessor().apply { setBands(bands) }.process(output, 0, output.size / 2)
            val gain = 10 * log10(power(output) / power(input))
            assertEquals("$frequency Hz", (curve.gainAt(frequency) + curve.preamp).toDouble(), gain, 0.15)
        }
    }

    private fun power(samples: ShortArray) = samples.drop(9_600).sumOf { it.toDouble() * it }

    @Test
    fun nothingGetsLouder() {
        val curve = EqCurve(bands + EqBand(EqBandType.PEAK, 3_333f, 15f, 10f))
        for (frequency in 20..20_000 step 7) assertTrue(curve.gainAt(frequency.toFloat()) + curve.preamp < 0.3f)
        assertEquals(0f, EqCurve(listOf(EqBand(gain = -5f))).preamp, 0f)
        assertEquals(0f, EqCurve(emptyList()).preamp, 0f)
    }

    @Test
    fun changingBandsDoesNotClick() {
        val processor = EqProcessor()
        val samples = ShortArray(96_000) { (sin(2 * PI * 300 * (it / 2) / 48_000) * 8_000).toInt().toShort() }
        for (block in 0 until 100) {
            processor.setBands(bands.map { it.copy(gain = it.gain * block / 100) })
            processor.process(samples, block * 480, 480)
        }
        val biggestStep = (2 until samples.size - 2).maxOf { abs(samples[it + 2] - samples[it]) }
        assertTrue("step $biggestStep", biggestStep < 500)
    }

    /** What Android does has to be close to the curve on the screen. */
    @Test
    fun stepsFollowTheCurve() {
        for ((name, bands) in mapOf(
            "usual" to bands,
            "one" to listOf(EqBand(EqBandType.PEAK, 1_000f, 6f, 1f)),
            "many" to List(8) { EqBand(EqBandType.PEAK, 60f * (1 shl it), if (it % 2 == 0) 5f else -5f, 1.4f) },
            "none" to emptyList()
        )) {
            val curve = EqCurve(bands)
            val steps = EqSteps(curve)
            for (stage in listOf(steps.first, steps.second)) {
                assertEquals(EqSteps.BANDS, stage.size)
                stage.zipWithNext { a, b -> assertTrue(a.cutoff < b.cutoff) }
            }
            // it isn't precise below
            val error = (4..200).maxOf { abs(curve.gainAt(it * EqSteps.BIN_WIDTH) - steps.gainAt(it * EqSteps.BIN_WIDTH)) }
            println("$name: $error dB")
            assertTrue("$name: $error dB", error < 0.8f)
        }
    }

    @Test
    fun tuningsReplaceTheBandsOfTheUser() {
        for (tuning in EqTuning.entries) {
            tuning.bands.forEach { assertEquals(it, it.coerced()) }
            val curve = EqCurve(tuning.bands)
            println("$tuning: preamp ${curve.preamp} dB, 40 Hz ${curve.gainAt(40f)}, 3.5 kHz ${curve.gainAt(3_500f)}, 10 kHz ${curve.gainAt(10_000f)}")
            assertTrue(curve.preamp > -7)

            val eq = ParametricEq(isEnabled = true, bands = bands, tuning = tuning)
            assertEquals(tuning.bands, eq.activeBands)
            assertEquals(bands, eq.copy(tuning = null).activeBands)
            assertTrue(eq.copy(isEnabled = false).activeBands.isEmpty())
        }
    }

    @Test
    fun readsAutoEq() {
        val text = """
            Preamp: -6.2 dB
            Filter 1: ON LSC Fc 105 Hz Gain 5.5 dB Q 0.70
            Filter 2: ON PK Fc 2.5 kHz Gain -4,0 dB Q 1.50
            Filter 3: OFF PK Fc 100 Hz Gain 1 dB Q 1
            Filter 4: ON HS Fc 8000 Hz Gain 99 dB
        """.trimIndent()
        val read = EqText.parse(text)!!
        assertEquals(bands.take(2), read.take(2))
        assertEquals(EqBand(EqBandType.HIGH_SHELF, 8_000f, EqBand.MAX_GAIN, 0.71f), read[2])
        assertEquals(3, read.size)
        assertEquals(bands, EqText.parse(EqText.format(bands)))
        assertNull(EqText.parse("hello"))
        assertNull(EqText.parse(""))
    }
}
