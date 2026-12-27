package me.kavishdevar.librepods.presentation.components.primitives

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.design.buzzing
import me.kavishdevar.librepods.presentation.icons.MaterialIcons

@Composable
fun StyledInputField(
    inputState: TextFieldState,
    focusRequester: FocusRequester,
    placeholder: String = "",
    singleLine: Boolean = true,
    colors: ListItemColors = styledListItemColors()
) {
    TextField(
        state = inputState,
        label = if (placeholder.isNotEmpty()) {
            { Text(text = placeholder) }
        } else null,
        trailingIcon = if (singleLine && inputState.text.isNotEmpty()) {
            {
                IconButton(
                    onClick = buzzing { inputState.clearText() },
                    shapes = IconButtonDefaults.shapes()
                ) {
                    Icon(
                        imageVector = MaterialIcons.Close,
                        contentDescription = stringResource(R.string.clear_text),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        } else null,
        textStyle = MaterialTheme.typography.bodyLarge,
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(minHeightInLines = 4),
        shape = RoundedCornerShape(GroupedListDefaults.OuterCorner),
        contentPadding = if (placeholder.isNotEmpty()) {
            TextFieldDefaults.contentPaddingWithLabel(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp)
        } else {
            TextFieldDefaults.contentPaddingWithoutLabel(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 20.dp)
        },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.containerColor,
            unfocusedContainerColor = colors.containerColor,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        ),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
    )
}
