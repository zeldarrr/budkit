package me.kavishdevar.librepods.database.heartrate

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import kotlin.time.Instant

@Dao
interface HeartRateDao {
    @Insert
    suspend fun insert(sample: HeartRateSampleEntity)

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
