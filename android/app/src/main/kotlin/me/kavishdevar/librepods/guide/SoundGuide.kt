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

package me.kavishdevar.librepods.guide

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.kavishdevar.librepods.BuildConfig
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.appfunctions.AppPage
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.utils.HeadTracking
import me.kavishdevar.librepods.tools.Tool
import me.kavishdevar.librepods.tools.ToolService
import me.kavishdevar.librepods.tools.keepReportingHead
import me.kavishdevar.librepods.utils.HeadPose
import me.kavishdevar.librepods.utils.HeadPoseTracker
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TAG = "SoundGuide"

/** @param device to follow the head. Without it, sounds are placed compared to where the user walks */
class SoundGuide(
    private val destination: Destination,
    private val device: AppleDevice?,
    private val followsStreets: Boolean
) : Tool {
    enum class Phase { LOCATING, ROUTING, WALKING, ARRIVED }

    /**
     * @param instruction the last thing that was said
     * @param distanceLeft in meters
     * @param direction where to go, clockwise from the north in degrees
     * @param accuracy of the location, in meters
     * @param satellites used for the location
     * @param isRouteMissing it was wanted, but couldn't be found
     * @param isAudible false without headphones
     */
    data class State(
        val destination: Destination,
        val phase: Phase = Phase.LOCATING,
        val instruction: String? = null,
        val distanceLeft: Float? = null,
        val turn: Turn? = null,
        val distanceToTurn: Float? = null,
        val direction: Float? = null,
        val accuracy: Float? = null,
        val satellites: Int = 0,
        val isRouteMissing: Boolean = false,
        val isAudible: Boolean = true
    )

    override val title = R.string.sound_guide
    override val serviceType = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
    override val page = AppPage.SOUND_GUIDE
    override val macAddress: MacAddress? = null

    private val _state = MutableStateFlow(State(destination))
    val state = _state.asStateFlow()

    /** Whether the user looks at the page: then they face the same way as the phone. */
    @Volatile
    var isPageVisible = false

    // everything below is only used from a single thread
    private val heading = HeadingTracker()
    private var guide: Guide? = null
    private var routeJob: Job? = null
    private var lastLocation: Location? = null
    private var hasHead = false
    private var speed = 0f
    private var lastPlace: LatLon? = null
    private var movedAt = 0f

    override suspend fun run(context: Context, describe: (String) -> Unit) = withContext(Dispatchers.Default.limitedParallelism(1)) {
        val phrases = GuidePhrases(context)
        val player = GuidePlayer(context, device?.settings?.value?.spatialProfile ?: me.kavishdevar.librepods.core.data.SpatialProfile())
        val start = System.nanoTime()
        fun now() = (System.nanoTime() - start) / 1e9f

        val job = launch {
            launch { player.run() }
            launch { player.isAudible.filterNotNull().collect { isAudible -> _state.update { it.copy(isAudible = isAudible) } } }
            launch { locations(context).collect { onLocation(it, now(), this) } }
            launch { satellites(context).collect { count -> _state.update { it.copy(satellites = count) } } }
            launch { phoneAzimuth(context) { lastLocation }.collect { if (isPageVisible && speed < 0.6f) heading.onPhone(it) } }
            if (device != null) {
                launch { device.keepReportingHead() }
                launch { followHead() }
            }
            launch { state.map { it.instruction }.filterNotNull().collectLatest { describe(it) } }
        }

        describe(context.getString(R.string.guide_locating))
        var lastWalk = now()
        var audibleAt = now()
        while (true) {
            delay(200.milliseconds)
            val now = now()
            // Forgotten in a pocket: the location would use the battery for the whole day
            if (state.value.isAudible || isPageVisible) audibleAt = now
            if (isPageVisible) movedAt = now
            if (now - audibleAt > MAX_SILENCE || now - movedAt > MAX_REST) {
                Log.i(TAG, "nobody follows it anymore")
                job.cancel()
                return@withContext
            }

            val guide = guide
            if (guide == null) {
                lastWalk = now
                continue
            }

            // the steps tell how far the user walked. Without them, the speed does
            if (!hasHead && speed > 0.4f) guide.onWalked(speed * (now - lastWalk), heading.heading)
            lastWalk = now

            if (guide.isOffRoute && routeJob?.isActive != true) {
                player.say(phrases.textOf(Phrase.NewRoute))
                routeJob = launch { findRoute(guide.destination) }
            }

            val direction = guide.direction
            val head = heading.heading
            val angle = if (direction != null && head != null) turnBetween(head, direction) else null
            player.direction = angle ?: 0f
            player.isAligned = angle != null && abs(angle) < Guide.ALIGNED * if (player.isAligned) 1.3f else 1f
            player.beacon = guide.beacon(now, angle)

            val phrase = guide.next(now, head)
            if (phrase != null) {
                val text = phrases.textOf(phrase)
                if (phrase is Phrase.Arrived) player.playArrived()
                player.say(text, phrases.sideOf(phrase))
                _state.update { it.copy(instruction = text, phase = if (phrase is Phrase.Arrived) Phase.ARRIVED else it.phase) }
            }
            _state.update {
                it.copy(
                    distanceLeft = guide.distanceLeft,
                    turn = guide.turn,
                    distanceToTurn = guide.distanceToTurn,
                    direction = direction
                )
            }
            if (guide.isArrived) break
        }
        // long enough to hear it
        delay(8.seconds)
        job.cancel()
    }

    private fun onLocation(location: Location, now: Float, scope: CoroutineScope) {
        lastLocation = location
        val position = LatLon(location.latitude, location.longitude)
        speed = if (location.hasSpeed()) location.speed else 0f
        _state.update { it.copy(accuracy = location.accuracy) }
        // the location also moves a bit when the user doesn't
        if (lastPlace?.let { it.distanceTo(position) < maxOf(30f, location.accuracy) } != true) {
            lastPlace = position
            movedAt = now
        }

        val guide = guide
        if (guide == null) {
            // wait for a good one, a route from the wrong street starts with the wrong instructions
            if (routeJob != null || (location.accuracy > 40 && now < 45)) return
            routeJob = scope.launch { findRoute(destination.position) }
            return
        }

        guide.onFix(position, location.accuracy, now)

        val isCourseKnown = location.hasBearing() && speed > 0.7f &&
            (!location.hasBearingAccuracy() || location.bearingAccuracyDegrees < 40)
        if (!isCourseKnown) return
        // people walk along the street, not across it like the location does
        val street = guide.direction?.takeIf { guide.route != null && !guide.isOffRoute }
        heading.onCourse(if (street != null && abs(turnBetween(location.bearing, street)) < 45) street else location.bearing)
    }

    private suspend fun findRoute(to: LatLon) {
        val from = lastLocation?.let { LatLon(it.latitude, it.longitude) } ?: return
        val route = if (followsStreets) {
            if (guide == null) _state.update { it.copy(phase = Phase.ROUTING) }
            Routes.find(from, to)
        } else null
        guide = Guide(to, route)
        Log.i(TAG, "started, ${if (route == null) "in a straight line" else "with ${route.turns.size} turns"}")
        _state.update { it.copy(phase = Phase.WALKING, isRouteMissing = followsStreets && route == null) }
    }

    private suspend fun followHead() = coroutineScope {
        val head = HeadPoseTracker()
        val steps = StepDetector()
        var lastTime = 0UL
        var lastCount = -1
        var missing: Job? = null
        HeadTracking.motionReport.filterNotNull().collect { report ->
            val elapsed = ((report.sensorTimestampUs - lastTime).toLong() / 1e6f).takeIf { it in 0f..1f } ?: 0f
            lastTime = report.sensorTimestampUs
            val pose = head.update(report) ?: return@collect

            heading.onHead(
                right = -HeadPose.heading(pose) * 180 / PI.toFloat(),
                hasRestarted = head.discontinuityCount != lastCount,
                elapsed = elapsed
            )
            lastCount = head.discontinuityCount
            hasHead = true

            val up = report.headFrame.toHead(report.userAcceleration)[2]
            if (steps.add(up, elapsed)) guide?.onWalked(STEP_LENGTH, heading.heading)

            // they stop when they are taken out, or while the microphone is in use
            missing?.cancel()
            missing = launch {
                delay(3.seconds)
                hasHead = false
                heading.onHeadLost()
            }
        }
    }

    companion object {
        private const val STEP_LENGTH = 0.7f // m

        // in seconds, without headphones, and at the same place
        private const val MAX_SILENCE = 5 * 60
        private const val MAX_REST = 20 * 60

        /** The one that is running, if any. */
        val current = ToolService.current.map { it as? SoundGuide }

        val isSupported get() = !BuildConfig.PLAY_BUILD

        fun isAllowed(context: Context) =
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

        fun isLocationOn(context: Context) = context.getSystemService(LocationManager::class.java)?.isLocationEnabled == true

        /** From the satellites, and from the network until these are found. */
        @SuppressLint("MissingPermission") // the page asks for it
        fun locations(context: Context): Flow<Location> = callbackFlow {
            val manager = context.getSystemService(LocationManager::class.java)
            val listener = LocationListener { trySend(it) }
            val request = LocationRequest.Builder(1_000).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
            for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                try {
                    if (manager.hasProvider(provider)) manager.requestLocationUpdates(provider, request, context.mainExecutor, listener)
                } catch (e: SecurityException) {
                    Log.w(TAG, "not allowed to use the location", e)
                }
            }
            awaitClose { manager.removeUpdates(listener) }
        }

        @SuppressLint("MissingPermission")
        private fun satellites(context: Context): Flow<Int> = callbackFlow {
            val manager = context.getSystemService(LocationManager::class.java)
            val callback = object : GnssStatus.Callback() {
                override fun onSatelliteStatusChanged(status: GnssStatus) {
                    trySend((0 until status.satelliteCount).count { status.usedInFix(it) })
                }
            }
            try {
                manager.registerGnssStatusCallback(context.mainExecutor, callback)
            } catch (e: SecurityException) {
                Log.w(TAG, "not allowed to use the location", e)
            }
            awaitClose { manager.unregisterGnssStatusCallback(callback) }
        }.conflate()

        /**
         * Where someone who looks at the phone faces, clockwise from the north in degrees.
         *
         * @param location the compass doesn't exactly point to the north, that depends on the place
         */
        fun phoneAzimuth(context: Context, location: () -> Location? = { null }): Flow<Float> = callbackFlow {
            val manager = context.getSystemService(SensorManager::class.java)
            val matrix = FloatArray(9)
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    SensorManager.getRotationMatrixFromVector(matrix, event.values)
                    // The top of the phone when it lies flat, its back when it's upright. In between, both do.
                    val east = matrix[1] - matrix[2]
                    val north = matrix[4] - matrix[5]
                    if (sqrt(east * east + north * north) < 0.3f) return
                    val declination = location()?.let {
                        GeomagneticField(it.latitude.toFloat(), it.longitude.toFloat(), it.altitude.toFloat(), it.time).declination
                    } ?: 0f
                    trySend(normalizeDegrees(atan2(east, north) * 180 / PI.toFloat() + declination))
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let {
                manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI)
            }
            awaitClose { manager.unregisterListener(listener) }
        }.conflate()
    }
}
