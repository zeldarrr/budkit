package me.kavishdevar.librepods.presentation.screens.intro

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.common.ShapeArtwork
import me.kavishdevar.librepods.presentation.design.buzzing
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import kotlin.math.roundToInt

/** To see it again, from the settings. */
@Composable
fun IntroScreen(navigateBack: () -> Unit) {
    val state = rememberIntroState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter
    ) {
        IntroPage(state = state, modifier = Modifier.widthIn(max = 640.dp)) {
            FilledTonalIconButton(
                onClick = buzzing { state.restart() },
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(BigButtonHeight)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.play_again),
                    modifier = Modifier.size(ButtonDefaults.iconSizeFor(BigButtonHeight))
                )
            }
            BigButton(text = stringResource(R.string.done), icon = null, onClick = navigateBack, modifier = Modifier.weight(1f))
        }
    }
}

/**
 * The AirPods come out of their case, then the name of the app and [buttons] appear.
 *
 * The scene is drawn on the whole window, also behind what's around this page: the shapes would be cut off otherwise.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun IntroPage(state: IntroState, modifier: Modifier = Modifier, buttons: @Composable RowScope.() -> Unit) {
    val window = LocalWindowInfo.current.containerSize
    var top by remember { mutableStateOf<Float?>(null) }

    Box(modifier = modifier.fillMaxSize().onPlaced { top = it.positionInRoot().y }) {
        if (!state.hasFailed) IntroStage(
            state = state,
            modifier = Modifier
                .matchParentSize()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(Constraints.fixed(window.width, window.height))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place((constraints.maxWidth - window.width) / 2, -(top ?: 0f).roundToInt())
                    }
                }
        )

        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // the scene gets the space that the text leaves
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onPlaced {
                            state.freeTop = it.positionInRoot().y
                            state.freeHeight = it.size.height.toFloat()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val size = minOf(maxWidth * 0.9f, maxHeight, 340.dp)
                    if (state.hasFailed && size >= 80.dp) ShapeArtwork(imageVector = MaterialIcons.AirPodsPro3, size = size)
                }
                Welcome(state)
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .hurriedUntil(state, IntroTimeline.TITLE + 0.6f)
                    .appearing(state, IntroTimeline.TITLE + 0.5f),
                content = buttons
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Welcome(state: IntroState) {
    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.welcome_to_appname),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.appearing(state, IntroTimeline.TITLE - 0.15f)
        )
        var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.displayLargeEmphasized,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(
                minFontSize = 28.sp,
                maxFontSize = MaterialTheme.typography.displayLargeEmphasized.fontSize
            ),
            onTextLayout = { layout = it },
            modifier = Modifier
                .semantics { heading() }
                .lettersAppearing(state, IntroTimeline.TITLE) { layout }
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.app_description),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.appearing(state, IntroTimeline.TITLE + 0.35f)
        )
    }
}

/** Jumps in from below at [start]. Nothing is measured again: only what's drawn moves. */
private fun Modifier.appearing(state: IntroState, start: Float) = graphicsLayer {
    val shown = IntroTimeline.appearance(state.time, start)
    alpha = (shown * 1.5f).coerceIn(0f, 1f)
    translationY = (1 - shown) * 40.dp.toPx()
    scaleX = 0.8f + 0.2f * shown
    scaleY = scaleX
}

/** One letter after the other. The same text is drawn several times, each time only one letter of it. */
private fun Modifier.lettersAppearing(state: IntroState, start: Float, layout: () -> TextLayoutResult?) = drawWithContent {
    val time = state.time
    val text = layout()
    if (time > start + 1.5f) return@drawWithContent drawContent()
    if (time < start || text == null) return@drawWithContent

    repeat(text.layoutInput.text.length) { i ->
        val shown = IntroTimeline.appearance(time, start + 0.05f * i)
        if (shown <= 0.01f) return@repeat
        val box = text.getBoundingBox(i)
        withTransform({
            translate(top = (1 - shown) * box.height * 0.8f)
            scale(shown, shown, pivot = box.bottomCenter)
            clipRect(box.left, box.top, box.right, box.bottom)
        }) { this@drawWithContent.drawContent() }
    }
}

/** Before [start], a finger only makes the rest go faster: what's here can't be seen yet. */
private fun Modifier.hurriedUntil(state: IntroState, start: Float) = pointerInput(state, start) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (state.time >= start) continue
            if (event.type == PointerEventType.Press) state.hurry()
            event.changes.forEach { it.consume() }
        }
    }
}

/** The main button of the page. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BigButton(text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = buzzing(onClick = onClick),
        shapes = ButtonDefaults.shapesFor(BigButtonHeight),
        contentPadding = ButtonDefaults.contentPaddingFor(BigButtonHeight),
        modifier = modifier.heightIn(min = BigButtonHeight)
    ) {
        Text(text = text, style = MaterialTheme.typography.headlineSmallEmphasized)
        if (icon == null) return@Button
        Spacer(modifier = Modifier.size(ButtonDefaults.iconSpacingFor(BigButtonHeight)))
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(BigButtonHeight)))
    }
}

private val BigButtonHeight = 80.dp
