package pl.kx.browser.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Kx {
    val Background = Color(0xFF0B0A10)
    val Surface = Color(0xFF16131F)
    val SurfaceHigh = Color(0xFF241F33)

    /** Delikatne wypełnienie na szkle: zaznaczony wiersz, zwykły przycisk. */
    val Fill = Color(0x1FFFFFFF)
    val Purple = Color(0xFF7C3AED)
    val PurpleLight = Color(0xFFBE9EFF)
    val Text = Color(0xFFF2EEFB)
    val TextMuted = Color(0xFFB9B1CC)

    /** Zieleń trybu Tor: od razu widać, że to nie jest zwykła karta. */
    val Tor = Color(0xFF6EE7B7)
    val TorDeep = Color(0xFF0E9F6E)
    val Danger = Color(0xFFFF8A9B)

    /** Kolory kafelków; strona zawsze dostaje ten sam. */
    val Tiles = listOf(0xFF7C3AED, 0xFF9333EA, 0xFF6D28D9, 0xFF4F46E5, 0xFFA21CAF, 0xFF5B21B6, 0xFF3730A3).map(::Color)
}

@Composable
fun KxTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Kx.Purple,
        onPrimary = Color.White,
        secondary = Kx.PurpleLight,
        background = Kx.Background,
        onBackground = Kx.Text,
        surface = Kx.Surface,
        onSurface = Kx.Text,
        surfaceVariant = Kx.SurfaceHigh,
        onSurfaceVariant = Kx.TextMuted,
        surfaceContainerHighest = Kx.SurfaceHigh,
        outline = Kx.TextMuted,
        error = Kx.Danger,
    ),
    content = content,
)
