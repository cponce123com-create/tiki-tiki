package pe.tikitiki.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import pe.tikitiki.app.data.*

@Composable
fun LibraryCard(profiles: List<Profile>, edit: (Profile) -> Unit, test: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var screen by rememberSaveable { mutableStateOf("") }
    var pending by remember { mutableStateOf(emptyList<Profile>()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    val raw = ProfileBackup.encode(profiles)
                    ProfileBackup.decode(raw)
                    checkNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { it.write(raw.toByteArray()) }
                }
                message = "Copia guardada · ${profiles.size} perfiles"
            } catch (e: Exception) { message = "No se pudo guardar la copia" }
            finally { busy = false }
        }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                pending = withContext(Dispatchers.IO) {
                    val raw = checkNotNull(context.contentResolver.openInputStream(uri)).use { ProfileBackup.read(it) }
                    ProfileBackup.decode(raw)
                }
                screen = "Importar"
            } catch (e: Exception) { message = "Revisa el formato, los valores y el límite de 2 MiB" }
            finally { busy = false }
        }
    }
    val revision by ProfileStore.revision.collectAsState()
    val totals = remember(revision) { ProfileStore.totals() }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tu espacio", style = MaterialTheme.typography.titleLarge)
            Text("${profiles.size} perfiles · ${totals[0]} sesiones registradas")
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ screen = "Plantillas" },Modifier.weight(1f)) { Text("Plantillas") }
                OutlinedButton({ screen = "Copias" },Modifier.weight(1f)) { Text("Copias") }
            }
            Row {
                TextButton({ screen = "Guía" }) { Text("Guía") }
                TextButton({ screen = "Actividad" }) { Text("Actividad") }
                TextButton(test) { Text("Prueba") }
            }
        }
    }
    if (screen.isNotEmpty()) AlertDialog(
        onDismissRequest = { if (!busy) screen = "" },
        title = { Text(screen) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (screen) {
                    "Plantillas" -> {
                        Text("Prueba termina tras 10 intentos. Las demás usan parada manual. Puedes fijar un límite antes de guardar.")
                        listOf("Individual","Multipunto","Por zona","Accesible","Prueba").forEachIndexed { i,label ->
                            OutlinedButton({
                                val m = context.resources.displayMetrics
                                val interval = if (i == 3) 1000L else 500L
                                val p = Profile(name=label,intervalMs=interval,
                                    points=List(listOf(1,5,3,1,1)[i]) { Profile.defaultPoint(it,m.widthPixels,m.heightPixels,interval) },
                                    markerSize=if (i==3) 52 else 36, opacity=if (i==3) 100 else 65,
                                    compact=i!=3,stopMode=Profile.templateStop(i==4),stopValue=if (i==4) 10 else 100)
                                screen = ""
                                edit(p)
                            },Modifier.fillMaxWidth()) { Text(label) }
                        }
                    }
                    "Guía" -> {
                        Text("1. Elige una plantilla y guarda el perfil.")
                        Text("2. Activa Accesibilidad solo para la versión que vas a usar.")
                        Text("3. En Zona, arrastra o toca dos esquinas. Distribuye los puntos y guarda.")
                        Text("4. Prueba los puntos aquí antes de abrir TikTok. ■ detiene los toques y ✕ cierra el panel.")
                        Text("5. En Gesto puedes simular el recorrido. Confirmar ejecuta una sola vez.")
                        Text("Antes de desinstalar, exporta una copia fuera de la app.")
                        Button({ screen = ""; test() }) { Text("Abrir prueba") }
                    }
                    "Actividad" -> {
                        Text("Desde la instalación de 2.0 o el último borrado del historial")
                        listOf("Sesiones","Contactos intentados","Gestos completados","Gestos fallidos","Sin confirmar").forEachIndexed { i,label ->
                            Text("$label · ${totals[i]}")
                        }
                        Text("Se cuentan sesiones de perfiles. Android no confirma acciones en otra app.")
                    }
                    "Copias" -> {
                        Text("El JSON incluye nombres, puntos, zonas y ajustes. Guárdalo en un lugar privado. No incluye historial.")
                        Button({ export.launch("Tiki-Tiki-${System.currentTimeMillis()}.json") },enabled = !busy && profiles.isNotEmpty()) { Text("Exportar perfiles") }
                        OutlinedButton({ importFile.launch(arrayOf("application/json","text/plain","application/octet-stream")) },enabled = !busy) { Text("Importar JSON") }
                        if (ProfileStore.hasPrevious()) TextButton({ screen = "Recuperar" },enabled = !busy) { Text("Recuperar estado anterior") }
                        if (message.isNotEmpty()) Text(message)
                    }
                    "Recuperar" -> Text("Se reemplazará la lista de perfiles por la copia local del último cambio. Puedes deshacer la recuperación desde Copias.")
                    "Importar" -> {
                        Text("Se añadirán ${pending.size} perfiles independientes. Revisa las zonas y coordenadas antes de iniciar.")
                        pending.take(6).forEach { Text(it.name) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({
                when (screen) {
                    "Recuperar" -> ProfileStore.recoverPrevious()
                    "Importar" -> if (pending.isNotEmpty()) ProfileStore.restore(pending)
                }
                pending = emptyList()
                message = ""
                screen = ""
            },enabled = !busy && (screen != "Importar" || pending.isNotEmpty())) {
                Text(if (screen in listOf("Importar","Recuperar")) "Confirmar" else "Cerrar")
            }
        },
        dismissButton = {
            if (screen in listOf("Importar","Recuperar"))
                TextButton({ pending = emptyList(); screen = "Copias" }) { Text("Cancelar") }
        }
    )
}
