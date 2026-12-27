package me.kavishdevar.librepods.presentation.screens.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.design.buzzing
import me.kavishdevar.librepods.presentation.design.roundedShape

@Composable
fun PrivacyPolicyPage(
    onForward: () -> Unit
) {
    Column(
        modifier = Modifier.padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .clip(roundedShape(28.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.policy_updated),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            PolicyTitle(stringResource(R.string.policy_overview))
            PolicyText(stringResource(R.string.policy_overview_text))
            PolicyText(stringResource(R.string.policy_device_text))
            PolicyText(stringResource(R.string.policy_transfer_text))

            PolicyTitle(stringResource(R.string.policy_network))
            PolicyText(stringResource(R.string.policy_network_text))
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(start = 8.dp)
            ) {
                PolicyText("• " + stringResource(R.string.policy_route_text))
                PolicyText("• " + stringResource(R.string.policy_geocoder_text))
            }
            PolicyText(stringResource(R.string.policy_maps_text))

            PolicyTitle(stringResource(R.string.policy_location))
            PolicyText(stringResource(R.string.policy_location_text))

            PolicyTitle(stringResource(R.string.policy_report))
            PolicyText(stringResource(R.string.policy_report_text))

            PolicyTitle(stringResource(R.string.policy_contact))
            PolicyText(stringResource(R.string.policy_contact_text))
        }

        val buttonHeight = ButtonDefaults.MediumContainerHeight
        Button(
            onClick = buzzing(onClick = onForward),
            shapes = ButtonDefaults.shapesFor(buttonHeight),
            contentPadding = ButtonDefaults.contentPaddingFor(buttonHeight),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = buttonHeight)
        ) {
            Text(
                text = stringResource(R.string.i_agree),
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
        }
    }
}

@Composable
private fun PolicyTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLargeEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(top = 8.dp)
            .semantics { heading() }
    )
}

@Composable
private fun PolicyText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface
    )
}
