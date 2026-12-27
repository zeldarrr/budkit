package me.kavishdevar.librepods.repository

import me.kavishdevar.librepods.core.data.heartrate.HeartRateSample
import me.kavishdevar.librepods.database.heartrate.HeartRateBucket
import me.kavishdevar.librepods.database.heartrate.HeartRateDao
import me.kavishdevar.librepods.database.heartrate.HeartRateSampleEntity
import kotlin.time.Duration
import kotlin.time.Instant

class HeartRateRepository(
    private val dao: HeartRateDao,
) {
    suspend fun insert(sample: HeartRateSample) {
        dao.insert(sample.toEntity())
    }

    /** The oldest samples taken after [after], [limit] at most. */
    suspend fun getAfter(after: Instant, limit: Int): List<HeartRateSample> =
        dao.getAfter(after, limit).map { HeartRateSample(bpm = it.bpm, timestamp = it.timestamp) }

    suspend fun getBuckets(
        start: Instant,
        end: Instant,
        bucket: Duration,
    ): List<HeartRateBucket> = dao.getBuckets(start, end, bucket.inWholeMilliseconds)

    private fun HeartRateSample.toEntity() = HeartRateSampleEntity(
        timestamp = timestamp,
        bpm = bpm
    )
}
