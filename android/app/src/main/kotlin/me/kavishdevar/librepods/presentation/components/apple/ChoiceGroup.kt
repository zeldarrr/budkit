package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.LocalDesign

// more than this doesn't fit in one row
private const val MAX_CONNECTED = 3
private const val MAX_CONNECTED_FONT_SCALE = 1.3f

/**
 * One choice between a few short options. The Material design has buttons, which are connected if there are only
 * a few of them, the Apple one has a list.
 */
@Composable
internal fun <T> ChoiceGroup(
    title: String,
    options: Map<T, String>,
    selected: T?,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: (T) -> Boolean = { true }
) {
    if (LocalDesign.current.system != DesignSystem.Material) {
        StyledList(title = title, description = description, modifier = modifier) {
            options.forEach { (option, label) ->
                styledListItem(
                    contentText = label,
                    selected = selected == option,
                    onClick = { onSelected(option) },
                    enabled = enabled(option)
                )
            }
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraLarge)
            .padding(16.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() }
        )
        if (description != null) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }

        val connected = options.size <= MAX_CONNECTED && LocalDensity.current.fontScale <= MAX_CONNECTED_FONT_SCALE
        if (connected) {
            Row(
                modifier = Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    // a label that needs two lines makes the others as high
                    .height(IntrinsicSize.Max)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
            ) {
                options.entries.forEachIndexed { index, (option, label) ->
                    ChoiceButton(
                        label = label,
                        selected = selected == option,
                        onSelected = { onSelected(option) },
                        enabled = enabled(option),
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            options.size - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        } else {
            FlowRow(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                options.forEach { (option, label) ->
                    ChoiceButton(
                        label = label,
                        selected = selected == option,
                        onSelected = { onSelected(option) },
                        enabled = enabled(option),
                        shapes = ToggleButtonDefaults.shapesFor(ButtonDefaults.MinHeight),
                        contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChoiceButton(
    label: String,
    selected: Boolean,
    onSelected: () -> Unit,
    enabled: Boolean,
    shapes: ToggleButtonShapes,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current

    ToggleButton(
        checked = selected,
        onCheckedChange = {
            if (it) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onSelected()
            }
        },
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { role = Role.RadioButton },
        enabled = enabled,
        shapes = shapes,
        colors = ToggleButtonDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        contentPadding = contentPadding
    ) {
        Text(text = label, textAlign = TextAlign.Center)
    }
}
