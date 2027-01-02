package dev.shelf.app

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class AppTheme(val label: Int) {
    DARK(R.string.theme_dark),
    LIGHT(R.string.theme_light),
    AMOLED(R.string.app_theme_amoled),
    GLASS(R.string.app_theme_glass),
}

class ThemeControl(val current: AppTheme, val select: (AppTheme) -> Unit)

val LocalThemeControl = compositionLocalOf { ThemeControl(AppTheme.AMOLED) {} }

private val Glass = darkColorScheme(
    primary = Color(0xFF8FD0FF), onPrimary = Color(0xFF00344F),
    primaryContainer = Color(0xFF1D5A85), onPrimaryContainer = Color(0xFFD6EEFF),
    background = Color.Transparent, onBackground = Color(0xFFF0F7FF),
    surface = Color(0x24FFFFFF), onSurface = Color(0xFFF0F7FF),
    surfaceVariant = Color(0x2EFFFFFF), onSurfaceVariant = Color(0xFFC3D8EC),
    secondaryContainer = Color(0x4D8FD0FF), onSecondaryContainer = Color.White,
    surfaceContainer = Color(0xF012365C), surfaceContainerHigh = Color(0xFF153A60),
    surfaceContainerHighest = Color(0x2EFFFFFF), outline = Color(0x80BFE3FF), outlineVariant = Color(0x40BFE3FF),
)

private val Dark = darkColorScheme()
private val Light = lightColorScheme()
private val Amoled = darkColorScheme(
    background = Color.Black,
    surface = Color(0xFF0B0B0D),
    surfaceVariant = Color(0xFF17181D),
    surfaceContainer = Color(0xFF08080A),
    surfaceContainerHigh = Color(0xFF121216),
    surfaceContainerHighest = Color(0xFF151519),
)
private val Blue = listOf(Color(0xFF1767B5), Color(0xFF0E3A6B), Color(0xFF081C38))

@Composable
fun ShelfTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("appearance", 0) }
    var theme by remember {
        mutableStateOf(AppTheme.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: AppTheme.AMOLED)
    }
    val colors = when (theme) {
        AppTheme.GLASS -> Glass
        AppTheme.DARK -> Dark
        AppTheme.LIGHT -> Light
        AppTheme.AMOLED -> Amoled
    }
    val control = ThemeControl(theme) {
        theme = it
        prefs.edit().putString("theme", it.name).apply()
    }
    val view = LocalView.current
    SideEffect {
        val bars = WindowCompat.getInsetsController((view.context as Activity).window, view)
        bars.isAppearanceLightStatusBars = theme == AppTheme.LIGHT
        bars.isAppearanceLightNavigationBars = theme == AppTheme.LIGHT
    }
    CompositionLocalProvider(LocalThemeControl provides control) {
        MaterialTheme(colorScheme = colors) {
            val backdrop = if (theme == AppTheme.GLASS) Modifier.background(Brush.verticalGradient(Blue)) else Modifier
            Box(Modifier.fillMaxSize().then(backdrop)) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = colors.background,
                    contentColor = colors.onBackground,
                ) { content() }
            }
        }
    }
}
