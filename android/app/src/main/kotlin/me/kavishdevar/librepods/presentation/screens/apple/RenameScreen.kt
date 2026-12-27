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

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.primitives.StyledInputField
import me.kavishdevar.librepods.presentation.components.primitives.StyledScaffold
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import kotlin.time.Duration.Companion.seconds

@OptIn(FlowPreview::class)
@Composable
fun RenameScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    // only what it was when the screen was opened
    val initialName = remember { viewModel.uiState.value.metadata.name }

    StyledScaffold(
        title = stringResource(R.string.name),
        navigateBack = navigateBack
    ) { topPadding, bottomPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(topPadding))

            val textFieldState = rememberTextFieldState(initialText = initialName)

            // AirPods are renamed once the user is done typing, not at every letter, and never to nothing
            val rename = {
                val name = textFieldState.text.toString().trim()
                if (name.isNotEmpty() && name != viewModel.uiState.value.metadata.name) viewModel.renameDevice(name)
            }

            LaunchedEffect(textFieldState) {
                snapshotFlow { textFieldState.text.toString() }
                    .drop(1)
                    .debounce(1.seconds)
                    .collect { rename() }
            }

            DisposableEffect(textFieldState) {
                onDispose { rename() }
            }

            StyledInputField(
                textFieldState,
                focusRequester
            )

            Spacer(modifier = Modifier.height(bottomPadding))

        }
    }
}
