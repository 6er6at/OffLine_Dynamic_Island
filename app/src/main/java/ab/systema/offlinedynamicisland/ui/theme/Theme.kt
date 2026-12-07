package ab.systema.offlinedynamicisland.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(

    primary = DarkPrimary,
    onPrimary = PureBlack,

    primaryContainer = DarkSurfaceVariant,
    onPrimaryContainer = DarkText,

    secondary = DarkSecondary,
    onSecondary = PureBlack,

    secondaryContainer = DarkSurfaceVariant,
    onSecondaryContainer = DarkText,

    tertiary = DarkSecondary,
    onTertiary = PureBlack,

    tertiaryContainer = DarkSurfaceVariant,
    onTertiaryContainer = DarkText,

    background = DarkBackground,
    onBackground = DarkText,

    surface = DarkSurface,
    onSurface = DarkText,

    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,

    surfaceContainer = DarkSurface,
    surfaceContainerLow = DarkBackground,
    surfaceContainerHigh = DarkSurfaceVariant,
    surfaceContainerHighest = Color(0xFF303034),

    outline = DarkOutline,
    outlineVariant = DarkOutline,

    inverseSurface = LightSurface,
    inverseOnSurface = LightText,
    inversePrimary = LightPrimary,

    surfaceTint = Color.Transparent,

    error = StatusRed
)

private val LightColorScheme = lightColorScheme(

    primary = LightPrimary,
    onPrimary = PureWhite,

    primaryContainer = LightSurfaceVariant,
    onPrimaryContainer = LightText,

    secondary = LightSecondary,
    onSecondary = PureWhite,

    secondaryContainer = LightSurfaceVariant,
    onSecondaryContainer = LightText,

    tertiary = LightSecondary,
    onTertiary = PureWhite,

    tertiaryContainer = LightSurfaceVariant,
    onTertiaryContainer = LightText,

    background = LightBackground,
    onBackground = LightText,

    surface = LightSurface,
    onSurface = LightText,

    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,

    surfaceContainer = LightSurface,
    surfaceContainerLow = LightBackground,
    surfaceContainerHigh = LightSurfaceVariant,
    surfaceContainerHighest = Color(0xFFDEDEE2),

    outline = LightOutline,
    outlineVariant = LightOutline,

    inverseSurface = DarkSurface,
    inverseOnSurface = DarkText,
    inversePrimary = DarkPrimary,

    surfaceTint = Color.Transparent,

    error = Color(0xFFBA1A1A)
)

@Composable
fun OffLineDynamicIslandTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {

    val colorScheme = if (darkTheme) {
        DarkColorScheme
    } else {
        LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}