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

package me.kavishdevar.librepods.music

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/** @param at when it starts, in milliseconds. Null for lyrics that don't follow the song. */
data class LyricLine(val at: Long?, val text: String)

/** Reads the lyrics inside of a file, so nothing is sent to anyone. */
suspend fun lyricsOf(context: Context, uri: Uri): List<LyricLine> = withContext(Dispatchers.IO) {
    try {
        val text = context.contentResolver.openInputStream(uri)?.buffered()?.use { stream ->
            stream.mark(8)
            val magic = ByteArray(4)
            stream.readNBytes(magic, 0, 4)
            stream.reset()
            when {
                magic.decodeToString() == "fLaC" -> FlacTags.lyrics(stream)
                magic.decodeToString(0, 3) == "ID3" -> Id3Tags.lyrics(stream)
                else -> null
            }
        }
        text?.let(::parseLyrics).orEmpty()
    } catch (e: IOException) {
        Log.d("Lyrics", "couldn't read $uri", e)
        emptyList()
    }
}

private val TIME = Regex("""\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?]""")
private val HEADER = Regex("""^\[[a-zA-Z#]+:.*]$""")
// when each word starts, and who sings: only used by a few apps
private val WORD_TIME = Regex("""<\d+:\d{1,2}(?:[.:]\d{1,3})?>""")
private val VOICE = Regex("""^v\d+:\s*""")

internal fun parseLyrics(text: String): List<LyricLine> {
    val lines = text.replace("\r", "").split('\n').filter { !HEADER.matches(it.trim()) }.flatMap { line ->
        val times = generateSequence(TIME.matchAt(line, 0)) { TIME.matchAt(line, it.range.last + 1) }.toList()
        val words = line.substring(times.lastOrNull()?.range?.last?.plus(1) ?: 0)
            .trim().replace(VOICE, "").replace(WORD_TIME, "").replace(Regex(" {2,}"), " ").trim()
        // the background voices, which come right after what they repeat
        if (words.startsWith("[bg:")) emptyList()
        else if (times.isEmpty()) listOf(LyricLine(null, words))
        else times.map {
            val (minutes, seconds, fraction) = it.destructured
            LyricLine(minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fraction.padEnd(3, '0').toLong(), words)
        }
    }
    val timed = lines.filter { it.at != null }
    return if (timed.any { it.text.isNotEmpty() }) timed.sortedBy { it.at }
    else lines.dropWhile { it.text.isEmpty() }.dropLastWhile { it.text.isEmpty() }
}

/** [InputStream.skip] may do less, and Android 13 doesn't have what does it all. */
private fun InputStream.skipExactly(count: Long) {
    var left = count
    while (left > 0) {
        val skipped = skip(left)
        if (skipped > 0) left -= skipped
        else if (read() < 0) throw EOFException()
        else left--
    }
}

/** https://xiph.org/flac/format.html */
internal object FlacTags {
    private const val COMMENTS = 4
    private const val MAX_SIZE = 1 shl 20

    /** @param header the first 22 bytes of the file */
    fun channels(header: ByteArray): Int? {
        if (header.decodeToString(0, 4) != "fLaC") return null
        // after the 20 bits of the sample rate
        return ((header[20].toInt() shr 1) and 7) + 1
    }

    fun lyrics(stream: InputStream): String? {
        val input = DataInputStream(stream)
        input.skipExactly(4)
        while (true) {
            val header = input.readInt()
            val size = header and 0xffffff
            if ((header ushr 24) and 0x7f == COMMENTS) {
                if (size > MAX_SIZE) return null
                return lyricsIn(ByteArray(size).also(input::readFully))
            }
            if (header < 0) return null // the last one
            input.skipExactly(size.toLong())
        }
    }

    private fun lyricsIn(block: ByteArray): String? {
        var at = 0
        fun text(): String? {
            if (at + 4 > block.size) return null
            val size = (0..3).sumOf { (block[at + it].toInt() and 0xff) shl (8 * it) }
            at += 4
            if (size < 0 || size > block.size - at) return null
            return block.decodeToString(at, at + size).also { at += size }
        }
        text() ?: return null // the encoder
        at += 4 // how many there are
        val comments = generateSequence { text() }.map { it.substringBefore('=').uppercase() to it.substringAfter('=') }.toList()
        return listOf("SYNCEDLYRICS", "LYRICS", "UNSYNCEDLYRICS").firstNotNullOfOrNull { name ->
            comments.find { it.first == name && it.second.isNotBlank() }?.second
        }
    }
}

/** The "USLT" frame of MP3 files. https://id3.org/id3v2.4.0-frames */
internal object Id3Tags {
    private const val MAX_SIZE = 32 shl 20

    fun lyrics(stream: InputStream): String? {
        val input = DataInputStream(stream)
        input.skipExactly(3)
        val version = input.read()
        input.skipExactly(2)
        if (version !in 3..4) return null
        fun Int.fromSyncSafe() = (this and 0x7f) or (this shr 1 and 0x3f80) or (this shr 2 and 0x1fc000) or (this shr 3 and 0xfe00000)
        var left = input.readInt().fromSyncSafe()
        while (left > 10) {
            val name = ByteArray(4).also(input::readFully)
            val size = input.readInt().let { if (version == 4) it.fromSyncSafe() else it }
            input.skipExactly(2)
            left -= 10
            if (name[0] == 0.toByte() || size <= 0 || size > minOf(left, MAX_SIZE)) return null
            left -= size
            if (name.decodeToString() != "USLT") {
                input.skipExactly(size.toLong())
                continue
            }
            return textOf(ByteArray(size).also(input::readFully))
        }
        return null
    }

    /** The encoding, a language, a description and the text. */
    private fun textOf(frame: ByteArray): String? {
        if (frame.size < 5) return null
        val isWide = frame[0].toInt() in 1..2
        val charset = when (frame[0].toInt()) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        var at = 4
        if (isWide) {
            while (at + 1 < frame.size && (frame[at].toInt() != 0 || frame[at + 1].toInt() != 0)) at += 2
            at += 2
        } else {
            while (at < frame.size && frame[at].toInt() != 0) at++
            at++
        }
        if (at >= frame.size) return null
        return String(frame, at, frame.size - at, charset).trimEnd('\u0000').ifBlank { null }
    }
}
