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

val Brand = Color(0xFF006A65)
val Success = Color(0xFF168678)

private val Light = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC5F5ED),
    onPrimaryContainer = Color(0xFF003B39),
    secondary = Color(0xFF425F69),
    background = Color(0xFFF4F8F8),
    surface = Color(0xFFFFFFFF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF71E1D3),
    onPrimary = Color(0xFF003733),
    primaryContainer = Color(0xFF0D4949),
    onPrimaryContainer = Color(0xFFC5F5ED),
    secondary = Color(0xFFB3CED6),
)

@Composable
fun TikiTikiTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context).copy(primary = Dark.primary,onPrimary = Dark.onPrimary)
            else dynamicLightColorScheme(context).copy(primary = Brand, onPrimary = Color.White)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
