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

package me.kavishdevar.librepods.presentation.components.primitives

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.data.app.Design
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.design.LocalAccessibilitySettings
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.icons.LocalIcons

@Composable
fun StyledToggle(
    modifier: Modifier = Modifier,
    title: String? = null,
    label: String,
    description: String? = null,
    checked: Boolean = false,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    header: Boolean = false,
    colors: ListItemColors = styledToggleColors(header),
    leadingContent: (@Composable () -> Unit)? = null
) {
    val design = LocalDesign.current
    val m3eEnabled = design.system == DesignSystem.Material

    Column(modifier = Modifier.padding(vertical = 12.dp)) {
        title?.let {
            StyledSectionTitle(
                text = it,
                appleStyle = MaterialTheme.typography.bodyMediumEmphasized,
                appleBackground = Color.Transparent
            )
        }
        Column(
            modifier = modifier
                .fillMaxWidth()
                .then(
                    if (m3eEnabled) Modifier else Modifier
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(28.dp))
                        .clip(RoundedCornerShape(28.dp))
                )
        ) {
            StyledToggleContent(
                modifier = Modifier,
                label = label,
                description = if (m3eEnabled) description else null,
                checked = checked,
                enabled = enabled,
                onCheckedChange = onCheckedChange,
                index = 0,
                count = 1,
                header = header,
                colors = colors,
                leadingContent = leadingContent
            )
        }
        if (description != null && !m3eEnabled) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = MaterialTheme.colorScheme.onBackground.copy(0.6f),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}

@Composable
fun StyledListScope.styledToggle(
    modifier: Modifier = Modifier,
    label: String,
    description: String? = null,
    checked: Boolean = false,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    colors: ListItemColors = styledToggleColors(),
    leadingContent: (@Composable () -> Unit)? = null
) {
    item { index, count ->
        StyledToggleContent(
            modifier = modifier,
            label = label,
            description = description,
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            index = index,
            count = count,
            colors = colors,
            leadingContent = leadingContent
        )
    }
}

@Composable
private fun StyledToggleContent(
    modifier: Modifier,
    label: String,
    description: String? = null,
    checked: Boolean = false,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    index: Int,
    count: Int,
    header: Boolean = false,
    colors: ListItemColors = styledToggleColors(header),
    leadingContent: (@Composable () -> Unit)? = null
) {
    val currentChecked by rememberUpdatedState(checked)

    val design = LocalDesign.current

    val haptics = LocalHapticFeedback.current

    val m3eEnabled = design.system == DesignSystem.Material

    if (m3eEnabled) {
        val interactionSource = remember { MutableInteractionSource() }

        Column (modifier = modifier) {
            SegmentedListItem(
                shapes = if (header) headerToggleShapes() else GroupedListDefaults.shapes(index, count, morphWhenSelected = false),
                checked = checked,
                onCheckedChange = {
                    haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onCheckedChange(it)
                },
                leadingContent = leadingContent,
                trailingContent = {
                    // the whole item can be toggled, so the switch only shows the state
                    Switch(
                        checked = checked,
                        onCheckedChange = null,
                        enabled = enabled,
                        interactionSource = interactionSource,
                        thumbContent = if (checked || LocalAccessibilitySettings.current.differentiateWithoutColor) {
                            {
                                Icon(
                                    imageVector = if (checked) LocalIcons.current.Check else LocalIcons.current.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        } else null
                    )
                },
                supportingContent = description?.let {
                    {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                },
                content = {
                    Text(
                        text = label,
                        style = if (header) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.bodyLargeEmphasized,
                    )
                },
                enabled = enabled,
                verticalAlignment = Alignment.CenterVertically,
                contentPadding = if (header) HeaderTogglePadding else ListItemDefaults.ContentPadding,
                interactionSource = interactionSource,
                modifier = Modifier
                    .heightIn(min = if (header) 80.dp else GroupedListDefaults.MinItemHeight)
                    .semantics { role = Role.Switch },
                colors = colors
            )
            if (index + 1 != count) {
                Spacer(modifier = Modifier.height(GroupedListDefaults.Gap))
            }
        }
    } else {
        val scope = rememberCoroutineScope()
        val isPressed = remember { mutableStateOf(false) }
        Column (modifier = modifier) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        shape = RoundedCornerShape(28.dp),
                        color = if (isPressed.value) Color(0xFFE0E0E0) else Color.Transparent
                    )
                    .padding(16.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                isPressed.value = true
                                tryAwaitRelease()
                                isPressed.value = false
                            }
                        )
                    }
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) {
                        if (enabled) {
                            scope.launch { haptics.performHapticFeedback(if (!currentChecked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff) }
                            onCheckedChange(!currentChecked)
                        }
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                leadingContent?.let {
                    it()
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )

                    if (description != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onBackground.copy(0.8f)
                        )
                    }
                }

                StyledSwitch(
                    checked = checked,
                    enabled = enabled,
                    onCheckedChange = {
                        if (enabled) {
                            onCheckedChange(it)
                        }
                    },
                    backgroundColor = colors.containerColor
                )
            }
            if (index+1 != count) {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = Color(0x40888888),
                    modifier = Modifier
                        .padding(start = 12.dp,end = 12.dp)
                )
            }
        }
    }
}

private val HeaderTogglePadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp)

/** The main toggle of a screen is a pill, and gets smaller corners while it is pressed. */
@Composable
private fun headerToggleShapes(): ListItemShapes {
    val defaults = ListItemDefaults.shapes()
    return remember(defaults) {
        val shape = RoundedCornerShape(40.dp)
        val pressedShape = RoundedCornerShape(20.dp)
        defaults.copy(
            shape = shape,
            selectedShape = shape,
            pressedShape = pressedShape,
            focusedShape = pressedShape,
            hoveredShape = shape
        )
    }
}

@Preview(name = "List", group = "Apple")
@Composable
fun StyledToggleAppleListPreview() {
    val checked = remember { mutableStateOf(false) }
    LibrePodsTheme(design = Design(system = DesignSystem.Apple)) {
        StyledList {
            styledToggle(
                label = "Apple Styled List",
                description = "This is an example description for the styled toggle.",
                checked = checked.value,
                onCheckedChange = { checked.value = !checked.value }
            )
        }
    }
}

@Preview(name = "Normal", group = "Apple")
@Composable
fun StyledToggleApplePreview() {
    val checked = remember { mutableStateOf(false) }
    LibrePodsTheme(design = Design(system = DesignSystem.Apple)) {
        StyledToggle(
            label = "Apple",
            description = "This is an example description for the styled toggle.",
            checked = checked.value,
            onCheckedChange = { checked.value = !checked.value }
        )
    }
}

@Preview(name = "List", group = "Apple")
@Composable
fun StyledToggleM3EListPreview() {
    val checked = remember { mutableStateOf(false) }
    LibrePodsTheme(design = Design(system = DesignSystem.Material)) {
        StyledList {
            styledToggle(
                label = "Apple Styled List",
//                description = "This is an example description for the styled toggle.",
                checked = checked.value,
                onCheckedChange = { checked.value = !checked.value }
            )
        }
    }
}

@Preview(name = "Normal", group = "Material")
@Composable
fun StyledToggleM3EPreview() {
    val checked = remember { mutableStateOf(false) }
    LibrePodsTheme(design = Design(system = DesignSystem.Material)) {
        StyledToggle(
            label = "Material",
            description = "This is an example description for the styled toggle.",
            checked = checked.value,
            onCheckedChange = { checked.value = !checked.value }
        )
    }
}
