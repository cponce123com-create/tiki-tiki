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
            Text("■ detiene los toques y mantiene el panel y el permiso. Pulsa ▶ para empezar de nuevo. Los avisos de mensajes no cierran el panel. Si abres otra app, los toques se pausan y el panel vuelve al regresar a TikTok; pulsa ▶ para continuar. Al pulsar ✕ o apagar la pantalla, el panel se cierra. Con esta opción, Accesibilidad sigue activa sin enviar toques. Para apagarla, pulsa Desconectar en Inicio.")
        }
    }
}
