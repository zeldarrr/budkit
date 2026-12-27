package me.kavishdevar.librepods.presentation.screens.settings.appearance

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.materialkolor.PaletteStyle
import com.materialkolor.material3.rememberDynamicColorScheme
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.ColorStyle
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledSectionTitle
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.components.primitives.leadingShapedIcon
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.MorphingShape
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.design.roundedShape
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

    SettingsPage(
        title = stringResource(R.string.colors),
        navigateBack = navigateBack
    ) {
        PalettePreview(colorStyle)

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
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                PaletteStylePicker(
                    styles = paletteStyles,
                    selected = paletteStyle,
                    onSelected = onPaletteStyleChanged,
                    seedColor = selectedColor
                )

                StyledList {
                    styledListItem(
                        content = {
                            HSLSliderRow(
                                label = stringResource(R.string.hue),
                                valueText = "${hue.toInt()}°",
                                value = hue,
                                valueRange = 0f..360f,
                                gradientColors = hueColors,
                                onValueChange = { hue = it }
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
                                onValueChange = { saturation = it }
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
                                onValueChange = { lightness = it }
                            )
                        }
                    )
                }

                StyledSlider(
                    value = contrastSliderValue.floatValue,
                    valueRange = -1f..1f,
                    onValueChange = { contrastSliderValue.floatValue = it },
                    label = stringResource(R.string.contrast)
                )
            }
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
            .background(colorScheme.surfaceContainerHigh, roundedShape(28.dp))
            .padding(horizontal = 16.dp, vertical = if (isCompact()) 14.dp else 24.dp),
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
                modifier = Modifier.size(if (isCompact()) 60.dp else 80.dp)
            ) {
                MorphingShape(
                    polygon = polygon,
                    color = color,
                    modifier = Modifier.size(if (isCompact()) 34.dp else 44.dp)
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
            text = stringResource(R.string.palette_style)
        )
        LazyRow(
            state = rememberLazyListState(initialFirstVisibleItemIndex = styles.indexOf(selected).coerceAtLeast(0)),
            modifier = Modifier
                .clip(roundedShape(28.dp))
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
                        .clip(roundedShape(20.dp))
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
