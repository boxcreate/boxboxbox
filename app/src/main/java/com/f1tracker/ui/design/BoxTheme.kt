package com.f1tracker.ui.design

import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Applies the BOX BOX BOX design system: a dark Material 3 colour scheme mapped to [BoxColors],
 * Archivo and Saira typography, and the extra tokens available through [BoxTheme.colors] and [BoxTheme.type].
 */
@Composable
fun BoxTheme(content: @Composable () -> Unit) {
    val colors = remember { BoxColors() }
    val typography = remember { boxTypography() }
    CompositionLocalProvider(
        LocalBoxColors provides colors,
        LocalBoxTypography provides typography,
    ) {
        MaterialTheme(
            colorScheme = remember(colors) { colors.toMaterialColorScheme() },
            typography = remember(typography) { typography.toMaterialTypography() },
            shapes = BoxMaterialShapes,
        ) {
            CompositionLocalProvider(
                LocalContentColor provides colors.text,
                LocalIndication provides BoxPressIndication,
                content = content,
            )
        }
    }
}

/** Accessors for the active design tokens. */
object BoxTheme {
    /** Colour tokens. */
    val colors: BoxColors
        @Composable @ReadOnlyComposable get() = LocalBoxColors.current

    /** Text styles. */
    val type: BoxTypography
        @Composable @ReadOnlyComposable get() = LocalBoxTypography.current

    /** Corner shapes. */
    val shapes: BoxShapes get() = BoxShapes

    /** Layout dimensions. */
    val dimens: BoxDimens get() = BoxDimens
}

private val BoxMaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(32.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private fun BoxColors.toMaterialColorScheme(): ColorScheme = darkColorScheme(
    primary = pink,
    onPrimary = onPink,
    primaryContainer = raised,
    onPrimaryContainer = text,
    inversePrimary = pink,
    secondary = raised,
    onSecondary = text,
    secondaryContainer = tile,
    onSecondaryContainer = text,
    tertiary = purple,
    onTertiary = ground,
    tertiaryContainer = tile,
    onTertiaryContainer = text,
    background = ground,
    onBackground = text,
    surface = card,
    onSurface = text,
    surfaceVariant = tile,
    onSurfaceVariant = text2,
    surfaceTint = Color.Transparent,
    inverseSurface = text,
    inverseOnSurface = ground,
    error = live,
    onError = onLive,
    errorContainer = tile,
    onErrorContainer = lost,
    outline = divider,
    outlineVariant = hairline,
    scrim = ground,
)

private fun BoxTypography.toMaterialTypography(): Typography = Typography(
    displayLarge = displayLarge,
    displayMedium = displayMedium,
    displaySmall = displaySmall,
    headlineLarge = figureLarge,
    headlineMedium = figure,
    headlineSmall = figureSmall,
    titleLarge = sectionTitle,
    titleMedium = cardTitle,
    titleSmall = rowTitle,
    bodyLarge = buttonSecondary.copy(fontWeight = body.fontWeight),
    bodyMedium = body,
    bodySmall = caption,
    labelLarge = action,
    labelMedium = label,
    labelSmall = micro,
)
