package me.kavishdevar.librepods.presentation.design

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import me.kavishdevar.librepods.R

private const val TITLE_WEIGHT = 700
private const val STRONG_TITLE_WEIGHT = 800

/** The styles of Material with the rounded font of the app. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun typography(textScale: Float): Typography {
    val title = TITLE_WEIGHT
    val strongTitle = STRONG_TITLE_WEIGHT

    fun TextStyle.with(weight: Int, extraWidth: Float = 0f, tight: Boolean = false) = copy(
        fontFamily = fontFamily(weight, extraWidth, opticalSize = fontSize.value),
        fontWeight = FontWeight(weight),
        fontSize = fontSize * textScale,
        lineHeight = lineHeight * textScale,
        letterSpacing = if (tight) (-0.01f * fontSize.value).sp else 0.sp
    )

    return Typography().run {
        copy(
            displayLarge = displayLarge.with(title, tight = true),
            displayMedium = displayMedium.with(title, tight = true),
            displaySmall = displaySmall.with(title, tight = true),
            headlineLarge = headlineLarge.with(title, tight = true),
            headlineMedium = headlineMedium.with(title, tight = true),
            headlineSmall = headlineSmall.with(title),
            titleLarge = titleLarge.with(title),
            titleMedium = titleMedium.with(title),
            titleSmall = titleSmall.with(title),
            bodyLarge = bodyLarge.with(400),
            bodyMedium = bodyMedium.with(400),
            bodySmall = bodySmall.with(400),
            labelLarge = labelLarge.with(500),
            labelMedium = labelMedium.with(500),
            labelSmall = labelSmall.with(500),

            displayLargeEmphasized = displayLargeEmphasized.with(strongTitle, 12f, tight = true),
            displayMediumEmphasized = displayMediumEmphasized.with(strongTitle, 12f, tight = true),
            displaySmallEmphasized = displaySmallEmphasized.with(strongTitle, 12f, tight = true),
            headlineLargeEmphasized = headlineLargeEmphasized.with(strongTitle, 8f, tight = true),
            headlineMediumEmphasized = headlineMediumEmphasized.with(strongTitle, 8f, tight = true),
            headlineSmallEmphasized = headlineSmallEmphasized.with(strongTitle, 6f),
            titleLargeEmphasized = titleLargeEmphasized.with(title, 4f),
            titleMediumEmphasized = titleMediumEmphasized.with(title, 4f),
            titleSmallEmphasized = titleSmallEmphasized.with(title, 4f),
            bodyLargeEmphasized = bodyLargeEmphasized.with(600),
            bodyMediumEmphasized = bodyMediumEmphasized.with(600),
            bodySmallEmphasized = bodySmallEmphasized.with(600),
            labelLargeEmphasized = labelLargeEmphasized.with(700),
            labelMediumEmphasized = labelMediumEmphasized.with(700),
            labelSmallEmphasized = labelSmallEmphasized.with(700)
        )
    }
}

@OptIn(ExperimentalTextApi::class)
private fun fontFamily(weight: Int, extraWidth: Float, opticalSize: Float) = FontFamily(
    Font(
        resId = R.font.google_sans_flex,
        weight = FontWeight(weight),
        variationSettings = FontVariation.Settings(
            FontVariation.weight(weight),
            FontVariation.width(100f + extraWidth),
            // the ends of the letters are round
            FontVariation.Setting("ROND", 100f),
            FontVariation.Setting("opsz", opticalSize)
        )
    )
)
