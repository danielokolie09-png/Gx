package com.example.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class AppThemeMode(val key: String, val label: String) {
    WHITE("white", "White"),
    BLACK("black", "Black"),
    GRID("grid", "Grid"),
    DARK_GREEN("dark_green", "Dark green");

    companion object {
        fun fromKey(key: String?): AppThemeMode =
            entries.firstOrNull { it.key == key } ?: WHITE
    }
}

data class GmxExtraColors(
    val topBarContainer: Color = GmxDarkGreen,
    val topBarContent: Color = Color.White,
    val isGridTheme: Boolean = false,
    val isDark: Boolean = false
)

val LocalGmxColors = staticCompositionLocalOf { GmxExtraColors() }

private val WhiteColorScheme = lightColorScheme(
    primary = GmxDarkGreen,
    onPrimary = Color.White,
    primaryContainer = GmxSoftMint,
    onPrimaryContainer = GmxDarkGreenDeep,
    secondary = GmxEmeraldAccent,
    onSecondary = Color.White,
    secondaryContainer = WhiteSurfaceVariant,
    onSecondaryContainer = WhiteOnSurface,
    background = WhiteBg,
    onBackground = WhiteOnSurface,
    surface = WhiteSurface,
    onSurface = WhiteOnSurface,
    surfaceVariant = WhiteSurfaceVariant,
    onSurfaceVariant = WhiteOnSurfaceMuted,
    outline = WhiteOutline,
    error = ErrorRed,
    onError = Color.White
)

private val BlackColorScheme = darkColorScheme(
    primary = GmxMintHighlight,
    onPrimary = Color(0xFF062112),
    primaryContainer = GmxDarkGreen,
    onPrimaryContainer = Color.White,
    secondary = GmxEmeraldAccent,
    onSecondary = Color.White,
    secondaryContainer = BlackSurfaceVariant,
    onSecondaryContainer = BlackOnSurface,
    background = BlackBg,
    onBackground = BlackOnSurface,
    surface = BlackSurface,
    onSurface = BlackOnSurface,
    surfaceVariant = BlackSurfaceVariant,
    onSurfaceVariant = BlackOnSurfaceMuted,
    outline = BlackOutline,
    error = ErrorRedDark,
    onError = Color(0xFF690005)
)

private val GridColorScheme = lightColorScheme(
    primary = GmxDarkGreen,
    onPrimary = Color.White,
    primaryContainer = GmxSoftMint,
    onPrimaryContainer = GmxDarkGreenDeep,
    secondary = GmxEmeraldAccent,
    onSecondary = Color.White,
    secondaryContainer = GridSurfaceVariant,
    onSecondaryContainer = GridOnSurface,
    background = GridBg,
    onBackground = GridOnSurface,
    surface = GridSurface,
    onSurface = GridOnSurface,
    surfaceVariant = GridSurfaceVariant,
    onSurfaceVariant = GridOnSurfaceMuted,
    outline = GridOutline,
    error = ErrorRed,
    onError = Color.White
)

private val DarkGreenColorScheme = darkColorScheme(
    primary = GmxMintHighlight,
    onPrimary = Color(0xFF062112),
    primaryContainer = GmxEmeraldAccent,
    onPrimaryContainer = Color.White,
    secondary = GmxSoftMint,
    onSecondary = GmxDarkGreenDeep,
    secondaryContainer = DarkGreenSurfaceVariant,
    onSecondaryContainer = DarkGreenOnSurface,
    background = DarkGreenBg,
    onBackground = DarkGreenOnSurface,
    surface = DarkGreenSurface,
    onSurface = DarkGreenOnSurface,
    surfaceVariant = DarkGreenSurfaceVariant,
    onSurfaceVariant = DarkGreenOnSurfaceMuted,
    outline = DarkGreenOutline,
    error = ErrorRedDark,
    onError = Color(0xFF690005)
)

@Composable
fun GmxSchematicTheme(
    themeMode: AppThemeMode = AppThemeMode.WHITE,
    content: @Composable () -> Unit
) {
    val colorScheme = when (themeMode) {
        AppThemeMode.WHITE -> WhiteColorScheme
        AppThemeMode.BLACK -> BlackColorScheme
        AppThemeMode.GRID -> GridColorScheme
        AppThemeMode.DARK_GREEN -> DarkGreenColorScheme
    }

    val extraColors = when (themeMode) {
        AppThemeMode.WHITE -> GmxExtraColors(
            topBarContainer = GmxDarkGreen,
            topBarContent = Color.White,
            isGridTheme = false,
            isDark = false
        )
        AppThemeMode.BLACK -> GmxExtraColors(
            topBarContainer = GmxDarkGreenDeep,
            topBarContent = Color.White,
            isGridTheme = false,
            isDark = true
        )
        AppThemeMode.GRID -> GmxExtraColors(
            topBarContainer = GmxDarkGreen,
            topBarContent = Color.White,
            isGridTheme = true,
            isDark = false
        )
        AppThemeMode.DARK_GREEN -> GmxExtraColors(
            topBarContainer = Color(0xFF0A1F12),
            topBarContent = Color.White,
            isGridTheme = false,
            isDark = true
        )
    }

    CompositionLocalProvider(LocalGmxColors provides extraColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}

@Composable
fun GmxThemedBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val extra = LocalGmxColors.current
    val bgColor = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .then(
                if (extra.isGridTheme) {
                    Modifier.drawBehind {
                        val minorStep = 16.dp.toPx()
                        val majorStep = minorStep * 4f
                        var x = 0f
                        var col = 0
                        while (x <= size.width) {
                            val isMajor = col % 4 == 0
                            drawLine(
                                color = if (isMajor) GridLineMajor else GridLineMinor,
                                start = Offset(x, 0f),
                                end = Offset(x, size.height),
                                strokeWidth = if (isMajor) 1.2f else 0.7f
                            )
                            x += minorStep
                            col++
                        }
                        var y = 0f
                        var row = 0
                        while (y <= size.height) {
                            val isMajor = row % 4 == 0
                            drawLine(
                                color = if (isMajor) GridLineMajor else GridLineMinor,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = if (isMajor) 1.2f else 0.7f
                            )
                            y += minorStep
                            row++
                        }
                    }
                } else {
                    Modifier
                }
            ),
        content = content
    )
}
