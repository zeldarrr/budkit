package me.kavishdevar.librepods.database.heartrate

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@Dao
interface HeartRateDao {
    @Insert
    suspend fun insert(sample: HeartRateSampleEntity)

    @Query("DELETE FROM HeartRateSampleEntity WHERE timestamp >= :start AND timestamp < :end")
    suspend fun delete(start: Instant, end: Instant)

    @Query("DELETE FROM HeartRateSampleEntity")
    suspend fun deleteAll()

    /** Only keeps the average of each minute before [end]. */
    @Transaction
    suspend fun compact(end: Instant) {
        getBuckets(Instant.fromEpochMilliseconds(0), end, 1.minutes.inWholeMilliseconds).filter { it.sampleCount > 1 }.forEach { minute ->
            delete(minute.startTime, minute.startTime + 1.minutes)
            insert(HeartRateSampleEntity(timestamp = minute.startTime, bpm = minute.averageBpm.roundToInt()))
        }
    }

    @Query("SELECT * FROM HeartRateSampleEntity WHERE timestamp > :after ORDER BY timestamp ASC LIMIT :limit")
    suspend fun getAfter(after: Instant, limit: Int): List<HeartRateSampleEntity>

    @Query("""
        SELECT
            (timestamp / :bucketMillis) * :bucketMillis AS startTime,
            MIN(bpm) AS minBpm,
            MAX(bpm) AS maxBpm,
            AVG(bpm) AS averageBpm,
            COUNT(*) AS sampleCount
        FROM HeartRateSampleEntity
        WHERE timestamp >= :start
        AND timestamp < :end
        GROUP BY timestamp / :bucketMillis
        ORDER BY startTime ASC
    """)
    suspend fun getBuckets(
        start: Instant,
        end: Instant,
        bucketMillis: Long,
    ): List<HeartRateBucket>
}
