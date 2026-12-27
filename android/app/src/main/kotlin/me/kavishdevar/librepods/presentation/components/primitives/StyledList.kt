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

/**
 * Inline, for a change of what [content] reads to always build the whole list again. By itself it would only add its items
 * once more to those of the last time, and items that come and go would stay what they were on the screen.
 */
@Composable
internal inline fun StyledList(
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
    StyledListLayout(scope, modifier, scrollEnabled, title, description)
}

@Composable
internal fun StyledListLayout(scope: StyledListScope, modifier: Modifier, scrollEnabled: Boolean, title: String?, description: String?) {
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
