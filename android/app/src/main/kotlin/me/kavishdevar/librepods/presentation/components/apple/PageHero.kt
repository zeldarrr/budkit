package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.design.buzzing
import me.kavishdevar.librepods.presentation.design.isCompact

/** The top of a page: what it's about on a big shape, and [description]. */
@Composable
internal fun PageHero(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    description: String? = null,
    shapes: List<RoundedPolygon> = BlobShapes.Accent
) {
    val compact = isCompact()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = if (compact) 0.dp else 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            MorphingBlob(
                shapes = shapes,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier.size(if (compact) 88.dp else 144.dp)
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(if (compact) 40.dp else 64.dp),
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }

        if (description != null) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}

/** Something that the user has to know, and maybe to do. [important] is for what doesn't work without it. */
@Composable
internal fun NoticeCard(
    text: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    important: Boolean = false,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    onIgnore: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.largeIncreased,
        color = if (important) colors.errorContainer else colors.secondaryContainer,
        contentColor = if (important) colors.onErrorContainer else colors.onSecondaryContainer
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (title != null) Text(text = title, style = MaterialTheme.typography.titleMediumEmphasized)
            Text(text = text, style = MaterialTheme.typography.bodyMedium)
            if (actionLabel != null) FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            ) {
                if (onIgnore != null) TextButton(onClick = buzzing(onClick = onIgnore), shapes = ButtonDefaults.shapes()) {
                    Text(text = stringResource(R.string.ignore), color = LocalContentColor.current)
                }
                Button(
                    onClick = buzzing(onClick = onAction),
                    shapes = ButtonDefaults.shapes(),
                    colors = if (important) {
                        ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)
                    } else ButtonDefaults.buttonColors()
                ) {
                    Text(text = actionLabel)
                }
            }
        }
    }
}
