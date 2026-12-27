/*
    LibrePods - AirPods liberated from Apple’s ecosystem
    Copyright (C) 2025 LibrePods contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/

package me.kavishdevar.librepods

import me.kavishdevar.librepods.shizuku.SpeakerGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakerGuardTest {
    private var pauses = 0
    private val guard = SpeakerGuard { pauses++ }

    /** @return how long the sound was muted, in seconds */
    private fun play(from: Float, to: Float, isSilent: Boolean = false): Float {
        var muted = 0
        for (i in 0 until ((to - from) * 100).toInt()) if (guard.isMuted(isSilent, from + i / 100f)) muted++
        return muted / 100f
    }

    private fun toHeadphones(at: Float) = guard.onRoute(isHeadphones = true, isSpeaker = false, now = at)
    private fun toSpeaker(at: Float) = guard.onRoute(isHeadphones = false, isSpeaker = true, now = at)

    @Test
    fun musicIsPausedWhenHeadphonesDisconnect() {
        guard.onPlay(0f)
        toHeadphones(0.1f)
        assertEquals(0f, play(0.1f, 10f), 0f)
        toSpeaker(10f)
        // muted at once, then the player takes a moment to pause
        assertEquals(0.5f, play(10f, 10.5f), 0.011f)
        assertEquals(1, pauses)
        assertEquals(0.4f, play(10.5f, 11.5f, isSilent = true), 0.03f)
        // the user plays on the speaker
        assertEquals(0f, play(11.5f, 20f), 0f)
        assertEquals(1, pauses)
    }

    @Test
    fun whatIsAlreadyPausedIsLeftAlone() {
        guard.onPlay(0f)
        toHeadphones(0.1f)
        play(0.1f, 10f)
        toSpeaker(10f)
        play(10f, 10.2f) // the end of what was in the buffers
        play(10.2f, 11.2f, isSilent = true)
        guard.onStop()
        guard.onClose()
        assertEquals(0, pauses)
    }

    @Test
    fun playingOnTheSpeakerOnPurposeIsHeard() {
        guard.onPlay(0f)
        toHeadphones(0.1f)
        play(0.1f, 10f)
        guard.onStop()
        // the headphones disconnected while it was paused, which is only told once it plays
        guard.onPlay(60f)
        assertEquals(0f, play(60f, 60.2f), 0f)
        toSpeaker(60.2f)
        assertEquals(0f, play(60.2f, 70f), 0f)
        assertEquals(0, pauses)
    }

    @Test
    fun gamesGoOn() {
        guard.onPlay(0f)
        toHeadphones(0.1f)
        play(0.1f, 10f)
        toSpeaker(10f)
        assertEquals(4f, play(10f, 30f), 0.05f)
        assertEquals(1, pauses)
    }

    @Test
    fun headphonesComeBack() {
        guard.onPlay(0f)
        toHeadphones(0.1f)
        toSpeaker(10f)
        assertTrue(guard.isMuted(isSilent = false, now = 10.1f))
        toHeadphones(10.2f)
        assertFalse(guard.isMuted(isSilent = false, now = 10.2f))
        assertEquals(0, pauses)
    }

    @Test
    fun closingInTheMiddlePauses() {
        guard.onPlay(0f)
        toHeadphones(0.1f)
        toSpeaker(10f)
        guard.isMuted(isSilent = false, now = 10.1f)
        guard.onClose()
        assertEquals(1, pauses)
        assertFalse(guard.isMuted(isSilent = false, now = 10.2f))
    }
}
