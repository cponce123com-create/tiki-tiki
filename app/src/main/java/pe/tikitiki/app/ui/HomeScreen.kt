package pe.tikitiki.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pe.tikitiki.app.data.Profile
import pe.tikitiki.app.data.StopMode
import pe.tikitiki.app.ui.theme.Success

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    profiles: List<Profile>,
    permissionOk: Boolean,
    enabledInSettings: Boolean,
    onOpenPermission: () -> Unit,
    onNew: () -> Unit,
    onEdit: (Profile) -> Unit,
    onDuplicate: (Profile) -> Unit,
    onDelete: (Profile) -> Unit,
    onStart: (Profile) -> Unit,
    onTest: () -> Unit,
    onTemplate: (Profile) -> Unit,
) {
    var history by remember { mutableStateOf<List<String>?>(null) }
    history?.let { entries ->
        AlertDialog(
            onDismissRequest = { history = null },
            title = { Text("Últimas 30 sesiones") },
            text = {
                androidx.compose.foundation.lazy.LazyColumn {
                    if (entries.isEmpty()) item { Text("Aún no hay sesiones") }
                    items(entries.size) { i -> Text(entries[i], Modifier.padding(vertical = 8.dp)) }
                }
            },
            confirmButton = { TextButton(onClick = { history = null }) { Text("Cerrar") } },
            dismissButton = { TextButton(onClick = {
                pe.tikitiki.app.data.ProfileStore.clearHistory()
                history = null
            }) { Text("Borrar historial") } }
        )
    }
    var tab by rememberSaveable { mutableStateOf(0) }
    val screens = rememberSaveableStateHolder()
    val labels = listOf("Inicio","Perfiles","Herramientas")
    val icons = listOf(Icons.Filled.TouchApp,Icons.Filled.Layers,Icons.Filled.Tune)
    var toDelete by remember { mutableStateOf<Profile?>(null) }
    androidx.activity.compose.BackHandler(enabled = tab != 0) { tab = 0 }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (tab == 0) "Tiki-Tiki" else labels[tab], fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(onClick={ if (permissionOk) pe.tikitiki.app.accessibility.ClickAccessibilityService.instance?.turnOff() else onOpenPermission() }) {
                        Icon(if (permissionOk) Icons.Filled.CheckCircle else Icons.Filled.Warning, null,
                            Modifier.size(18.dp),tint=if (permissionOk) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(6.dp))
                        Text(if (permissionOk) "Desconectar" else if (enabledInSettings) "Reconectar" else "Activar permiso")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                labels.forEachIndexed { i,label ->
                    NavigationBarItem(selected=tab==i,onClick={ tab=i },
                        icon={ Icon(icons[i],null) },label={ Text(label) })
                }
            }
        },
        floatingActionButton = {
            if (tab == 1 && profiles.isNotEmpty()) ExtendedFloatingActionButton(
                onClick=onNew,icon={ Icon(Icons.Filled.Add,null) },text={ Text("Nuevo perfil") })
        }
    ) { padding ->
        screens.SaveableStateProvider(tab) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start=16.dp,end=16.dp,top=8.dp,
                    bottom=if (tab == 1) 96.dp else 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (tab) {
                    0 -> {
                        item { QuickCard(profiles.find { it.id == pe.tikitiki.app.data.QuickLayout.ID },
                            permissionOk,onStart,onOpenPermission) }
                        if (!permissionOk) item { PermissionCard(false,onOpenPermission,enabledInSettings) }
                        item { TipCard() }
                        item { TestCard(onTest) }
                    }
                    1 -> {
                        if (profiles.isEmpty()) item { EmptyState(onNew) }
                        else {
                            item { Text("Guardados · ${profiles.size}",style=MaterialTheme.typography.titleMedium) }
                            items(profiles,key={ it.id }) { p ->
                                ProfileCard(profile=p,enabled=permissionOk,onStart={ onStart(p) },
                                    onEdit={ onEdit(p) },onDuplicate={ onDuplicate(p) },onDelete={ toDelete=p })
                            }
                        }
                    }
                    2 -> {
                        item { SafetyOptions() }
                        item { TestCard(onTest) }
                        item { LibraryCard(profiles,onTemplate,onTest) }
                        item {
                            androidx.compose.material3.OutlinedButton(
                                onClick={ history=pe.tikitiki.app.data.ProfileStore.history() },
                                modifier=Modifier.fillMaxWidth().height(52.dp)
                            ) { Text("Historial de sesiones") }
                        }
                        item { PermissionCard(permissionOk,onOpenPermission,enabledInSettings) }
                    }
                }
            }
        }
    }

    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Borrar \"${p.name}\"?") },
            text = { Text("Se perderán sus puntos y ajustes.") },
            confirmButton = {
                TextButton(onClick = { onDelete(p); toDelete = null }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun PermissionCard(ok: Boolean, onOpen: () -> Unit, enabledInSettings: Boolean) {
    if (ok) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Success.copy(alpha = 0.12f)),
            shape = RoundedCornerShape(20.dp),
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, null, tint = Success)
                Spacer(Modifier.width(12.dp))
                Text("Todo listo. Elige un perfil y presiona Abrir TikTok.", fontWeight = FontWeight.Medium)
            }
        }
    } else {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            shape = RoundedCornerShape(20.dp),
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (enabledInSettings) "Servicio desconectado" else "Falta un permiso",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(if (enabledInSettings) "El permiso está activo. Si el servicio sigue sin conectar, revisa Tiki-Tiki en Accesibilidad."
                    else "Tiki-Tiki necesita el permiso de Accesibilidad para poder tocar la pantalla por ti.")
                Spacer(Modifier.height(12.dp))
                if (!enabledInSettings) {
                    Step(1, "Toca \"Activar permiso\"")
                    Step(2, "Busca Tiki-Tiki en la lista (a veces está en \"Apps instaladas\")")
                    Step(3, "Actívalo y vuelve aquí")
                    val context = androidx.compose.ui.platform.LocalContext.current
                    Text("Si Android indica «Configuración restringida», revisa la ficha de Tiki-Tiki. Autoriza el acceso solo si confías en esta instalación.")
                    TextButton(onClick = {
                        val details = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.fromParts("package",context.packageName,null))
                        runCatching { context.startActivity(details) }.onFailure {
                            android.widget.Toast.makeText(context,"Abre Ajustes → Aplicaciones → Tiki-Tiki",android.widget.Toast.LENGTH_LONG).show()
                        }
                    }) { Text("Abrir ficha de Tiki-Tiki") }
                }
                Spacer(Modifier.height(16.dp))
                Button(onClick = onOpen, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(if (enabledInSettings) "Revisar servicio" else "Activar permiso", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(22.dp).background(MaterialTheme.colorScheme.error, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "$n",
                color = MaterialTheme.colorScheme.onError,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun EmptyState(onNew: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(96.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.TouchApp, null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(20.dp))
        Text("Crea tu primer perfil", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Un perfil guarda cuántos puntos quieres, qué tan rápido tocan y cuándo se detienen.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onNew, modifier = Modifier.height(52.dp)) {
            Icon(Icons.Filled.Add, null)
            Spacer(Modifier.width(8.dp))
            Text("Nuevo perfil")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileCard(
    profile: Profile,
    enabled: Boolean,
    onStart: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Card(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    profile.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "Editar") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Más opciones") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Duplicar") },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                            onClick = { menu = false; onDuplicate() },
                        )
                        DropdownMenuItem(
                            text = { Text("Borrar") },
                            leadingIcon = { Icon(Icons.Filled.Delete, null) },
                            onClick = { menu = false; onDelete() },
                        )
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val n = profile.points.size.coerceAtLeast(1)
                AssistChip(onClick = onEdit, label = { Text(if (n == 1) "1 punto" else "$n puntos") })
                AssistChip(onClick = onEdit, label = { Text(profile.speedSummary()) })
                AssistChip(onClick = onEdit, label = { Text(stopSummary(profile)) })
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onStart,
                enabled = enabled,
                modifier = Modifier.padding(end = 12.dp).fillMaxWidth().height(52.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text("Abrir TikTok", style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

private fun stopSummary(p: Profile) = when (p.stopMode) {
    StopMode.NEVER -> "sin límite"
    StopMode.AFTER_TAPS -> "Fin: ${p.stopValue} intentos"
    StopMode.AFTER_MINUTES -> "${p.stopValue} min"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TestCard(onTest: () -> Unit) {
    Card(
        onClick = onTest,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Science, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Zona de prueba", fontWeight = FontWeight.Bold)
                Text(
                    "Comprueba que los toques llegan antes de usarlo en TikTok.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TipCard() {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.padding(top = 4.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Stop, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.width(12.dp))
            Text(
                "Pulsa ■ para finalizar o apaga la pantalla. No uses la automatización en apps de pagos.",
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
