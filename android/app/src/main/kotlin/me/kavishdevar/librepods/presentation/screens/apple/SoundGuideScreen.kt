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

package me.kavishdevar.librepods.presentation.screens.apple

import android.Manifest
import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.guide.Destination
import me.kavishdevar.librepods.guide.Guide
import me.kavishdevar.librepods.guide.GuidePhrases
import me.kavishdevar.librepods.guide.GuideSettings
import me.kavishdevar.librepods.guide.LatLon
import me.kavishdevar.librepods.guide.MapGuide
import me.kavishdevar.librepods.guide.NavigationListener
import me.kavishdevar.librepods.guide.Routes
import me.kavishdevar.librepods.guide.SharedPlace
import me.kavishdevar.librepods.guide.SoundGuide
import me.kavishdevar.librepods.guide.turnBetween
import me.kavishdevar.librepods.presentation.components.apple.BlobShapes
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.MorphingBlob
import me.kavishdevar.librepods.presentation.components.apple.NoticeCard
import me.kavishdevar.librepods.presentation.components.apple.PageButton
import me.kavishdevar.librepods.presentation.components.apple.PageText
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.openAppSettings
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.rememberPermissionRequest
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.components.primitives.StyledInputField
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.tools.ToolService

/** What the user still has to do before a location can be known. */
enum class GuideSetup { DONE, PERMISSION, LOCATION_OFF }

sealed interface SearchResult {
    data object None : SearchResult
    data object Searching : SearchResult
    data object Failed : SearchResult
    data class Found(val places: List<Destination>) : SearchResult
}

/**
 * @param device null if none is connected
 * @param shared what another app shared, see [SharedPlace]
 */
@Composable
fun SoundGuideRoute(
    device: AppleDevice?,
    shared: String?,
    navigateBack: (() -> Unit)?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { (context.applicationContext as LibrePodsApplication).guideStore }
    val settings by store.settings.collectAsState()

    val guide by SoundGuide.current.collectAsState(null)
    val state = guide?.state?.collectAsState()?.value

    val mapGuide by MapGuide.current.collectAsState(null)
    val mapState = mapGuide?.state?.collectAsState()?.value
    val navigation by NavigationListener.navigation.collectAsState()
    var canReadDirections by remember { mutableStateOf(NavigationListener.isAllowed(context)) }
    val mapApps = remember { NavigationListener.installedApps(context) }

    var setup by remember { mutableStateOf(guideSetup(context)) }
    // some systems let the user refuse it, like GrapheneOS
    var isOnline by remember { mutableStateOf(Routes.isAllowed(context)) }
    // what was asked before the location was there, that starts by itself once it is
    var waiting by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun checkSetup() {
        setup = guideSetup(context)
        if (setup == GuideSetup.DONE) waiting?.invoke().also { waiting = null }
    }
    LifecycleResumeEffect(guide) {
        checkSetup()
        isOnline = Routes.isAllowed(context)
        canReadDirections = NavigationListener.isAllowed(context)
        guide?.isPageVisible = true
        onPauseOrDispose { guide?.isPageVisible = false }
    }

    fun turnLocationOn() = context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
    val allowLocation = rememberPermissionRequest(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) {
        checkSetup()
        when (setup) {
            GuideSetup.LOCATION_OFF -> turnLocationOn()
            // refused
            GuideSetup.PERMISSION -> waiting = null
            GuideSetup.DONE -> {}
        }
    }
    fun fixSetup() = when (setup) {
        GuideSetup.PERMISSION -> allowLocation()
        GuideSetup.LOCATION_OFF -> turnLocationOn()
        GuideSetup.DONE -> {}
    }
    fun onceReady(action: () -> Unit) {
        if (setup == GuideSetup.DONE) return action()
        waiting = action
        fixSetup()
    }

    val allowNetwork = rememberPermissionRequest(Manifest.permission.INTERNET) { isOnline = Routes.isAllowed(context) }

    var results by remember { mutableStateOf<SearchResult>(SearchResult.None) }
    val hereName = stringResource(R.string.guide_shared_place)
    val savedName = stringResource(R.string.guide_saved_place)

    fun search(query: String) {
        val place = SharedPlace.of(query) ?: return
        if (place.position != null) {
            results = SearchResult.Found(listOf(Destination(place.search ?: hereName, place.position)))
            return
        }
        results = SearchResult.Searching
        scope.launch { results = findPlaces(context, place.search ?: return@launch) }
    }
    LaunchedEffect(shared) { if (shared != null) search(shared) }

    val azimuth = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(guide != null) {
        if (guide != null) SoundGuide.phoneAzimuth(context).collect { azimuth.floatValue = it }
    }

    var isSaving by remember { mutableStateOf(false) }

    SoundGuideScreen(
        state = state,
        phoneAzimuth = { azimuth.floatValue },
        setup = setup,
        onSetup = ::fixSetup,
        settings = settings,
        onFollowsStreetsChanged = { enabled ->
            store.update { it.copy(followsStreets = enabled) }
            if (enabled && !isOnline) allowNetwork()
        },
        isOnline = isOnline,
        openAppSettings = context::openAppSettings,
        results = results,
        search = ::search,
        start = { destination ->
            onceReady {
                store.update { it.withRecent(destination) }
                ToolService.start(context, SoundGuide(destination, device, settings.followsStreets))
            }
        },
        stop = { ToolService.stop(context) },
        isSaving = isSaving,
        saveHere = {
            onceReady {
                isSaving = true
                scope.launch {
                    val location = withTimeoutOrNull(40.seconds) {
                        SoundGuide.locations(context).first { it.accuracy < 30 }
                    }
                    isSaving = false
                    if (location != null) store.update {
                        it.copy(savedPlace = Destination(savedName, LatLon(location.latitude, location.longitude)))
                    } else android.widget.Toast.makeText(context, R.string.guide_no_location, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        },
        forgetSaved = { store.update { it.copy(savedPlace = null) } },
        mapState = mapState,
        mapApps = {
            MapApps(
                settings = settings,
                isAllowed = canReadDirections,
                apps = mapApps.map { it.first },
                open = { index -> context.startActivity(mapApps[index].second) },
                onFollowsChanged = { enabled ->
                    store.update { it.copy(followsMapApps = enabled) }
                    if (enabled && !canReadDirections) context.startActivity(NavigationListener.settings(context))
                    else NavigationListener.reconnect(context)
                },
                onSpeaksChanged = { enabled -> store.update { it.copy(speaksMapSteps = enabled) } },
                openSettings = { context.startActivity(NavigationListener.settings(context)) },
                // it starts by itself, but not again once it was stopped
                start = if (device != null && navigation != null && mapGuide == null) {
                    { ToolService.start(context, MapGuide(device, store)) }
                } else null
            )
        },
        navigateBack = navigateBack
    )
}

private fun guideSetup(context: Context) = when {
    !SoundGuide.isAllowed(context) -> GuideSetup.PERMISSION
    !SoundGuide.isLocationOn(context) -> GuideSetup.LOCATION_OFF
    else -> GuideSetup.DONE
}

/** With the search engine of the phone. */
private suspend fun findPlaces(context: Context, query: String): SearchResult {
    if (!Geocoder.isPresent()) return SearchResult.Failed
    val places = withTimeoutOrNull(15.seconds) {
        suspendCancellableCoroutine<List<Destination>?> { continuation ->
            Geocoder(context).getFromLocationName(query, 5, object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<android.location.Address>) {
                    continuation.resume(
                        addresses.filter { it.hasLatitude() && it.hasLongitude() }.map { address ->
                            val lines = (0..address.maxAddressLineIndex).map { address.getAddressLine(it) }
                            Destination(
                                lines.joinToString(", ").ifBlank { address.featureName ?: query },
                                LatLon(address.latitude, address.longitude)
                            )
                        }
                    )
                }

                override fun onError(errorMessage: String?) {
                    continuation.resume(null)
                }
            })
        }
    }
    return if (places == null) SearchResult.Failed else SearchResult.Found(places)
}

/** @param state null when it isn't running */
@Composable
fun SoundGuideScreen(
    state: SoundGuide.State?,
    phoneAzimuth: () -> Float,
    setup: GuideSetup,
    onSetup: () -> Unit,
    settings: GuideSettings,
    onFollowsStreetsChanged: (Boolean) -> Unit,
    isOnline: Boolean,
    openAppSettings: () -> Unit,
    results: SearchResult,
    search: (String) -> Unit,
    start: (Destination) -> Unit,
    stop: () -> Unit,
    isSaving: Boolean,
    saveHere: () -> Unit,
    forgetSaved: () -> Unit,
    mapState: MapGuide.State?,
    mapApps: @Composable () -> Unit,
    navigateBack: (() -> Unit)?
) {
    SettingsPage(
        title = stringResource(R.string.sound_guide),
        navigateBack = navigateBack
    ) {
        if (state != null) {
            Walking(state = state, phoneAzimuth = phoneAzimuth, stop = stop)
            return@SettingsPage
        }
        if (mapState != null) {
            FollowingMapApp(state = mapState, stop = stop)
            return@SettingsPage
        }

        // a place that was shared from another app comes with results
        var withMapApp by rememberSaveable { mutableStateOf(results == SearchResult.None) }
        LaunchedEffect(results) { if (results != SearchResult.None) withMapApp = false }

        PageText(text = stringResource(R.string.sound_guide_description))
        StyledChoiceGroup(
            choices = listOf(
                StyledChoice(true, stringResource(R.string.guide_with_app)),
                StyledChoice(false, stringResource(R.string.guide_with_address))
            ),
            selected = withMapApp,
            onSelected = { withMapApp = it }
        )
        if (withMapApp) {
            mapApps()
            return@SettingsPage
        }

        if (setup != GuideSetup.DONE) {
            NoticeCard(
                title = stringResource(R.string.guide_location),
                text = stringResource(
                    if (setup == GuideSetup.PERMISSION) R.string.guide_location_permission else R.string.lost_bud_location_off
                ),
                important = true,
                actionLabel = stringResource(if (setup == GuideSetup.PERMISSION) R.string.allow else R.string.open_settings),
                onAction = onSetup
            )
        }

        val query = rememberTextFieldState()
        StyledInputField(
            inputState = query,
            focusRequester = remember { FocusRequester() },
            placeholder = stringResource(R.string.guide_search)
        )
        if (query.text.isNotBlank()) PageButton(stringResource(R.string.guide_search_button), { search(query.text.toString()) })

        when (results) {
            SearchResult.None -> {}
            SearchResult.Searching -> PageText(text = stringResource(R.string.guide_searching))
            SearchResult.Failed -> PageText(text = stringResource(R.string.guide_search_failed))
            is SearchResult.Found ->
                if (results.places.isEmpty()) PageText(text = stringResource(R.string.guide_not_found))
                else Places(stringResource(R.string.guide_go_to), results.places, start)
        }

        if (settings.recent.isNotEmpty() && results == SearchResult.None) {
            Places(stringResource(R.string.guide_recent), settings.recent, start)
        }

        StyledList(title = stringResource(R.string.guide_come_back)) {
            val saved = settings.savedPlace
            if (saved != null) {
                styledListItem(
                    contentText = stringResource(R.string.guide_back_to_saved),
                    onClick = { start(saved) },
                    leadingContent = shapedLeadingIcon(ExpressiveIcons.Walk, MaterialShapes.SoftBurst)
                )
                styledListItem(contentText = stringResource(R.string.guide_forget_saved), onClick = forgetSaved)
            } else {
                styledListItem(
                    contentText = stringResource(if (isSaving) R.string.guide_saving else R.string.guide_save_here),
                    supportingText = stringResource(R.string.guide_save_here_description),
                    onClick = saveHere,
                    enabled = !isSaving,
                    leadingContent = shapedLeadingIcon(ExpressiveIcons.MyLocation, MaterialShapes.Cookie6Sided)
                )
            }
        }

        StyledToggle(
            label = stringResource(R.string.guide_follow_streets),
            description = stringResource(R.string.guide_follow_streets_description, Routes.SERVER),
            checked = settings.followsStreets,
            onCheckedChange = onFollowsStreetsChanged
        )
        if (settings.followsStreets && !isOnline) {
            NoticeCard(
                title = stringResource(R.string.guide_no_network),
                text = stringResource(R.string.guide_no_network_description),
                important = true,
                actionLabel = stringResource(R.string.open_settings),
                onAction = openAppSettings
            )
        }
    }
}

/** @param start null when there is nothing to start */
@Composable
fun MapApps(
    settings: GuideSettings,
    isAllowed: Boolean,
    apps: List<String>,
    open: (Int) -> Unit,
    onFollowsChanged: (Boolean) -> Unit,
    onSpeaksChanged: (Boolean) -> Unit,
    openSettings: () -> Unit,
    start: (() -> Unit)?
) {
    StyledToggle(
        label = stringResource(R.string.guide_map_apps),
        description = stringResource(R.string.guide_map_apps_description),
        checked = settings.followsMapApps,
        onCheckedChange = onFollowsChanged
    )
    if (!settings.followsMapApps) return

    if (!isAllowed) {
        NoticeCard(
            title = stringResource(R.string.guide_notifications),
            text = stringResource(R.string.guide_notifications_description),
            important = true,
            actionLabel = stringResource(R.string.open_settings),
            onAction = openSettings
        )
        return
    }

    if (start != null) PageButton(stringResource(R.string.guide_follow_now), start)
    if (apps.isNotEmpty()) {
        StyledList {
            apps.forEachIndexed { index, name ->
                styledListItem(
                    contentText = stringResource(R.string.guide_open_app, name),
                    onClick = { open(index) },
                    leadingContent = shapedLeadingIcon(ExpressiveIcons.Walk, MaterialShapes.SoftBurst)
                )
            }
        }
    }
    StyledToggle(
        label = stringResource(R.string.guide_speak),
        description = stringResource(R.string.guide_speak_description),
        checked = settings.speaksMapSteps,
        onCheckedChange = onSpeaksChanged
    )
}

@Composable
private fun FollowingMapApp(state: MapGuide.State, stop: () -> Unit) {
    val context = LocalContext.current
    val phrases = remember(context) { GuidePhrases(context) }

    if (!state.isAudible) {
        PageText(
            title = stringResource(R.string.guide_no_headphones),
            text = stringResource(R.string.guide_no_headphones_description)
        )
    }
    Arrow(direction = if (state.step.isArrival) null else state.step.side, phoneAzimuth = { 0f })
    PageText(
        title = state.step.instruction,
        text = state.step.distance?.let { phrases.distance(it.roundToInt()) } ?: ""
    )
    PageButton(stringResource(R.string.tool_stop), stop)
    PageText(text = stringResource(R.string.guide_map_apps_running))
}

@Composable
private fun Places(title: String, places: List<Destination>, start: (Destination) -> Unit) {
    StyledList(title = title) {
        for (place in places) {
            styledListItem(
                contentText = place.name.substringBefore(','),
                supportingText = place.name.substringAfter(", ", "").ifBlank { null },
                onClick = { start(place) },
                leadingContent = shapedLeadingIcon(ExpressiveIcons.Walk, MaterialShapes.SoftBurst)
            )
        }
    }
}

/** As easy to read as any other guide, for those who take a look at the phone. */
@Composable
private fun Walking(state: SoundGuide.State, phoneAzimuth: () -> Float, stop: () -> Unit) {
    val context = LocalContext.current
    val phrases = remember(context) { GuidePhrases(context) }

    if (!state.isAudible) {
        PageText(
            title = stringResource(R.string.guide_no_headphones),
            text = stringResource(R.string.guide_no_headphones_description)
        )
    }

    Arrow(direction = state.direction, phoneAzimuth = phoneAzimuth)

    PageText(
        title = state.instruction ?: stringResource(
            if (state.phase == SoundGuide.Phase.ROUTING) R.string.guide_routing else R.string.guide_locating
        ),
        text = when {
            state.phase == SoundGuide.Phase.LOCATING && state.accuracy == null -> stringResource(R.string.guide_locating_description)
            state.distanceLeft != null -> stringResource(
                R.string.guide_left, phrases.distance(Guide.rounded(state.distanceLeft)), state.destination.name.substringBefore(',')
            )
            else -> state.destination.name
        }
    )

    val turn = state.turn
    if (turn != null && state.distanceToTurn != null) {
        StyledList {
            styledListItem(
                contentText = phrases.turn(turn).replaceFirstChar { it.uppercase() },
                supportingText = phrases.distance(Guide.rounded(state.distanceToTurn))
            )
        }
    }

    PageButton(stringResource(R.string.tool_stop), stop)

    if (state.isRouteMissing) PageText(text = stringResource(R.string.guide_no_route))
    PageText(
        text = if (state.accuracy == null) stringResource(R.string.guide_satellites, state.satellites)
        else stringResource(R.string.guide_accuracy, state.accuracy.roundToInt(), state.satellites)
    )
}

/** Points to where to go, for someone who holds the phone in front of them. */
@Composable
private fun Arrow(direction: Float?, phoneAzimuth: () -> Float) {
    val colors = MaterialTheme.colorScheme
    val factor = if (isCompact()) 0.6f else 1f
    val currentDirection by rememberUpdatedState(direction)

    Box(modifier = Modifier.fillMaxWidth().padding(vertical = if (isCompact()) 0.dp else 8.dp), contentAlignment = Alignment.Center) {
        MorphingBlob(
            shapes = BlobShapes.Accent,
            color = if (direction == null) colors.surfaceContainerHighest else colors.primaryContainer,
            modifier = Modifier.size(200.dp * factor)
        )
        if (direction == null) {
            Icon(
                imageVector = ExpressiveIcons.MyLocation,
                contentDescription = null,
                modifier = Modifier.size(72.dp * factor),
                tint = colors.onSurfaceVariant
            )
        } else {
            Spacer(
                modifier = Modifier
                    .size(104.dp * factor)
                    .graphicsLayer { rotationZ = turnBetween(phoneAzimuth(), currentDirection ?: 0f) }
                    .drawBehind {
                        val path = Path().apply {
                            moveTo(size.width / 2, 0f)
                            lineTo(size.width * 0.88f, size.height)
                            lineTo(size.width / 2, size.height * 0.78f)
                            lineTo(size.width * 0.12f, size.height)
                            close()
                        }
                        drawPath(path, colors.onPrimaryContainer)
                    }
            )
        }
    }
}
