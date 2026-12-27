package me.kavishdevar.librepods.presentation.components.primitives

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import me.kavishdevar.librepods.presentation.design.LocalPageIsTight

@Composable
fun StyledList(
    modifier: Modifier = Modifier,
    scrollEnabled: Boolean = false,
    title: String? = null,
    description: String? = null,
    key: Any? = null,
    content: @Composable StyledListScope.() -> Unit
) {
    val scope = StyledListScope()
    key(key) {
        scope.content()
    }

    Column {
        title?.let { StyledSectionTitle(it) }
        description?.let { StyledListDescription(it) }

        // a page that gets tight must have its new height at once, to know whether it fits
        key(LocalPageIsTight.current) {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
                    .clip(RoundedCornerShape(GroupedListDefaults.OuterCorner))
                    .then(if (scrollEnabled) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            ) {
                scope.items.forEachIndexed { index, item ->
                    item(index, scope.items.size)
                }
            }
        }
    }
}

class StyledListScope {
    internal val items =
        mutableListOf<@Composable (Int, Int) -> Unit>()

    fun item(
        content: @Composable (index: Int, count: Int) -> Unit
    ) {
        items += content
    }
}
