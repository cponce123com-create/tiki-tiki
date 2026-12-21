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
    var enabled by remember { mutableStateOf(ClickAccessibilityService.autoOff(context)) }
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Desconectar al finalizar", Modifier.weight(1f))
                Switch(checked = enabled, onCheckedChange = {
                    enabled = it
                    ClickAccessibilityService.setAutoOff(context,it)
                })
            }
            Text("Al pulsar ■ o ✕, salir de TikTok o apagar la pantalla, se retira el panel. Con esta opción también se desactiva Accesibilidad para Tiki-Tiki. Para volver a usarlo tendrás que activarla en Ajustes.")
        }
    }
}
