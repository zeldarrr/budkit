package me.kavishdevar.librepods.presentation.screens.apple

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import me.kavishdevar.librepods.BuildConfig
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.audio.RecordingPlayer
import me.kavishdevar.librepods.audio.WavWriter
import me.kavishdevar.librepods.core.data.recording.Recording
import me.kavishdevar.librepods.core.data.recording.RecordingState
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.apple.ElapsedTime
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.LevelHistory
import me.kavishdevar.librepods.presentation.components.apple.PageHero
import me.kavishdevar.librepods.presentation.components.apple.RecordButton
import me.kavishdevar.librepods.presentation.components.apple.Waveform
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.primitives.StyledButton
import me.kavishdevar.librepods.presentation.components.primitives.StyledConfirmationDialog
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItem
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItemOrientation
import me.kavishdevar.librepods.presentation.components.primitives.StyledScaffold
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.icons.LocalIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun RecordingScreenRoute(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?
) {
    val recordingState by viewModel.uiState.collectMappedAsState { it.state.recordingState }

    val history = rememberSaveable(saver = LevelHistory.Saver) { LevelHistory() }

    LaunchedEffect(viewModel, recordingState.isRecording) {
        if (!recordingState.isRecording) {
            history.clear()
            return@LaunchedEffect
        }
        viewModel.uiState
            .map { it.state.microphoneState }
            .distinctUntilChanged()
            .collect { history.add(it.level) }
    }

    // it reads the folder, and it only changes with a recording
    var deletions by remember { mutableIntStateOf(0) }
    val recordings by produceState(emptyList(), viewModel, recordingState.isRecording, deletions) {
        if (!recordingState.isRecording) value = withContext(Dispatchers.IO) { viewModel.recordings() }
    }

    RecordingScreen(
        recordingState = recordingState,
        history = history,
        navigateBack = navigateBack,
        recordings = recordings,
        startRecording = viewModel::startRecording,
        stopRecording = viewModel::stopRecording,
        delete = { if (viewModel.deleteRecording(it)) deletions++ }
    )
}

@Composable
internal fun RecordingScreen(
    recordingState: RecordingState,
    history: LevelHistory,
    navigateBack: (() -> Unit)?,
    recordings: List<Recording>,
    startRecording: () -> Unit,
    stopRecording: () -> Unit,
    delete: (Recording) -> Unit
) {
    val material = LocalDesign.current.system == DesignSystem.Material
    val isRecording = recordingState.isRecording

    val backdrop = rememberLayerBackdrop()
    var recordingToDelete by remember { mutableStateOf<Recording?>(null) }

    StyledScaffold(
        title = stringResource(R.string.recorder),
        navigateBack = navigateBack,
        collapsingTopBar = false
    ) { topPadding, bottomPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (material) Modifier else Modifier.layerBackdrop(backdrop)),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            AnimatedContent(
                targetState = isRecording,
                transitionSpec = { fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec) },
                label = "recording",
                modifier = Modifier.weight(1f)
            ) { recording ->
                if (recording) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 16.dp, end = 16.dp, top = topPadding + 24.dp, bottom = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        if (material) recordingState.recording?.let { ElapsedTime(start = it.createdAt) }

                        Waveform(
                            history = history,
                            color = if (material) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .background(
                                    MaterialTheme.colorScheme.surfaceContainerHigh,
                                    RoundedCornerShape(28.dp)
                                )
                                .padding(vertical = 24.dp)
                                .clipToBounds()
                        )
                    }
                } else {
                    Recordings(
                        recordings = recordings,
                        onDelete = { recordingToDelete = it },
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding + 24.dp, bottom = 24.dp)
                    )
                }
            }

            if (material) {
                RecordButton(
                    recording = isRecording,
                    history = history,
                    onClick = if (isRecording) stopRecording else startRecording
                )
            } else {
                StyledButton(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    onClick = if (isRecording) stopRecording else startRecording
                ) {
                    Text(
                        text = stringResource(if (isRecording) R.string.stop_recording else R.string.start_recording),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
            Spacer(modifier = Modifier.height(bottomPadding))
        }
    }

    val showDeleteDialog = remember(recordingToDelete) { mutableStateOf(recordingToDelete != null) }
    StyledConfirmationDialog(
        showDialog = showDeleteDialog,
        title = stringResource(R.string.delete_recording),
        message = stringResource(R.string.delete_recording_description),
        confirmText = stringResource(R.string.delete),
        onConfirm = {
            recordingToDelete?.let(delete)
            recordingToDelete = null
        },
        onDismiss = { recordingToDelete = null },
        backdrop = backdrop
    )
}

@Composable
private fun Recordings(
    recordings: List<Recording>,
    onDelete: (Recording) -> Unit,
    contentPadding: PaddingValues
) {
    val material = LocalDesign.current.system == DesignSystem.Material
    val context = LocalContext.current

    val player = remember { RecordingPlayer(context) }
    DisposableEffect(player) { onDispose { player.close() } }

    // the file of a deleted one is gone
    LaunchedEffect(recordings) {
        if (player.recording != null && player.recording !in recordings) player.stop()
    }

    val locale = LocalLocale.current.platformLocale
    val formatter = remember(locale) {
        val datePattern = DateFormat.getBestDateTimePattern(locale, "yMMMd")
        val timePattern = DateFormat.getBestDateTimePattern(locale, "jm")
        DateTimeFormatter.ofPattern("$datePattern - $timePattern", locale)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(if (material) 0.dp else 8.dp)
    ) {
        if (material) {
            item(key = "hero") {
                PageHero(
                    icon = ExpressiveIcons.GraphicEq,
                    description = stringResource(R.string.recorder_description)
                )
            }
        }

        itemsIndexed(recordings, key = { _, recording -> recording.uuid.toString() }) { index, recording ->
            val isSelected = player.recording == recording
            val isPlaying = isSelected && player.isPlaying
            val duration = remember(recording) { WavWriter.durationOf(recording.file) }

            val icon = if (isPlaying) LocalIcons.current.Pause else LocalIcons.current.Play
            val action = stringResource(if (isPlaying) R.string.pause else R.string.play)

            Column(modifier = Modifier.animateItem()) {
                StyledListItem(
                    modifier = Modifier.semantics { onClick(label = action, action = null) },
                    title = if (index == 0) stringResource(R.string.recordings) else null,
                    contentText = remember(recording, formatter) {
                        formatter.format(Instant.ofEpochMilli(recording.createdAt.toEpochMilliseconds()).atZone(ZoneId.systemDefault()))
                    },
                    supportingText = when {
                        isSelected && player.hasFailed -> stringResource(R.string.recording_unreadable)
                        else -> DateUtils.formatElapsedTime(duration.milliseconds.inWholeSeconds)
                    },
                    orientation = if (material) StyledListItemOrientation.Vertical else StyledListItemOrientation.Horizontal,
                    leadingContent = shapedLeadingIcon(icon),
                    trailingContent = {
                        if (!material) {
                            Icon(icon, contentDescription = null, modifier = Modifier.padding(start = 12.dp, end = 8.dp).size(16.dp))
                        }
                    },
                    index = if (material) index else 0,
                    count = if (material) recordings.size else 1,
                    onClick = { player.toggle(recording) }
                )

                AnimatedVisibility(visible = isSelected) {
                    RecordingControls(
                        player = player,
                        duration = duration.toInt(),
                        onShare = { context.share(recording) },
                        onOpen = { context.open(recording) },
                        onDelete = { onDelete(recording) },
                        modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingControls(
    player: RecordingPlayer,
    duration: Int,
    onShare: () -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(player.isPlaying) {
        while (player.isPlaying) {
            player.updatePosition()
            delay(50.milliseconds)
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!player.hasFailed && duration > 0) {
            StyledSlider(
                value = player.position.toFloat().coerceIn(0f, duration.toFloat()),
                onValueChange = { player.seekTo(it.toInt()) },
                valueRange = 0f..duration.toFloat(),
                startLabel = DateUtils.formatElapsedTime(player.position / 1000L),
                endLabel = DateUtils.formatElapsedTime(duration / 1000L),
                independent = true
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RecordingAction(Icons.Default.Share, stringResource(R.string.share), onShare)
            RecordingAction(ExpressiveIcons.Layers, stringResource(R.string.open_with), onOpen)
            RecordingAction(Icons.Default.Delete, stringResource(R.string.delete), onDelete, isDestructive = true)
        }
    }
}

@Composable
private fun RowScope.RecordingAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    isDestructive: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val isMaterial = LocalDesign.current.system == DesignSystem.Material
    val contentColor = if (isDestructive) colors.error else if (isMaterial) colors.onSurface else colors.primary

    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(20.dp))
            .background(if (isMaterial) colors.surfaceContainerHigh else colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(22.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private const val RECORDING_TYPE = "audio/wav"

/** With a name that tells what it is, unlike the one of the file. */
private fun Context.uriOf(recording: Recording): Uri {
    val date = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss", Locale.ROOT)
        .format(Instant.ofEpochMilli(recording.createdAt.toEpochMilliseconds()).atZone(ZoneId.systemDefault()))

    return FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.provider", recording.file, "AirPods $date.wav")
}

private fun Context.open(recording: Recording) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uriOf(recording), RECORDING_TYPE)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    startActivity(Intent.createChooser(intent, null))
}

private fun Context.share(recording: Recording) {
    val intent = Intent(Intent.ACTION_SEND)
        .setType(RECORDING_TYPE)
        .putExtra(Intent.EXTRA_STREAM, uriOf(recording))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    startActivity(Intent.createChooser(intent, null))
}
