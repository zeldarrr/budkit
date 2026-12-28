package me.kavishdevar.librepods

import androidx.media3.common.PlaybackException
import me.kavishdevar.librepods.music.FlacTags
import me.kavishdevar.librepods.music.Id3Tags
import me.kavishdevar.librepods.music.Library
import me.kavishdevar.librepods.music.LyricLine
import me.kavishdevar.librepods.music.SavedQueue
import me.kavishdevar.librepods.music.Track
import me.kavishdevar.librepods.music.artistsOf
import me.kavishdevar.librepods.music.isAboutTheFile
import me.kavishdevar.librepods.music.parseLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class MusicTest {
    private fun track(id: Long, title: String, artist: String, album: String = "A", albumId: Long = 1, number: Int = 0) =
        Track(id, title, artist, album, albumId, 1000, number, 2000, id)

    @Test
    fun `lyrics of each word become lines`() {
        val text = """
            [ti:Duvet]
            [by:someone via something (source: x)]

            [00:01.18]v1: <00:01.180>And <00:01.384>you <00:01.681>don't <00:02.354>under<00:03.359>stand<00:06.007>
            [bg: <00:02.000>oh<00:03.000>]
            [01:06.5]Second
        """.trimIndent()
        assertEquals(listOf(LyricLine(1180, "And you don't understand"), LyricLine(66_500, "Second")), parseLyrics(text))
    }

    @Test
    fun `lyrics can be repeated or have no times`() {
        assertEquals(listOf(LyricLine(1000, "Hey"), LyricLine(5000, "Hey")), parseLyrics("[00:05.00][00:01.00]Hey"))
        assertEquals(listOf(LyricLine(null, "One"), LyricLine(null, ""), LyricLine(null, "Two")), parseLyrics("\r\nOne\r\n\r\nTwo\r\n"))
        assertTrue(parseLyrics("").isEmpty())
    }

    private fun comment(text: String) = text.encodeToByteArray().let { byteArrayOf(it.size.toByte(), (it.size shr 8).toByte(), 0, 0) + it }

    @Test
    fun `reads flac files`() {
        val info = ByteArray(34)
        // 48 kHz, 6 channels, 24 bits
        info[10] = 0x0b
        info[11] = 0xb8.toByte()
        info[12] = ((5 shl 1) or 1).toByte()
        val comments = comment("encoder") + byteArrayOf(2, 0, 0, 0) + comment("TITLE=x") + comment("lyrics=[00:01.00]é")
        val file = "fLaC".encodeToByteArray() + byteArrayOf(0, 0, 0, 34) + info +
            byteArrayOf(0x84.toByte(), 0, 0, comments.size.toByte()) + comments
        assertEquals(6, FlacTags.channels(file.copyOf(22)))
        assertEquals("[00:01.00]é", FlacTags.lyrics(file.inputStream()))
        assertNull(FlacTags.channels(ByteArray(22)))
    }

    @Test
    fun `reads lyrics of mp3 files`() {
        for (version in 3..4) {
            val body = byteArrayOf(1) + "eng".encodeToByteArray() + byteArrayOf(0xff.toByte(), 0xfe.toByte(), 0, 0) + "héé".toByteArray(Charsets.UTF_16)
            val title = byteArrayOf(3) + "Song".encodeToByteArray()
            val frames = ByteArrayOutputStream().apply {
                for ((name, frame) in listOf("TIT2" to title, "USLT" to body)) {
                    write(name.encodeToByteArray())
                    write(byteArrayOf(0, 0, 0, frame.size.toByte(), 0, 0))
                    write(frame)
                }
            }.toByteArray()
            val file = "ID3".encodeToByteArray() + byteArrayOf(version.toByte(), 0, 0, 0, 0, 0, frames.size.toByte()) + frames
            assertEquals("héé", Id3Tags.lyrics(file.inputStream()))
        }
    }

    @Test
    fun `splits artists but not groups`() {
        assertEquals(listOf("A", "B", "C"), artistsOf("A, B feat. C"))
        assertEquals(listOf("Simon & Garfunkel"), artistsOf("Simon & Garfunkel"))
        assertEquals(listOf("AC/DC"), artistsOf("AC/DC"))
        assertTrue(artistsOf("").isEmpty())
    }

    @Test
    fun `albums and search`() {
        val library = Library(
            listOf(
                track(1, "Été", "Zoé, Bob", number = 2), track(2, "Autre", "Zoé", number = 1), track(3, "Summer", "Été", "B", 2)
            )
        )
        assertEquals("Zoé", library.albums.first { it.id == 1L }.artist)
        assertEquals(listOf(2L, 1L), library.albums.first { it.id == 1L }.tracks.map { it.id })
        assertEquals(listOf(1L, 3L), library.search("ete").map { it.id })
        assertEquals(listOf(1L), library.search("zoe ete").map { it.id })
        assertTrue(library.search(" ").isEmpty())
        // files without tags
        assertEquals("", Library(listOf(track(1, "x", ""))).albums.single().artist)
    }

    @Test
    fun `the queue survives deleted songs`() {
        val library = Library(listOf(track(1, "a", "x"), track(3, "c", "x")))
        val queue = SavedQueue(tracks = listOf(1, 2, 3), index = 2)
        val present = queue.tracks.withIndex().filter { it.value in library.byId }
        assertEquals(1, present.indexOfFirst { it.index >= queue.index })
    }

    @Test
    fun `versions of a song are shown once`() {
        val stereo = track(1, "Duvet", "boa").copy(duration = 200_000)
        val surround = stereo.copy(id = 2, channels = 6, duration = 200_010)
        val live = stereo.copy(id = 3, duration = 260_000)
        val library = Library(listOf(stereo, surround, live))
        assertEquals(setOf(2L, 3L), library.tracks.map { it.id }.toSet())
        assertEquals(listOf(stereo), library.otherVersions(surround))
        assertTrue(library.otherVersions(live).isEmpty())
        assertEquals(stereo, library.byId[1])
    }

    @Test
    fun `only a song that can't be played is skipped`() {
        assertTrue(isAboutTheFile(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
        assertTrue(isAboutTheFile(PlaybackException.ERROR_CODE_IO_NO_PERMISSION))
        assertTrue(isAboutTheFile(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED))
        assertTrue(isAboutTheFile(PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertFalse(isAboutTheFile(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED))
        assertFalse(isAboutTheFile(PlaybackException.ERROR_CODE_UNSPECIFIED))
    }
}
