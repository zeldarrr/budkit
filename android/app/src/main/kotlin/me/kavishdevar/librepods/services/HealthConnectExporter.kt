package me.kavishdevar.librepods.services

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ext.SdkExtensions
import android.util.Log
import androidx.core.content.edit
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.kavishdevar.librepods.core.data.heartrate.HeartRateSample
import me.kavishdevar.librepods.repository.HeartRateRepository
import java.time.ZoneId
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.toJavaInstant

private const val TAG = "HealthConnectExporter"
private const val PREFERENCES = "health_connect"
private const val EXPORTED_UNTIL = "heart_rate_exported_until"
private const val MAX_SAMPLES_PER_RECORD = 1000
private val EXPORT_INTERVAL = 1.minutes

// a longer pause means that the measurement was stopped
private val MAX_SAMPLE_GAP = 10.seconds

/**
 * Copies the heart rate from the local database to Health Connect, one record per minute rather than one per sample.
 *
 * Samples are read back from the database, so the ones that weren't exported yet when the process is killed are exported
 * the next time.
 */
class HealthConnectExporter(
    private val context: Context,
    private val repository: HeartRateRepository,
    private val getClient: () -> HealthConnectClient?
) {
    private val mutex = Mutex()
    private val preferences by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }

    private val isPermissionGranted: Boolean
        get() = context.checkSelfPermission(HealthPermission.getWritePermission(HeartRateRecord::class)) ==
            PackageManager.PERMISSION_GRANTED

    @Volatile
    private var lastAttempt = Instant.DISTANT_PAST

    private var exportedUntil: Instant?
        get() = preferences.getLong(EXPORTED_UNTIL, 0L).takeIf { it != 0L }?.let(Instant::fromEpochMilliseconds)
        set(value) = preferences.edit(commit = true) { putLong(EXPORTED_UNTIL, value?.toEpochMilliseconds() ?: 0L) }

    /** Call this after [sample] was added to the database. */
    suspend fun onSampleSaved(sample: HeartRateSample, interval: Duration) {
        // the samples of earlier versions were exported one by one
        val exportedUntil = this.exportedUntil ?: (sample.timestamp - 1.seconds).also { this.exportedUntil = it }
        if (sample.timestamp - maxOf(exportedUntil, lastAttempt) >= EXPORT_INTERVAL) export(interval)
    }

    suspend fun export(interval: Duration) = mutex.withLock {
        if (SdkExtensions.getExtensionVersion(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) < 7) return@withLock
        var exportedUntil = this.exportedUntil ?: return@withLock
        lastAttempt = Clock.System.now()

        if (!isPermissionGranted) {
            // only what is measured once the permission is granted is shared
            this.exportedUntil = Clock.System.now()
            return@withLock
        }

        val client = getClient() ?: return@withLock

        try {
            do {
                val samples = repository.getAfter(exportedUntil, MAX_SAMPLES_PER_RECORD)
                if (samples.isEmpty()) return@withLock

                client.insertRecords(samples.splitAtGaps().map { it.toRecord(interval) })
                exportedUntil = samples.last().timestamp
                this.exportedUntil = exportedUntil
                Log.d(TAG, "exported ${samples.size} heart rate samples")
            } while (samples.size == MAX_SAMPLES_PER_RECORD)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "couldn't export the heart rate, it will be tried again with the next samples", e)
        }
    }
}

internal fun List<HeartRateSample>.splitAtGaps(): List<List<HeartRateSample>> = buildList<MutableList<HeartRateSample>> {
    for (sample in this@splitAtGaps) {
        val previous = lastOrNull()?.last()
        if (previous == null || sample.timestamp - previous.timestamp > MAX_SAMPLE_GAP) add(mutableListOf(sample))
        else last().add(sample)
    }
}

private fun List<HeartRateSample>.toRecord(interval: Duration): HeartRateRecord {
    val start = (first().timestamp - interval).toJavaInstant()
    val end = last().timestamp.toJavaInstant()
    val zone = ZoneId.systemDefault().rules

    return HeartRateRecord(
        startTime = start,
        endTime = end,
        startZoneOffset = zone.getOffset(start),
        endZoneOffset = zone.getOffset(end),
        samples = map { HeartRateRecord.Sample(time = it.timestamp.toJavaInstant(), beatsPerMinute = it.bpm.toLong()) },
        // replaces the record if the process was killed after sending it, and it is sent again with more samples
        metadata = Metadata.autoRecorded(
            clientRecordId = "heart_rate_${first().timestamp.toEpochMilliseconds()}",
            clientRecordVersion = last().timestamp.toEpochMilliseconds(),
            device = Device(type = Device.TYPE_HEARABLE)
        )
    )
}
