package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.exp
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.core.data.apple.AppleMotionReport
import me.kavishdevar.librepods.core.data.apple.BuddyState
import me.kavishdevar.librepods.core.utils.HeadFrame
import me.kavishdevar.librepods.core.utils.HeadTracking
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.utils.HeadPose
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.time.Duration

private val ActiveShapes = listOf(MaterialShapes.Cookie12Sided)
private val InactiveShapes = listOf(MaterialShapes.Circle)

// points on a sphere with a radius of 1. x is the right of the head, y is up and z is its back
private const val EYE_X = 0.34f
private const val EYE_Y = 0.16f
private const val EYE_Z = -0.927f

private const val SMILE_POINTS = 11

private val HeroSize = 232.dp
private val CompactHeroSize = 144.dp

// what someone looking at their phone doesn't exceed
private const val STILL_VELOCITY = 0.3f // rad/s
private const val STILL_DURATION_US = 500_000L

// it's late by 2 / frequency, which is about the time between two reports: just enough to never wait for the next one
private const val SPRING_FREQUENCY = 45f // rad/s
private const val MAX_FRAME_TIME = 0.1f // s

// in units of a quaternion: less than half a pixel
private const val MIN_DISTANCE = 5e-4f
private const val MIN_VELOCITY = 5e-3f

/**
 * A face that moves like the head of the user, as in a mirror. It sleeps while [state] isn't active, or the AirPods aren't
 * worn.
 *
 * There are only around 25 reports per second, so the face glides from one to the next. Its position is only read while
 * drawing.
 */
@Composable
internal fun HeadPoseHero(state: BuddyState, isWorn: Boolean, modifier: Modifier = Modifier) {
    val active = state == BuddyState.ACTIVE && isWorn
    val colors = MaterialTheme.colorScheme

    val orientation = remember { HeadOrientation() }
    LaunchedEffect(orientation) {
        launch { HeadTracking.motionReport.filterNotNull().collect(orientation::update) }
        orientation.animate()
    }

    // where they were before, on a desk or in their case, isn't straight ahead
    var wasWorn by remember { mutableStateOf(isWorn) }
    LaunchedEffect(isWorn) {
        if (isWorn && !wasWorn) orientation.centerWhenStill()
        wasWorn = isWorn
    }

    // how much the eyes are open
    val awake = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "awake"
    )

    val size = if (isCompact()) CompactHeroSize else HeroSize
    val faceColor = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant
    val budColor = if (active) colors.primary else colors.outline

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(size + if (isCompact()) 0.dp else 24.dp),
        contentAlignment = Alignment.Center
    ) {
        MorphingBlob(
            shapes = when {
                active -> ActiveShapes
                state == BuddyState.WAITING -> BlobShapes.Connecting
                else -> InactiveShapes
            },
            color = if (active) colors.primaryContainer else colors.surfaceContainerHighest,
            interval = Duration.ZERO,
            rotationStep = 90f,
            modifier = Modifier.size(size)
        )

        Spacer(
            modifier = Modifier
                .size(size)
                // its own layer, so that nothing else is drawn again with each frame
                .graphicsLayer()
                .drawWithCache {
                    val projection = HeadProjection()
                    val heroSize = this.size.minDimension
                    val radius = heroSize * 0.4f
                    // a dp of the normal size
                    val unit = heroSize / HeroSize.value
                    val smile = Path()
                    val smileStroke = Stroke(width = 7f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val eyeWidth = 17f * unit
                    val eyeHeight = 32f * unit
                    val closedEyeHeight = 5f * unit
                    val budSize = Size(24f * unit, 34f * unit)

                    onDrawBehind {
                        // it looks straight ahead while it sleeps
                        orientation.observe()
                        projection.rotate(orientation.rotation, awake.value)

                        // the bud on the far side is hidden by the head
                        for (side in -1..1 step 2) {
                            projection.project(side.toFloat(), 0.02f, 0f)
                            if (projection.depth > -0.25f) {
                                val x = center.x + projection.x * radius * 1.08f
                                val y = center.y - projection.y * radius
                                drawRoundRect(
                                    color = budColor,
                                    topLeft = Offset(x - budSize.width / 2f, y - budSize.height / 2f),
                                    size = budSize,
                                    cornerRadius = CornerRadius(budSize.width / 2f)
                                )
                            }
                        }

                        for (side in -1..1 step 2) {
                            projection.project(side * EYE_X, EYE_Y, EYE_Z)
                            if (projection.depth > 0f) {
                                // gets narrower when it turns away
                                val width = eyeWidth * (0.35f + 0.65f * projection.depth)
                                val height = closedEyeHeight + (eyeHeight - closedEyeHeight) * awake.value.coerceAtLeast(0f)
                                drawRoundRect(
                                    color = faceColor,
                                    topLeft = Offset(
                                        center.x + projection.x * radius - width / 2f,
                                        center.y - projection.y * radius - height / 2f
                                    ),
                                    size = Size(width, height),
                                    cornerRadius = CornerRadius(minOf(width, height) / 2f)
                                )
                            }
                        }

                        smile.rewind()
                        var started = false
                        for (i in 0 until SMILE_POINTS) {
                            // from one corner of the mouth to the other
                            val t = i / (SMILE_POINTS - 1f) * 2f - 1f
                            val angle = t * 0.42f
                            val drop = -0.42f + 0.13f * t * t
                            projection.project(sin(angle), drop, -cos(angle) * 0.92f)
                            if (projection.depth > 0f) {
                                val x = center.x + projection.x * radius
                                val y = center.y - projection.y * radius
                                if (started) smile.lineTo(x, y) else smile.moveTo(x, y)
                                started = true
                            }
                        }
                        if (started) drawPath(smile, faceColor, style = smileStroke)
                    }
                }
        )
    }
}

/** How the head turned since it was centered. */
@Stable
private class HeadOrientation {
    /** What to draw: x, y, z, w. It follows [target] as if a spring was pulling it. */
    val rotation = floatArrayOf(0f, 0f, 0f, 1f)
    private val velocity = FloatArray(4)
    private val target = floatArrayOf(0f, 0f, 0f, 1f)
    private val hasMoved = Channel<Unit>(Channel.CONFLATED)

    private var version by mutableIntStateOf(0)

    private var reference: FloatArray? = null
    private var neutralAttitude: FloatArray? = null
    private var frame: HeadFrame? = null
    private var headPose: HeadPose? = null
    private var neutral = floatArrayOf(0f, 0f, 0f, 1f)

    private var isWaitingForStillness = false
    private var stillSince: Long? = null

    fun centerWhenStill() {
        isWaitingForStillness = true
        stillSince = null
    }

    private fun isStill(report: AppleMotionReport): Boolean {
        val (x, y, z) = report.rotationRate
        if (x * x + y * y + z * z > STILL_VELOCITY * STILL_VELOCITY) {
            stillSince = null
            return false
        }
        val now = report.sensorTimestampUs.toLong()
        val since = stillSince ?: now.also { stillSince = it }
        return now - since >= STILL_DURATION_US
    }

    fun update(report: AppleMotionReport) {
        val currentReference = HeadTracking.referenceQuaternion.value ?: return
        val attitude = report.quaternion.toFloatArray()
        val centersNow = isWaitingForStillness && isStill(report)
        if (centersNow || currentReference !== reference || report.headFrame != frame) {
            // the first one can be hours old. The user looks at the face when it appears, so they're facing it now
            val isFirst = reference == null
            if (centersNow || isFirst) neutralAttitude = attitude
            else if (currentReference !== reference) neutralAttitude = currentReference
            if (centersNow) isWaitingForStillness = false
            reference = currentReference
            frame = report.headFrame
            headPose = HeadPose.fromNeutral(neutralAttitude ?: attitude, report.headFrame)
            neutral = quaternion(neutralAttitude ?: attitude) ?: return
        }
        val current = quaternion(attitude) ?: return

        // the movement from the neutral position, as seen by the head: conjugate(neutral) * current
        val (ax, ay, az, aw) = neutral
        val (bx, by, bz, bw) = current
        val x = aw * bx - ax * bw - ay * bz + az * by
        val y = aw * by + ax * bz - ay * bw - az * bx
        val z = aw * bz - ax * by + ay * bx - az * bw
        val w = aw * bw + ax * bx + ay * by + az * bz

        // from y forward and z up to y up and z backward, by the shortest way
        val sign = if (w < 0f) -1f else 1f
        target[0] = sign * x
        target[1] = sign * z
        target[2] = sign * -y
        target[3] = sign * w
        hasMoved.trySend(Unit)
    }

    /** Moves the face for each frame, and nothing at all while the head stays still. */
    suspend fun animate() {
        while (true) {
            hasMoved.receive()
            var last = withFrameNanos { it }
            var isMoving = true
            while (isMoving) {
                withFrameNanos { now ->
                    isMoving = step(((now - last) / 1e9f).coerceAtMost(MAX_FRAME_TIME))
                    last = now
                }
            }
        }
    }

    /** A critically damped spring. @return whether it's still moving */
    private fun step(time: Float): Boolean {
        val decay = exp(-SPRING_FREQUENCY * time)
        var isMoving = false
        for (i in rotation.indices) {
            val distance = rotation[i] - target[i]
            val change = (velocity[i] + SPRING_FREQUENCY * distance) * time
            velocity[i] = (velocity[i] - SPRING_FREQUENCY * change) * decay
            rotation[i] = target[i] + (distance + change) * decay
            if (abs(rotation[i] - target[i]) > MIN_DISTANCE || abs(velocity[i]) > MIN_VELOCITY) isMoving = true
        }
        version++
        return isMoving
    }

    /** Has to be called while drawing, to draw again after each report. */
    fun observe() = version

    private fun quaternion(attitude: FloatArray): FloatArray? {
        val vector = headPose?.convert(attitude, Still) ?: return null
        val angle = sqrt(vector[0] * vector[0] + vector[1] * vector[1] + vector[2] * vector[2])
        val scale = if (angle > 1e-6f) sin(angle / 2f) / angle else 0.5f
        return floatArrayOf(vector[0] * scale, vector[1] * scale, vector[2] * scale, cos(angle / 2f))
    }

    private companion object {
        val Still = FloatArray(3)
    }
}

/** Rotates a point with the head and projects it on a mirror, without allocating anything. */
private class HeadProjection {
    private var qx = 0f
    private var qy = 0f
    private var qz = 0f
    private var qw = 1f

    var x = 0f
        private set
    var y = 0f
        private set

    /** Positive when the point is on the side of the head that faces the mirror. */
    var depth = 0f
        private set

    /** Only does [amount] of the [rotation], which is x, y, z, w. */
    fun rotate(rotation: FloatArray, amount: Float) {
        val x = rotation[0] * amount
        val y = rotation[1] * amount
        val z = rotation[2] * amount
        val w = 1f + (rotation[3] - 1f) * amount
        val length = sqrt(x * x + y * y + z * z + w * w)
        qx = x / length
        qy = y / length
        qz = z / length
        qw = w / length
    }

    fun project(px: Float, py: Float, pz: Float) {
        val tx = 2f * (qy * pz - qz * py)
        val ty = 2f * (qz * px - qx * pz)
        val tz = 2f * (qx * py - qy * px)

        x = px + qw * tx + (qy * tz - qz * ty)
        y = py + qw * ty + (qz * tx - qx * tz)
        depth = -(pz + qw * tz + (qx * ty - qy * tx))
    }
}
