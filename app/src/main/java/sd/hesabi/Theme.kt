package sd.hesabi

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

private val LightScheme = lightColorScheme(
    primary = Color(0xFF0F766E), onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEDE7), onPrimaryContainer = Color(0xFF00201C),
    secondary = Color(0xFF4A635F), tertiary = Color(0xFFB45309),
    background = Color(0xFFF6F7F4), onBackground = Color(0xFF191C1B),
    surface = Color.White, onSurface = Color(0xFF191C1B),
    surfaceVariant = Color(0xFFE6EBE8), onSurfaceVariant = Color(0xFF3F4946),
    outline = Color(0xFF6F7976), outlineVariant = Color(0xFFC0C9C5), error = Color(0xFFBA1A1A)
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF4FD6C4), onPrimary = Color(0xFF00201C),
    primaryContainer = Color(0xFF0B4F49), onPrimaryContainer = Color(0xFFCDEDE7),
    secondary = Color(0xFFB0CCC6), tertiary = Color(0xFFFFB27A),
    background = Color(0xFF101413), onBackground = Color(0xFFE0E4E1),
    surface = Color(0xFF181D1B), onSurface = Color(0xFFE0E4E1),
    surfaceVariant = Color(0xFF2A302E), onSurfaceVariant = Color(0xFFBFC9C5),
    outline = Color(0xFF899390), outlineVariant = Color(0xFF3F4946), error = Color(0xFFFFB4AB)
)

/** theme: 0 تلقائي، 1 فاتح، 2 داكن. الواجهة عربية بالكامل (RTL دائماً). */
@Composable
fun HesabiTheme(theme: Int, dynamic: Boolean, content: @Composable () -> Unit) {
    val dark = when (theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val ctx = LocalContext.current
    val scheme = when {
        dynamic && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkScheme
        else -> LightScheme
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

@Composable
fun isDarkUi(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** لون «لي» (مستحق لك) */
@Composable
fun goodColor(): Color = if (isDarkUi()) Color(0xFF5FD9BE) else Color(0xFF0F766E)

/** لون «عليّ» (مستحق عليك) */
@Composable
fun badColor(): Color = if (isDarkUi()) Color(0xFFFFA67A) else Color(0xFFC2410C)
