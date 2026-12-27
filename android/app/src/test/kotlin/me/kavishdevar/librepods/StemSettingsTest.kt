package me.kavishdevar.librepods

import me.kavishdevar.librepods.core.data.StemAction
import me.kavishdevar.librepods.core.data.StemPressBud
import me.kavishdevar.librepods.core.data.StemPressType
import me.kavishdevar.librepods.core.devices.AppleSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StemSettingsTest {
    @Test
    fun eachPressHasItsOwnAction() {
        val presses = StemPressBud.entries.flatMap { bud -> (StemPressType.entries - StemPressType.SINGLE_PRESS).map { bud to it } }
        presses.forEach { changed ->
            val settings = AppleSettings().withStemAction(changed.first, changed.second, StemAction.FLASHLIGHT)
            presses.forEach { (bud, type) ->
                val expected = if (changed == bud to type) StemAction.FLASHLIGHT else StemAction.defaultActions[type]
                assertEquals(expected, settings.stemAction(bud, type))
            }
        }
    }

    @Test
    fun remembersTheAppOfAPress() {
        val saved = AppleSettings().withStemApp(StemPressBud.LEFT, StemPressType.LONG_PRESS, "org.example")
        assertEquals(StemAction.OPEN_APP, saved.stemAction(StemPressBud.LEFT, StemPressType.LONG_PRESS))
        assertEquals("org.example", saved.stemApp(StemPressBud.LEFT, StemPressType.LONG_PRESS))
        assertNull(saved.stemApp(StemPressBud.RIGHT, StemPressType.LONG_PRESS))
        // still there after trying something else
        val other = saved.withStemAction(StemPressBud.LEFT, StemPressType.LONG_PRESS, StemAction.EQUALIZER)
        assertEquals("org.example", other.stemApp(StemPressBud.LEFT, StemPressType.LONG_PRESS))
    }
}
