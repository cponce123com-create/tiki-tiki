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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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

private val SPEED_PRESETS = listOf(
    "Turbo" to 40L,
    "Rápido" to 100L,
    "Normal" to 500L,
    "Lento" to 1000L,
)
private val DURATION_PRESETS = listOf("Corto" to 10L, "Normal" to 50L, "Largo" to 200L)
private val DELAY_PRESETS = listOf(0, 3, 5, 10)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    initial: Profile?,
    onSave: (Profile) -> Unit,
    onBack: () -> Unit,
) {
    val base = remember(initial) { initial ?: Profile(name = "") }
    val metrics = LocalContext.current.resources.displayMetrics

    var name by rememberSaveable { mutableStateOf(base.name) }
    var count by rememberSaveable { mutableIntStateOf(base.points.size.coerceIn(1, Profile.MAX_POINTS)) }
    var sequential by rememberSaveable { mutableStateOf(base.sequential) }
    var sameInterval by rememberSaveable { mutableStateOf(base.sameInterval) }
    var intervalText by rememberSaveable { mutableStateOf(base.intervalMs.toString()) }
    val perPoint = remember {
        mutableStateListOf<String>().apply {
            repeat(Profile.MAX_POINTS) { i ->
                add((base.points.getOrNull(i)?.intervalMs ?: base.intervalMs).toString())
            }
        }
    }
    var duration by rememberSaveable { mutableStateOf(base.tapDurationMs) }
    var stopMode by rememberSaveable { mutableStateOf(base.stopMode) }
    var pauseText by rememberSaveable { mutableStateOf(base.pauseEvery.toString()) }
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
    val intervalMs = parseInterval(intervalText)

    fun build(): Profile {
        val points = (0 until count).map { i ->
            val pos = base.points.getOrNull(i)
                ?: Profile.defaultPoint(i, metrics.widthPixels, metrics.heightPixels, intervalMs)
            pos.copy(x = centers.getOrNull(2*i) ?: pos.x, y = centers.getOrNull(2*i+1) ?: pos.y,
                intervalMs = if (sameInterval) intervalMs else parseInterval(perPoint[i]))
        }
        return base.copy(
            name = name.trim().ifEmpty { "Perfil ${count} puntos" },
            points = points, zone = zone, markerSize = markerSize, opacity = opacity,
            numbered = numbered, ring = ring, compact = compact,
            sequential = sequential,
            sameInterval = sameInterval,
            intervalMs = intervalMs,
            tapDurationMs = duration,
            pauseEvery = pauseText.toIntOrNull() ?: 0,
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
                    }, { editingZone = false })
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
            Section("Parada y pausas", build().stopLabel() + " · " +
                (pauseText.toIntOrNull()?.takeIf { it > 0 }?.let { "Pausa cada $it" } ?: "Sin pausa automática")) {
                if (stopMode != StopMode.NEVER || (pauseText.toIntOrNull() ?: 0) > 0) {
                    androidx.compose.material3.OutlinedButton(onClick = {
                        stopMode = StopMode.NEVER
                        pauseText = "0"
                    }) { Text("Solo parada manual") }
                }
            }
            Section("Plantillas", "Elige una base y ajusta los valores antes de guardar.") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Individual", "Multipunto", "Por zona", "Accesible", "Prueba").forEachIndexed { i, label ->
                        androidx.compose.material3.OutlinedButton(onClick = {
                            name = label
                            count = listOf(1,5,3,1,1)[i]
                            sequential = true
                            sameInterval = true
                            duration = 50L
                            delaySec = 3
                            intervalText = if (i == 3) "1000" else "500"
                            stopMode = Profile.templateStop(i == 4)
                            stopText = if (i == 4) "10" else "100"
                            pauseText = "0"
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
            Section("Modo de toque", "Secuencial alterna los puntos. Simultáneo agrupa los que coinciden.") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (sequential) "Secuencial" else "Simultáneo", Modifier.weight(1f))
                    Switch(checked = sequential, onCheckedChange = { sequential = it })
                }
            }
            Section("Velocidad", if (sequential) "Intervalo mínimo entre gestos. Con tiempos individuales se espera el intervalo de cada punto tras usarlo." else "Intervalo por punto") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SPEED_PRESETS.forEach { (label, ms) ->
                        FilterChip(
                            selected = intervalMs == ms,
                            onClick = { intervalText = ms.toString() },
                            label = { Text("$label · ${Profile.formatMs(ms)}") },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                MsField(
                    value = intervalText,
                    onChange = { intervalText = it },
                    label = "Intervalo personalizado",
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Velocidad distinta por punto", fontWeight = FontWeight.Medium)
                        Text(
                            "Cada punto con su propio intervalo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = !sameInterval, onCheckedChange = { sameInterval = !it })
                }
                if (!sameInterval) {
                    Spacer(Modifier.height(8.dp))
                    (0 until count).forEach { i ->
                        MsField(
                            value = perPoint[i],
                            onChange = { perPoint[i] = it },
                            label = "Punto ${i + 1}",
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                }
            }

            // ── Duración del toque ──
            Section("Duración de cada toque", "Corto funciona para casi todo. Largo sirve para botones que piden mantener.") {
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
            Section("Pausa para mover puntos", "0 desactiva la pausa. Reanuda con ▶ o finaliza con ■. Usa Zona en el panel para dibujar.") {
                OutlinedTextField(
                    value = pauseText,
                    onValueChange = { if (it.isEmpty() || it.toIntOrNull() in 0..1000000) pauseText = it },
                    label = { Text("Cada N contactos (ej. 1000)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            }
            Section("¿Cuándo detener?", "Siempre puedes parar con ■ o con Bajar volumen.") {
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

@Composable
private fun MsField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    val ms = value.toLongOrNull()
    val error = ms == null || ms < Profile.MIN_INTERVAL_MS || ms > Profile.MAX_INTERVAL_MS
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() }.take(6)) },
        label = { Text(label) },
        suffix = { Text("ms") },
        isError = error,
        supportingText = {
            Text(
                if (error) "Entre ${Profile.MIN_INTERVAL_MS} y ${Profile.MAX_INTERVAL_MS} ms"
                else "1000 ms = 1 segundo"
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = modifier.fillMaxWidth(),
    )
}

private fun parseInterval(text: String): Long =
    (text.toLongOrNull() ?: Profile.DEFAULT_INTERVAL_MS)
        .coerceIn(Profile.MIN_INTERVAL_MS, Profile.MAX_INTERVAL_MS)
