package me.kavishdevar.librepods.presentation.screens.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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

@Composable
fun PrivacyPolicyPage(
    onForward: () -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Last updated: 27 December 2026",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        PolicyTitle("Overview")

        PolicyText("BudKit does not collect, sell, or share personal information. It has no account, analytics, crash reporting, telemetry, advertising, or tracking.")

        PolicyText("Your heart rate, your recordings, and the places that you save stay on your device. Other apps only get them if you allow it: through Health Connect, or in the settings of BudKit for apps that control it.")

        PolicyTitle("What uses the network")

        PolicyText("Only the sound guide, when it finds the way itself, and only after you allow it:")

        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = 8.dp)
        ) {
            PolicyText("• With \"Follow the streets\" on, your position and your destination are sent to the routing server of FOSSGIS (valhalla1.openstreetmap.de), which answers with the way to walk.")
            PolicyText("• The address that you type is looked up by the geocoder of your phone, which may use the network.")
        }

        PolicyText("When the guide follows a map app instead, it reads the directions in the notification of that app. Other notifications are ignored, and nothing is sent.")

        PolicyTitle("Location")

        PolicyText("It is used by the sound guide while it runs, and to remember where a bud fell, if you turn that on. These places are only kept on your device.")

        PolicyTitle("Reporting a problem")

        PolicyText("The app can open a form on GitHub, filled in with the version of BudKit, the model of your device and its Android build. Nothing is sent until you submit it, and you can edit it before. The privacy policy of GitHub applies there.")

        PolicyTitle("Contact")

        PolicyText("Questions about this policy can be asked at github.com/zeldarrr/budkit/issues.")

        val buttonHeight = ButtonDefaults.MediumContainerHeight
        Button(
            onClick = onForward,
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

        Spacer(modifier = Modifier.height(8.dp))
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
private fun PolicySubtitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMediumEmphasized,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { heading() }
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
