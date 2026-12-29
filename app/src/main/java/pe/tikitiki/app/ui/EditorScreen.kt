package pe.tikitiki.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import pe.tikitiki.app.data.Profile
import pe.tikitiki.app.data.StopMode

private val DURATION_PRESETS = listOf("Corto" to 10L, "Normal" to 50L, "Largo" to 200L)
private val DELAY_PRESETS = listOf(0, 3, 5, 10)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    initial: Profile?,
    onSave: (Profile) -> Unit,
    onBack: () -> Unit,
) {
    val metrics = LocalContext.current.resources.displayMetrics
    val base = remember(initial,metrics.widthPixels,metrics.heightPixels) {
        (initial ?: Profile(name = "")).onScreen(metrics.widthPixels,metrics.heightPixels)
    }

    var name by rememberSaveable { mutableStateOf(base.name) }
    var count by rememberSaveable { mutableIntStateOf(base.points.size.coerceIn(1, Profile.MAX_POINTS)) }
    var intervalMs by rememberSaveable { mutableStateOf(base.simplified().intervalMs) }
    var duration by rememberSaveable { mutableStateOf(base.tapDurationMs) }
    var stopMode by rememberSaveable { mutableStateOf(base.stopMode) }
    var stopText by rememberSaveable { mutableStateOf(base.stopValue.toString()) }
    var delaySec by rememberSaveable { mutableIntStateOf(base.startDelaySec) }

    var markerSize by rememberSaveable { mutableIntStateOf(base.markerSize) }
    var opacity by rememberSaveable { mutableIntStateOf(base.opacity) }
    var numbered by rememberSaveable { mutableStateOf(base.numbered) }
    var ring by rememberSaveable { mutableStateOf(base.ring) }
    var compact by rememberSaveable { mutableStateOf(base.compact) }
    var zone by rememberSaveable { mutableStateOf(base.zone) }
    var centers by rememberSaveable { mutableStateOf(intArrayOf()) }
    var editingZone by remember { mutableStateOf(false) }

    fun build(): Profile {
        val points = (0 until count).map { i ->
            val pos = base.points.getOrNull(i)
                ?: Profile.defaultPoint(i, metrics.widthPixels, metrics.heightPixels, intervalMs)
            pos.copy(x = centers.getOrNull(2*i) ?: pos.x, y = centers.getOrNull(2*i+1) ?: pos.y,
                intervalMs = intervalMs)
        }
        return base.copy(
            name = name.trim().ifEmpty { "Perfil ${count} puntos" },
            manual = base.manual || centers.isNotEmpty(), points = points, zone = zone, markerSize = markerSize, opacity = opacity,
            numbered = numbered, ring = ring, compact = compact,
            sequential = true,
            sameInterval = true,
            intervalMs = intervalMs,
            tapDurationMs = duration,
            stopMode = stopMode,
            stopValue = stopText.toIntOrNull()?.coerceIn(1, 1_000_000) ?: 100,
            startDelaySec = delaySec,
        )
    }

    if (editingZone) {
        androidx.activity.compose.BackHandler { editingZone = false }
        androidx.compose.ui.viewinterop.AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                val initialZone = runCatching { pe.tikitiki.app.overlay.Zone.decode(zone) }
                    .getOrDefault(pe.tikitiki.app.overlay.Zone())
                pe.tikitiki.app.overlay.ZoneEditor(context, initialZone,
                    build().points.map { android.graphics.Point(it.x,it.y) },
                    { selected, positions ->
                        zone = selected.encode()
                        centers = positions.flatMap { listOf(it.x,it.y) }.toIntArray()
                        editingZone = false
                    }, { editingZone = false }, (markerSize*metrics.density+0.5f).toInt())
            }
        )
        return
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (initial == null) "Nuevo perfil" else "Editar perfil") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Button(
                    onClick = { onSave(build()) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(16.dp)
                        .height(56.dp),
                ) {
                    Icon(Icons.Filled.Check, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Guardar", style = MaterialTheme.typography.titleMedium)
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                label = { Text("Nombre del perfil") },
                placeholder = { Text("Ej.: Juego, Pruebas, Live") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            // ── Puntos ──
            Section("Plantillas", "Elige una base y ajusta los valores antes de guardar.") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Individual", "Multipunto", "Por zona", "Accesible", "Prueba").forEachIndexed { i, label ->
                        androidx.compose.material3.OutlinedButton(onClick = {
                            name = label
                            count = listOf(1,5,3,1,1)[i]
                            duration = 50L
                            delaySec = 3
                            intervalMs = Profile.NORMAL_MS
                            stopMode = Profile.templateStop(i == 4)
                            stopText = if (i == 4) "10" else "100"
                            markerSize = if (i == 3) 52 else 36
                            opacity = if (i == 3) 100 else 65
                            numbered = true
                            ring = i != 3
                            compact = i != 3
                            if (i == 2) editingZone = true
                        }) { Text(label) }
                    }
                }
            }
            Section("Zona de toque", if (zone.isEmpty()) "Sin límites dibujados" else "Zona guardada · revisa la distribución") {
                Button(onClick = { editingZone = true }) { Text("Dibujar o editar zona") }
            }
            Section("Marcadores", "Opacidad $opacity % · tamaño $markerSize dp") {
                androidx.compose.material3.Slider(value = opacity.toFloat(), onValueChange = { opacity = it.toInt() }, valueRange = 10f..100f)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(28,36,52).forEach { size ->
                        FilterChip(markerSize == size, { markerSize = size }, { Text("$size dp") })
                    }
                    FilterChip(ring, { ring = !ring }, { Text("Anillo") })
                    FilterChip(numbered, { numbered = !numbered }, { Text("Números") })
                    FilterChip(compact, { compact = !compact }, { Text("Burbuja al iniciar") })
                }
            }
            Section("¿Cuántos puntos?", "Luego los colocas arrastrándolos en el panel flotante.") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(
                        onClick = { if (count > 1) count-- },
                        enabled = count > 1,
                        modifier = Modifier.size(52.dp),
                    ) { Icon(Icons.Filled.Remove, "Menos puntos") }
                    Text(
                        "$count",
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 28.dp),
                    )
                    FilledTonalIconButton(
                        onClick = { if (count < Profile.MAX_POINTS) count++ },
                        enabled = count < Profile.MAX_POINTS,
                        modifier = Modifier.size(52.dp),
                    ) { Icon(Icons.Filled.Add, "Más puntos") }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "máx. ${Profile.MAX_POINTS}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            // ── Velocidad ──
            Section("Velocidad", "Los puntos se alternan siempre, uno tras otro.") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Profile.SPEEDS.forEach { ms ->
                        FilterChip(
                            selected = intervalMs == ms,
                            onClick = { intervalMs = ms },
                            label = { Text("${Profile.speedName(ms)} · $ms ms") },
                        )
                    }
                }
            }

            // ── Duración del toque ──
            Section("Duración de cada toque", "Corto funciona para casi todo. En Rápida el contacto dura como máximo 20 ms.") {
                Text(build().timingSummary(),style=MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DURATION_PRESETS.forEach { (label, ms) ->
                        FilterChip(
                            selected = duration == ms,
                            onClick = { duration = ms },
                            label = { Text("$label · $ms ms") },
                        )
                    }
                }
            }

            // ── Parada ──
            Section("¿Cuándo detener?", "Siempre puedes parar con ■ o apagando la pantalla.") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(stopMode == StopMode.NEVER, { stopMode = StopMode.NEVER }, { Text("Yo lo detengo") })
                    FilterChip(stopMode == StopMode.AFTER_TAPS, { stopMode = StopMode.AFTER_TAPS }, { Text("Tras N intentos") })
                    FilterChip(stopMode == StopMode.AFTER_MINUTES, { stopMode = StopMode.AFTER_MINUTES }, { Text("Tras X minutos") })
                }
                if (stopMode != StopMode.NEVER) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = stopText,
                        onValueChange = { v -> stopText = v.filter { it.isDigit() }.take(7) },
                        label = { Text(if (stopMode == StopMode.AFTER_TAPS) "Contactos intentados (total)" else "Minutos") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // ── Cuenta regresiva ──
            Section("Cuenta regresiva", "Tiempo para acomodarte antes del primer toque.") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DELAY_PRESETS.forEach { s ->
                        FilterChip(
                            selected = delaySec == s,
                            onClick = { delaySec = s },
                            label = { Text(if (s == 0) "Sin espera" else "$s s") },
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Section(title: String, subtitle: String, content: @Composable () -> Unit) {
    Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}
