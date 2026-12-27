package me.kavishdevar.librepods.audio

import java.io.File
import java.io.RandomAccessFile

class WavWriter(
    file: File,
    private val sampleRate: Int = 64_000,
    private val channels: Int = 1,
    private val bitsPerSample: Int = 16
) : AutoCloseable {

    private val raf = try {
        RandomAccessFile(file, "rw")
    } catch (e: Exception) {
        throw Exception("Failed to open file for writing", e)
    }
    private var dataSize = 0L
    private var savedDataSize = 0L
    private var isClosed = false

    init {
        writeHeader()
    }

    @Synchronized
    fun write(pcm: ByteArray) {
        // the last frames can come after the end of the recording
        if (isClosed) return

        raf.write(pcm)
        dataSize += pcm.size

        // other apps can't read it without its size, so it can't wait for the end: the app may not get there
        if (dataSize - savedDataSize >= sampleRate * channels * bitsPerSample / 8) {
            writeSize()
            raf.seek(HEADER_SIZE + dataSize)
        }
    }

    @Synchronized
    override fun close() {
        if (isClosed) return
        isClosed = true

        writeSize()
        raf.close()
    }

    private fun writeSize() {
        raf.seek(4)
        raf.writeIntLE((36 + dataSize).toInt())

        raf.seek(40)
        raf.writeIntLE(dataSize.toInt())
        savedDataSize = dataSize
    }

    private fun writeHeader() {
        raf.writeBytes("RIFF")
        raf.writeIntLE(0)

        raf.writeBytes("WAVE")

        raf.writeBytes("fmt ")
        raf.writeIntLE(16)
        raf.writeShortLE(1)

        raf.writeShortLE(channels.toShort())

        raf.writeIntLE(sampleRate)

        val byteRate = sampleRate * channels * bitsPerSample / 8
        raf.writeIntLE(byteRate)

        val blockAlign = channels * bitsPerSample / 8
        raf.writeShortLE(blockAlign.toShort())

        raf.writeShortLE(bitsPerSample.toShort())

        raf.writeBytes("data")
        raf.writeIntLE(0)
    }

    companion object {
        private const val HEADER_SIZE = 44L

        /** Of a file with the default format, in milliseconds. */
        fun durationOf(file: File): Long = (file.length() - HEADER_SIZE).coerceAtLeast(0) * 1000 / (64_000 * Short.SIZE_BYTES)
    }
}

private fun RandomAccessFile.writeIntLE(value: Int) {
    write(value and 0xff)
    write((value ushr 8) and 0xff)
    write((value ushr 16) and 0xff)
    write((value ushr 24) and 0xff)
}

private fun RandomAccessFile.writeShortLE(value: Short) {
    write(value.toInt() and 0xff)
    write((value.toInt() ushr 8) and 0xff)
}
