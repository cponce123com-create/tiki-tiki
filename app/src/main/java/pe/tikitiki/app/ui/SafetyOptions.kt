package pe.tikitiki.app.ui

import android.content.Context
import android.content.Intent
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
            Text("Al pulsar ■ o ✕, salir de la app elegida o apagar la pantalla, se retira el panel. Con esta opción también se desactiva Accesibilidad para Tiki-Tiki. Para volver a usarlo tendrás que activarla en Ajustes.")
        }
    }
}

internal fun chooseDestination(context: Context, launch: (Intent) -> Unit) {
    val request = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val pm = context.packageManager
    val choices = pm.queryIntentActivities(request,0)
        .filter { it.activityInfo.exported && it.activityInfo.packageName != context.packageName }
        .map { it.loadLabel(pm).toString() + "\n" + it.activityInfo.packageName to it.activityInfo }
        .sortedBy { it.first.lowercase() }
    android.app.AlertDialog.Builder(context)
        .setTitle("Autorizar una app solo para esta sesión")
        .setItems(choices.map { it.first }.toTypedArray()) { _,index ->
            val (label,info) = choices[index]
            android.app.AlertDialog.Builder(context)
                .setTitle("¿Permitir toques en esta app?")
                .setMessage("$label\n\nNo autorices bancos, pagos ni otras apps sensibles. El panel aparecerá al abrir la app. Pulsa ▶ para iniciar.")
                .setPositiveButton("Permitir y abrir") { _,_ ->
                    launch(Intent.makeMainActivity(android.content.ComponentName(info.packageName,info.name)))
                }
                .setNegativeButton("Cancelar",null).show()
        }
        .setNegativeButton("Cancelar",null).show()
}
