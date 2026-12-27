package me.kavishdevar.librepods

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToByteArray
import me.kavishdevar.librepods.data.app.HapticLevel
import me.kavishdevar.librepods.data.app.Look
import me.kavishdevar.librepods.database.Converters
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class LookTest {
    // what version 5 of the database holds, with settings and values that don't exist anymore
    private enum class OldCorners { Sharp, Round }
    private enum class OldIconShape { Mixed, Clover }
    private enum class OldListStyle { Segmented, Card }
    private enum class OldMotion { Expressive, Standard, Reduced }
    private enum class OldFont { GoogleSansFlex, System }

    @Serializable
    private data class OldLook(
        val corners: OldCorners = OldCorners.Round,
        val iconShape: OldIconShape = OldIconShape.Mixed,
        val listStyle: OldListStyle = OldListStyle.Segmented,
        val compact: Boolean = false,
        val largeTitles: Boolean = false,
        val motion: OldMotion = OldMotion.Expressive,
        val animatedShapes: Boolean = true,
        val font: OldFont = OldFont.GoogleSansFlex,
        val fontRoundness: Float = 100f,
        val fontWidth: Float = 100f,
        val titleWeight: Float = 700f,
        val textScale: Float = 1f
    )

    private fun load(old: OldLook) = Converters.bytesToLook(Converters.cbor.encodeToByteArray(old))

    @Test
    fun whatIsLeftOfAnOldLookIsKept() {
        val garden = OldLook(
            corners = OldCorners.Sharp, iconShape = OldIconShape.Clover, listStyle = OldListStyle.Card, compact = true,
            largeTitles = true, motion = OldMotion.Reduced, animatedShapes = false, font = OldFont.System,
            fontRoundness = 0f, fontWidth = 80f, titleWeight = 400f, textScale = 1.2f
        )
        assertEquals(Look(compact = true, reducedMotion = true, textScale = 1.2f, haptics = HapticLevel.Strong), load(garden))
    }

    @Test
    fun onlyReducedAnimationsStayReduced() {
        assertEquals(Look(), load(OldLook()))
        assertEquals(Look(), load(OldLook(motion = OldMotion.Standard)))
        assertEquals(Look(reducedMotion = true), load(OldLook(motion = OldMotion.Reduced)))
    }

    @Test
    fun theDefaultOfTheDatabaseIsTheDefaultLook() {
        // the default value of the column
        val empty = byteArrayOf(0xBF.toByte(), 0xFF.toByte())
        assertEquals(Look(), Converters.bytesToLook(empty))
        assertArrayEquals(empty, Converters.lookToBytes(Look()))
    }

    @Test
    fun savedLooksAreReadBack() {
        HapticLevel.entries.forEach { level ->
            val look = Look(compact = true, reducedMotion = true, textScale = 0.85f, haptics = level)
            assertEquals(look, Converters.bytesToLook(Converters.lookToBytes(look)))
        }
    }
}
