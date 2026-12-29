package pe.tikitiki.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import pe.tikitiki.app.accessibility.ClickAccessibilityService

@Composable
internal fun SafetyOptions() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(!ClickAccessibilityService.autoOff(context)) }
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Mantener Accesibilidad activa", Modifier.weight(1f))
                Switch(checked = enabled, onCheckedChange = {
                    enabled = it
                    ClickAccessibilityService.setAutoOff(context,!it)
                })
            }
            Text("■ detiene los toques y ▶ empieza de nuevo. Los avisos de mensajes no cierran el panel. Si abres otra app, se pausa y vuelve al regresar a TikTok. ✕ o apagar la pantalla lo cierran. Para apagar Accesibilidad, pulsa Desconectar en Inicio.")
        }
    }
}
