package me.kavishdevar.librepods.database.heartrate

import kotlin.time.Instant

data class HeartRateBucket(
    val startTime: Instant,
    val minBpm: Int,
    val maxBpm: Int,
    val averageBpm: Double,
    val sampleCount: Int,
)
