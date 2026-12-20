package pe.tikitiki.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

val Brand = Color(0xFF5B3DF5)
val Success = Color(0xFF1F9D55)

private val Light = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E0FF),
    onPrimaryContainer = Color(0xFF1A0B6B),
    secondary = Color(0xFFFFB300),
    background = Color(0xFFF8F7FC),
    surface = Color(0xFFFFFFFF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB7A8FF),
    onPrimary = Color(0xFF22107F),
    primaryContainer = Color(0xFF3A23B8),
    onPrimaryContainer = Color(0xFFE6E0FF),
    secondary = Color(0xFFFFCA4D),
)

@Composable
fun TikiTikiTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context).copy(primary = Dark.primary)
            else dynamicLightColorScheme(context).copy(primary = Brand, onPrimary = Color.White)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
