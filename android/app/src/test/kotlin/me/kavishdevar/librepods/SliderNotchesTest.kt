package me.kavishdevar.librepods

import me.kavishdevar.librepods.presentation.design.Feel
import me.kavishdevar.librepods.presentation.design.SliderNotches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SliderNotchesTest {
    @Test
    fun eachNotchIsFeltOnce() {
        val notches = SliderNotches(0f..100f)
        val felt = (1..99).mapNotNull { notches.feel(from = it - 1f, to = it.toFloat()) }
        assertEquals(List(19 + 2) { Feel.TICK }, felt)
    }

    @Test
    fun theEndIsFeltOnceEvenWhenTheValueIsRounded() {
        val notches = SliderNotches(0f..1f)
        assertEquals(Feel.LIMIT, notches.feel(from = 0.98f, to = 1f))
        // what was kept of it isn't quite the end
        assertNull(notches.feel(from = 0.999f, to = 1f))
        assertEquals(Feel.TICK, notches.feel(from = 0.999f, to = 0.9f))
    }

    @Test
    fun theValuesThatMatterAreStronger() {
        val notches = SliderNotches(-1f..1f, stops = listOf(-1f, 0f))
        assertEquals(Feel.TAP, notches.feel(from = 0.2f, to = 0f))
        assertEquals(Feel.LIMIT, notches.feel(from = 0f, to = -1f))
    }

    @Test
    fun aNewGestureStartsFromTheValue() {
        val notches = SliderNotches(0f..100f)
        notches.feel(from = 10f, to = 50f)
        notches.reset()
        assertNull(notches.feel(from = 80f, to = 80.1f))
    }
}
