package me.kavishdevar.librepods

import me.kavishdevar.librepods.services.SurroundDecision
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SurroundDecisionTest {
    private val decision = SurroundDecision()

    @Test
    fun androidDoesSurroundAndBudKitDoesStereo() {
        assertFalse(decision.update(2) { error("nothing to ask for stereo") })
        assertTrue(decision.update(6) { true })
        // paused, then something else
        assertTrue(decision.update(0) { true })
        assertFalse(decision.update(2) { true })
    }

    @Test
    fun staysWithBudKitWhenAndroidCannot() {
        assertFalse(decision.update(6) { false })
        assertFalse(decision.update(8) { channels -> channels == 6 })
    }

    @Test
    fun doesNotHesitateOnceItStarted() {
        decision.update(6) { true }
        assertTrue(decision.update(6) { false })
        decision.forget()
        assertFalse(decision.update(0) { true })
    }
}
