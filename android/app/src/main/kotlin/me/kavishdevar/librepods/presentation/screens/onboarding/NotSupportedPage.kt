package me.kavishdevar.librepods.presentation.screens.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.BuildConfig
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItem
import me.kavishdevar.librepods.presentation.design.roundedShape
import me.kavishdevar.librepods.presentation.screens.settings.AppInfo
import me.kavishdevar.librepods.presentation.screens.settings.DeviceInfo

@Composable
fun NotSupportedPage(
    bypassCompatibilityCheck: () -> Unit
) {
    OnboardingPageContent(page = "NotSupported", modifier = Modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.not_compatible_update),
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.errorContainer, roundedShape(28.dp))
                .padding(20.dp)
        )
        Text(
            text = stringResource(R.string.not_compatible_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        DeviceInfo()
        AppInfo()
        if (!BuildConfig.PLAY_BUILD) {
            StyledListItem(
                contentText = stringResource(R.string.bypass_compatibility_check),
                onClick = bypassCompatibilityCheck
            )
        }
    }
}
