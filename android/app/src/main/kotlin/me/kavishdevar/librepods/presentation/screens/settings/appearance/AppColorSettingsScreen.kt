package me.kavishdevar.librepods.presentation.screens.settings.appearance

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.materialkolor.PaletteStyle
import com.materialkolor.material3.rememberDynamicColorScheme
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.ColorStyle
import me.kavishdevar.librepods.data.app.Design
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItem
import me.kavishdevar.librepods.presentation.components.primitives.StyledScaffold
import me.kavishdevar.librepods.presentation.components.primitives.StyledSectionTitle
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.components.primitives.leadingShapedIcon
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.design.MorphingShape
import me.kavishdevar.librepods.presentation.icons.SettingsIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppSettingsViewModel

@Composable
fun AppColorSettingsRoute(
    viewModel: AppSettingsViewModel,
    navigateBack: (() -> Unit)?
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings = uiState.settings

    AppColorSettingsScreen(
        navigateBack = navigateBack,
        colorStyle = settings.colorStyle,
        onColorStyleChanged = { enabled ->
            viewModel.updateSettings {
                it.copy(colorStyle = enabled)
            }
        },
        selectedColor = settings.overrideMaterialColor,
        onColorChanged = { newColor ->
            viewModel.updateSettings {
                it.copy(overrideMaterialColor = newColor)
            }
        },
        paletteStyle = settings.paletteStyle,
        onPaletteStyleChanged = { style ->
            viewModel.updateSettings {
                it.copy(paletteStyle = style)
            }
        },
        contrastValue = settings.contrastLevel.toFloat(),
        onContrastValueChange = { value ->
            viewModel.updateSettings {
                it.copy(contrastLevel = value.toDouble())
            }
        },
        amoledMode = settings.amoledMode,
        onAmoledModeChanged = { enabled ->
            viewModel.updateSettings {
                it.copy(amoledMode = enabled)
            }
        }
    )
}

private val paletteStyles = listOf(
    PaletteStyle.TonalSpot,
    PaletteStyle.Neutral,
    PaletteStyle.Vibrant,
    PaletteStyle.Expressive,
    PaletteStyle.Rainbow,
    PaletteStyle.FruitSalad,
    PaletteStyle.Monochrome,
    PaletteStyle.Fidelity,
    PaletteStyle.Content
)

@Composable
fun AppColorSettingsScreen(
    navigateBack: (() -> Unit)? = null,
    colorStyle: ColorStyle,
    onColorStyleChanged: (ColorStyle) -> Unit,
    selectedColor: Color,
    onColorChanged: (Color) -> Unit,
    paletteStyle: PaletteStyle,
    onPaletteStyleChanged: (PaletteStyle) -> Unit,
    contrastValue: Float,
    onContrastValueChange: (Float) -> Unit,
    amoledMode: Boolean,
    onAmoledModeChanged: (Boolean) -> Unit
) {
    val scrollState = rememberScrollState()

    val m3eEnabled = LocalDesign.current.system == DesignSystem.Material

    val initialHsl = remember {
        FloatArray(3).apply {
            ColorUtils.colorToHSL(selectedColor.toArgb(), this)
        }
    }

    var hue by remember { mutableFloatStateOf(initialHsl[0]) }
    var saturation by remember { mutableFloatStateOf(initialHsl[1]) }
    var lightness by remember { mutableFloatStateOf(initialHsl[2]) }

    val currentOnColorChanged by rememberUpdatedState(onColorChanged)
    val currentOnContrastValueChange by rememberUpdatedState(onContrastValueChange)

    LaunchedEffect(Unit) {
        snapshotFlow { Triple(hue, saturation, lightness) }
            .drop(1) // the saved color
            .debounce(150.milliseconds)
            .collect { (h, s, l) ->
                currentOnColorChanged(
                    Color.hsl(
                        hue = h.coerceIn(0f, 360f),
                        saturation = s.coerceIn(0f, 1f),
                        lightness = l.coerceIn(0f, 1f)
                    )
                )
            }
    }

    val hueColors = remember {
        listOf(
            Color.hsl(0f, 1f, 0.5f),
            Color.hsl(60f, 1f, 0.5f),
            Color.hsl(120f, 1f, 0.5f),
            Color.hsl(180f, 1f, 0.5f),
            Color.hsl(240f, 1f, 0.5f),
            Color.hsl(300f, 1f, 0.5f),
            Color.hsl(360f, 1f, 0.5f)
        )
    }

    val saturationColors = remember(hue, lightness) {
        val safeL = lightness.coerceIn(0.18f, 0.82f)
        listOf(
            Color.hsl(hue, 0f, safeL),
            Color.hsl(hue, 1f, safeL)
        )
    }

    val lightnessColors = remember(hue, saturation) {
        listOf(
            Color(0xFF0A0A0C),
            Color.hsl(hue, saturation, 0.5f),
            Color(0xFFF8F9FA)
        )
    }

    val contrastSliderValue = remember { mutableFloatStateOf(contrastValue) }

    LaunchedEffect(Unit) {
        snapshotFlow { contrastSliderValue.floatValue }
            .drop(1)
            .debounce(150.milliseconds)
            .collect {
                currentOnContrastValueChange(it)
            }
    }

    StyledScaffold(
        title = stringResource(R.string.app_color),
        navigateBack = navigateBack
    ) { topPadding, bottomPadding ->
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(modifier = Modifier.height(topPadding))

            if (m3eEnabled) {
                PalettePreview(colorStyle)
            }

            StyledChoiceGroup(
                choices = listOf(
                    StyledChoice(ColorStyle.Default, stringResource(R.string.default_option)),
                    StyledChoice(ColorStyle.Wallpaper, stringResource(R.string.wallpaper)),
                    StyledChoice(ColorStyle.Custom, stringResource(R.string.custom))
                ),
                selected = colorStyle,
                onSelected = onColorStyleChanged
            )

            StyledToggle(
                label = stringResource(R.string.black_background),
                checked = amoledMode,
                onCheckedChange = onAmoledModeChanged,
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.DarkMode,
                    polygon = MaterialShapes.Cookie9Sided
                )
            )

            AnimatedVisibility(visible = colorStyle == ColorStyle.Custom) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (m3eEnabled) {
                        PaletteStylePicker(
                            styles = paletteStyles,
                            selected = paletteStyle,
                            onSelected = onPaletteStyleChanged,
                            seedColor = selectedColor
                        )
                    } else {
                        val showPaletteStyles = remember { mutableStateOf(false) }

                        StyledList(key = showPaletteStyles.value) {
                            styledListItem(
                                contentText = stringResource(R.string.palette_style),
                                supportingText = paletteStyle.name,
                                onClick = { showPaletteStyles.value = !showPaletteStyles.value }
                            )

                            if (showPaletteStyles.value) {
                                paletteStyles.forEach { style ->
                                    styledListItem(
                                        contentText = style.name,
                                        selected = paletteStyle == style,
                                        onClick = { onPaletteStyleChanged(style) }
                                    )
                                }
                            }
                        }
                    }

                    if (m3eEnabled) {
                        StyledList {
                            styledListItem(
                                content = {
                                    HSLSliderRow(
                                        label = stringResource(R.string.hue),
                                        valueText = "${hue.toInt()}°",
                                        value = hue,
                                        valueRange = 0f..360f,
                                        gradientColors = hueColors,
                                        onValueChange = {
                                            hue = it
                                        }
                                    )
                                }
                            )

                            styledListItem(
                                content = {
                                    HSLSliderRow(
                                        label = stringResource(R.string.saturation),
                                        valueText = "${(saturation * 100).toInt()}%",
                                        value = saturation,
                                        valueRange = 0f..1f,
                                        gradientColors = saturationColors,
                                        onValueChange = {
                                            saturation = it
                                        }
                                    )
                                }
                            )

                            styledListItem(
                                content = {
                                    HSLSliderRow(
                                        label = stringResource(R.string.lightness),
                                        valueText = "${(lightness * 100).toInt()}%",
                                        value = lightness,
                                        valueRange = 0f..1f,
                                        gradientColors = lightnessColors,
                                        onValueChange = {
                                            lightness = it
                                        }
                                    )
                                }
                            )
                        }
                    } else {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            StyledListItem(
                                onClick = null,
                                title = stringResource(R.string.hue),
                                content = @Composable {
                                    Box(
                                        modifier = Modifier.padding(vertical = 16.dp)
                                    ) {
                                        HSLSlider(
                                            value = hue,
                                            valueRange = 0f..360f,
                                            gradientColors = hueColors,
                                            onValueChange = {
                                                hue = it
                                            }
                                        )
                                    }
                                },
                            )

                            StyledListItem(
                                onClick = null,
                                title = stringResource(R.string.saturation),
                                content = @Composable {
                                    Box(
                                        modifier = Modifier.padding(vertical = 16.dp)
                                    ) {
                                        HSLSlider(
                                            value = saturation,
                                            valueRange = 0f..1f,
                                            gradientColors = saturationColors,
                                            onValueChange = {
                                                saturation = it
                                            }
                                        )
                                    }
                                },
                            )

                            StyledListItem(
                                onClick = null,
                                title = stringResource(R.string.lightness),
                                content = @Composable {
                                    Box(
                                        modifier = Modifier.padding(vertical = 16.dp)
                                    ) {
                                        HSLSlider(
                                            value = lightness,
                                            valueRange = 0f..1f,
                                            gradientColors = lightnessColors,
                                            onValueChange = {
                                                lightness = it
                                            }
                                        )
                                    }
                                },
                            )
                        }
                    }

                    StyledSlider(
                        value = contrastSliderValue.floatValue,
                        valueRange = -1f..1f,
                        onValueChange = {
                            contrastSliderValue.floatValue = it
                        },
                        independent = true,
                        label = stringResource(R.string.contrast)
                    )
                }
            }

            Spacer(modifier = Modifier.height(bottomPadding))
        }
    }
}

@Composable
private fun HSLSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    gradientColors: List<Color>,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLargeEmphasized
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        GradientSlider(
            label = label,
            value = value,
            valueRange = valueRange,
            gradientColors = gradientColors,
            onValueChange = onValueChange
        )
    }
}

/** A Material slider with a color gradient as its track. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GradientSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    gradientColors: List<Color>,
    onValueChange: (Float) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val brush = remember(gradientColors) { Brush.horizontalGradient(gradientColors) }
    val state = remember(valueRange) { SliderState(value, trackRange = valueRange) }
    state.value = value.coerceIn(valueRange)

    Slider(
        state = state,
        onValueChange = onValueChange,
        interactionSource = interactionSource,
        modifier = Modifier.semantics { contentDescription = label },
        thumb = {
            // the container color around the thumb cuts the track
            Box(
                modifier = Modifier
                    .size(width = 16.dp, height = 44.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                SliderDefaults.Thumb(
                    interactionSource = interactionSource,
                    thumbSize = DpSize(4.dp, 44.dp)
                )
            }
        },
        track = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(brush, RoundedCornerShape(10.dp))
            )
        }
    )
}

/** Shows the main colors of the current color scheme. */
@Composable
private fun PalettePreview(colorStyle: ColorStyle) {
    val polygon = when (colorStyle) {
        ColorStyle.Default -> MaterialShapes.Cookie4Sided
        ColorStyle.Wallpaper -> MaterialShapes.Cookie9Sided
        ColorStyle.Custom -> MaterialShapes.SoftBurst
    }
    val colorScheme = MaterialTheme.colorScheme

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colorScheme.surfaceContainerHigh, RoundedCornerShape(28.dp))
            .padding(horizontal = 16.dp, vertical = 24.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(
            colorScheme.primary to colorScheme.primaryContainer,
            colorScheme.secondary to colorScheme.secondaryContainer,
            colorScheme.tertiary to colorScheme.tertiaryContainer
        ).forEach { (color, container) ->
            MorphingShape(
                polygon = polygon,
                color = container,
                modifier = Modifier.size(80.dp)
            ) {
                MorphingShape(
                    polygon = polygon,
                    color = color,
                    modifier = Modifier.size(44.dp)
                )
            }
        }
    }
}

/** The palette styles, each with the colors it gives for [seedColor]. */
@Composable
private fun PaletteStylePicker(
    styles: List<PaletteStyle>,
    selected: PaletteStyle,
    onSelected: (PaletteStyle) -> Unit,
    seedColor: Color
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val haptics = LocalHapticFeedback.current

    Column {
        StyledSectionTitle(
            text = stringResource(R.string.palette_style),
            appleStyle = MaterialTheme.typography.labelMediumEmphasized
        )
        LazyRow(
            state = rememberLazyListState(initialFirstVisibleItemIndex = styles.indexOf(selected).coerceAtLeast(0)),
            modifier = Modifier
                .clip(RoundedCornerShape(28.dp))
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(styles, key = { it.name }) { style ->
                val isSelected = style == selected
                val palette = rememberDynamicColorScheme(seedColor = seedColor, isDark = isDark, isAmoled = false, style = style)
                val containerColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "paletteStyleContainer"
                )

                Column(
                    modifier = Modifier
                        .widthIn(min = 104.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(containerColor)
                        .selectable(selected = isSelected, role = Role.RadioButton) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onSelected(style)
                        }
                        .padding(horizontal = 12.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MorphingShape(
                        polygon = if (isSelected) MaterialShapes.Cookie9Sided else MaterialShapes.Circle,
                        color = palette.primary,
                        modifier = Modifier.size(56.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.size(14.dp).background(palette.secondaryContainer, CircleShape))
                            Box(Modifier.size(14.dp).background(palette.tertiaryContainer, CircleShape))
                        }
                    }
                    Text(
                        text = style.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** A glass thumb on a gradient, for the Apple rendering. */
@Composable
private fun HSLSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    gradientColors: List<Color>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val trackHazeState = rememberHazeState()
    var isDragging by remember { mutableStateOf(false) }

    val rangeSpan = valueRange.endInclusive - valueRange.start
    val fraction = ((value - valueRange.start) / rangeSpan).coerceIn(0f, 1f)

    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 38.dp else 24.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "thumbWidth"
    )
    val trackScale by animateFloatAsState(
        targetValue = if (isDragging) 1.015f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "trackScale"
    )

    val trackHeight = 44.dp
    val trackInset = 4.dp
    val thumbHeight = trackHeight - (trackInset * 2)

    val thumbGlassStyle = remember(isDragging) {
        val base = if (isDragging) GlassStyle.clear else GlassStyle.regular
        base.then {
            tint(Color.White.copy(alpha = if (isDragging) 0.14f else 0.22f))
            shape(CircleShape)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(trackHeight)
            .graphicsLayer {
                scaleX = trackScale
                scaleY = trackScale
            }
            .clip(RoundedCornerShape(percent = 50))
            .pointerInput(valueRange) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isDragging = true

                    fun dispatchFromX(x: Float) {
                        val paddingPx = trackInset.toPx()
                        val currentThumbWidthPx = thumbWidth.toPx()
                        val usableWidth =
                            (size.width - paddingPx * 2 - currentThumbWidthPx).coerceAtLeast(1f)
                        val adjustedX = x - paddingPx - currentThumbWidthPx / 2f
                        val newFraction = (adjustedX / usableWidth).coerceIn(0f, 1f)
                        onValueChange(valueRange.start + newFraction * rangeSpan)
                    }

                    dispatchFromX(down.position.x)

                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        if (change != null && change.pressed) {
                            change.consume()
                            dispatchFromX(change.position.x)
                        }
                    } while (event.changes.any { it.pressed })

                    isDragging = false
                }
            }
    ) {
        val usableTravelDistance = (maxWidth - (trackInset * 2) - thumbWidth).coerceAtLeast(0.dp)
        val thumbOffsetX = trackInset + (usableTravelDistance * fraction)

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(trackHazeState)
        ) {
            drawRect(brush = Brush.horizontalGradient(gradientColors))
        }

        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffsetX.roundToPx(), trackInset.roundToPx()) }
                .size(width = thumbWidth, height = thumbHeight)
                .clip(CircleShape)
                .hazeGlass(
                    input = HazeInput.Sources(trackHazeState),
                    style = thumbGlassStyle
                ),
            contentAlignment = Alignment.Center
        ) {
            val pillHeight by animateDpAsState(
                targetValue = if (isDragging) 6.dp else 14.dp,
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                label = "pillHeight"
            )
            Box(
                modifier = Modifier
                    .size(width = 4.dp, height = pillHeight)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.85f))
            )
        }
    }
}

@Preview
@Composable
fun AppColorSettingsScreenPreview() {
    val colorStyle = remember { mutableStateOf(ColorStyle.Default) }
    val color = remember { mutableStateOf(Color(0xFF00FF40)) }
    val paletteStyle = remember { mutableStateOf(PaletteStyle.parse("TonalSpot")) }
    val contrastValue = remember { mutableFloatStateOf(0.0f) }
    val amoledMode = remember { mutableStateOf(false) }

    LibrePodsTheme(
        design = Design(
            system = DesignSystem.Apple,
            colorStyle = colorStyle.value,
            overrideMaterialColor = color.value,
            paletteStyle = paletteStyle.value,
            contrastLevel = contrastValue.floatValue.toDouble()
        ),
        darkTheme = true
    ) {
        AppColorSettingsScreen(
            colorStyle = colorStyle.value,
            onColorStyleChanged = {
                colorStyle.value = it
            },
            selectedColor = color.value,
            onColorChanged = {
                color.value = it
            },
            paletteStyle = paletteStyle.value,
            onPaletteStyleChanged = {
                paletteStyle.value = it
            },
            contrastValue = contrastValue.floatValue,
            onContrastValueChange = {
                contrastValue.floatValue = it
            },
            amoledMode = amoledMode.value,
            onAmoledModeChanged = {
                amoledMode.value = it
            }
        )
    }
}
