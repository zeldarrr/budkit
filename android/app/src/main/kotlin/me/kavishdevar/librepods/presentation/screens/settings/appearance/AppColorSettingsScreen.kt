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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.materialkolor.PaletteStyle
import com.materialkolor.material3.rememberDynamicColorScheme
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.ColorStyle
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.Feel
import me.kavishdevar.librepods.presentation.design.LocalBuzz
import me.kavishdevar.librepods.presentation.design.MorphingShape
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.design.rememberSliderNotches
import me.kavishdevar.librepods.presentation.design.roundedShape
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
        contrast = settings.contrastLevel,
        onContrastChanged = { value ->
            viewModel.updateSettings {
                it.copy(contrastLevel = value)
            }
        }
    )
}

/** The ones that are easy to tell apart. */
private val paletteStyles = mapOf(
    PaletteStyle.TonalSpot to R.string.palette_soft,
    PaletteStyle.Vibrant to R.string.palette_vivid,
    PaletteStyle.Expressive to R.string.palette_bold,
    PaletteStyle.Monochrome to R.string.palette_gray
)

/** The levels of Android. */
private val contrasts = mapOf(
    0.0 to R.string.contrast_standard,
    0.5 to R.string.contrast_medium,
    1.0 to R.string.contrast_high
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
    contrast: Double,
    onContrastChanged: (Double) -> Unit
) {
    var hue by remember {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(selectedColor.toArgb(), hsl)
        mutableFloatStateOf(hsl[0])
    }
    val currentOnColorChanged by rememberUpdatedState(onColorChanged)

    LaunchedEffect(Unit) {
        snapshotFlow { hue }
            .drop(1) // the saved color
            .debounce(150.milliseconds)
            .collect { currentOnColorChanged(colorOf(it)) }
    }

    val hueColors = remember { (0..360 step 60).map { colorOf(it.toFloat()) } }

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

        AnimatedVisibility(visible = colorStyle == ColorStyle.Custom) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                StyledList {
                    styledListItem(
                        content = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(text = stringResource(R.string.hue), style = MaterialTheme.typography.bodyLargeEmphasized)
                                GradientSlider(
                                    label = stringResource(R.string.hue),
                                    value = hue,
                                    valueRange = 0f..360f,
                                    gradientColors = hueColors,
                                    onValueChange = { hue = it }
                                )
                            }
                        }
                    )
                }

                PaletteStylePicker(
                    selected = paletteStyle,
                    onSelected = onPaletteStyleChanged,
                    seedColor = selectedColor
                )

                StyledChoiceGroup(
                    title = stringResource(R.string.contrast),
                    choices = contrasts.map { (level, label) -> StyledChoice(level, stringResource(label)) },
                    // it was a slider before
                    selected = contrasts.keys.minBy { abs(it - contrast) },
                    onSelected = onContrastChanged
                )
            }
        }
    }
}

/** How strong and light it is doesn't matter: the palette decides. */
private fun colorOf(hue: Float) = Color.hsl(hue = hue.coerceIn(0f, 360f), saturation = 1f, lightness = 0.5f)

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
    val buzz = LocalBuzz.current
    val notches = rememberSliderNotches(valueRange)

    Slider(
        state = state,
        onValueChange = {
            notches.feel(from = value, to = it)?.let(buzz)
            onValueChange(it)
        },
        onValueChangeFinished = notches::reset,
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
    selected: PaletteStyle,
    onSelected: (PaletteStyle) -> Unit,
    seedColor: Color
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val buzz = LocalBuzz.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(roundedShape(28.dp))
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        paletteStyles.forEach { (style, label) ->
            val isSelected = style == selected
            val palette = rememberDynamicColorScheme(seedColor = seedColor, isDark = isDark, isAmoled = false, style = style)
            val containerColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                label = "paletteStyleContainer"
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(roundedShape(20.dp))
                    .background(containerColor)
                    .selectable(selected = isSelected, role = Role.RadioButton) {
                        buzz(Feel.TAP)
                        onSelected(style)
                    }
                    .padding(horizontal = 4.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MorphingShape(
                    polygon = if (isSelected) MaterialShapes.Cookie9Sided else MaterialShapes.Circle,
                    color = palette.primary,
                    modifier = Modifier.size(52.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(12.dp).background(palette.secondaryContainer, CircleShape))
                        Box(Modifier.size(12.dp).background(palette.tertiaryContainer, CircleShape))
                    }
                }
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
