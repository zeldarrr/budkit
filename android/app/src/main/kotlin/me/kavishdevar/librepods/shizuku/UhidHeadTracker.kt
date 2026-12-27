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

package me.kavishdevar.librepods.shizuku

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import android.util.Log
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

private const val TAG = "UhidHeadTracker"

/**
 * A virtual HID head tracker, which Android's dynamic sensor HAL exposes as a TYPE_HEAD_TRACKER sensor.
 * See https://source.android.com/docs/core/interaction/sensors/head-tracker-hid-protocol
 *
 * Doing this through Shizuku was first shown by https://github.com/DroidThug/librepods (GPL-3.0).
 */
class UhidHeadTracker(macAddress: String) : AutoCloseable {
    private val uniqueId = macAddress.split(":").map { it.toInt(16).toByte() }.toByteArray()

    private val fd = Os.open("/dev/uhid", OsConstants.O_RDWR or OsConstants.O_CLOEXEC, 0)

    // reporting state, power state and report interval, as last set by the HAL
    private var configuration: Byte = 0

    @Volatile
    private var closed = false

    private val eventThread: Thread

    init {
        require(uniqueId.size == 6) { "invalid address" }
        try {
            write(HeadTrackerHid.createEvent(macAddress))
        } catch (e: ErrnoException) {
            Os.close(fd)
            throw IOException("couldn't create the uhid device", e)
        }
        eventThread = thread(name = "uhid-events", isDaemon = true) { handleEvents() }
        Log.i(TAG, "created")
    }

    // The HAL of some devices never enables reporting even though it reads the events, so always send them
    fun send(pose: IntArray, discontinuityCount: Int) {
        if (!closed) write(HeadTrackerHid.inputEvent(pose, discontinuityCount))
    }

    override fun close() {
        if (closed) return
        closed = true
        // closing the file descriptor destroys the device
        eventThread.join()
        Os.close(fd)
        Log.i(TAG, "closed")
    }

    private fun handleEvents() {
        val event = ByteArray(HeadTrackerHid.EVENT_SIZE)
        val poll = arrayOf(StructPollfd().apply {
            fd = this@UhidHeadTracker.fd
            events = OsConstants.POLLIN.toShort()
        })

        while (!closed) {
            try {
                if (Os.poll(poll, 250) <= 0) continue
                if (Os.read(fd, event, 0, event.size) <= 0) return
                handleEvent(ByteBuffer.wrap(event).order(ByteOrder.LITTLE_ENDIAN))
            } catch (e: ErrnoException) {
                if (e.errno == OsConstants.EINTR || e.errno == OsConstants.EAGAIN) continue
                Log.e(TAG, "couldn't handle events", e)
                return
            }
        }
    }

    private fun handleEvent(event: ByteBuffer) {
        when (val type = event.getInt()) {
            HeadTrackerHid.UHID_GET_REPORT -> {
                val id = event.getInt()
                val reportId = event.get().toInt()
                Log.d(TAG, "get report $reportId")
                val report = when (reportId) {
                    HeadTrackerHid.REPORT_INPUT -> byteArrayOf(reportId.toByte(), configuration)
                    HeadTrackerHid.REPORT_IDENTITY -> HeadTrackerHid.identityReport(uniqueId)
                    else -> null
                }
                write(HeadTrackerHid.getReportReply(id, report))
            }

            HeadTrackerHid.UHID_SET_REPORT -> {
                val id = event.getInt()
                val reportId = event.get().toInt()
                event.get() // report type
                val size = event.getShort().toInt()
                if (reportId == HeadTrackerHid.REPORT_INPUT && size >= 2) {
                    event.get() // report id again
                    configuration = event.get()
                }
                Log.d(TAG, "set report $reportId, configuration: $configuration")
                write(HeadTrackerHid.setReportReply(id))
            }

            else -> Log.d(TAG, "event $type")
        }
    }

    private fun write(event: ByteArray) {
        Os.write(fd, event, 0, event.size)
    }
}
