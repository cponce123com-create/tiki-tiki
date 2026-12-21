package pe.tikitiki.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import android.view.MotionEvent
import android.content.Intent
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.AlertDialog
import pe.tikitiki.app.engine.ClickEngine
import pe.tikitiki.app.accessibility.ClickAccessibilityService
import pe.tikitiki.app.data.Profile
import pe.tikitiki.app.data.StopMode
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun TestScreen(onBack: () -> Unit) {
    var count by remember { mutableLongStateOf(0L) }
    val marks = remember { mutableStateListOf<Offset>() }
    val markColor = MaterialTheme.colorScheme.primary

    var contacts by remember { mutableLongStateOf(0L) }
    var dialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val detector = remember { TapDetector(android.view.ViewConfiguration.get(context).scaledTouchSlop) }
    val state by ClickEngine.state.collectAsState()
    val probe = remember { Profile(id="local-check",intervalMs=500L,tapDurationMs=50,
        startDelaySec=1,stopMode=StopMode.AFTER_TAPS,stopValue=10) }
    var received by remember { mutableLongStateOf(0L) }
    var checking by remember { mutableStateOf(false) }
    val target = remember { android.widget.Button(context).apply {
        isAllCaps = false
        setOnClickListener { if (checking) received++ }
    } }
    DisposableEffect(Unit) {
        onDispose {
            if (ClickEngine.state.value.profileId == probe.id) ClickEngine.stop()
        }
    }
    val result = if (checking && state.profileId == probe.id)
        "Android: ${state.completed} · Botón: $received/10 · ${if (state.isActive) "en curso" else state.reason.label}"
        else "Prueba local · cierra el panel flotante"
    if (dialog) {
        val report = state.report() + "\n" + result + "\nZona local desde reinicio: $contacts contactos, $count clics"
        AlertDialog(
            onDismissRequest = { dialog = false },
            title = { Text("Diagnóstico") },
            text = { Text(report + "\n\nPrueba externa manual: crea un perfil de un punto, 500 ms, 10 intentos. En la calculadora vacía coloca el punto sobre el 1 y pulsa ▶. Comprueba si aparecen diez unos. Vuelve aquí y compara con los gestos completados. No se lee la otra pantalla.") },
            confirmButton = {
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, report)
                    context.startActivity(Intent.createChooser(send, "Exportar diagnóstico"))
                }) { Text("Compartir") }
            },
            dismissButton = { TextButton(onClick = { dialog = false }) { Text("Cerrar") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Zona de prueba") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                },
                actions = {
                    TextButton(onClick = { if (state.profileId == probe.id) ClickEngine.stop()
                        checking = false; received = 0; count = 0; contacts = 0; detector.reset(); marks.clear() }) { Text("Reiniciar") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "$count",
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    "clics completos · $contacts contactos",
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            AndroidView(factory = { target }, modifier = Modifier.fillMaxWidth().height(56.dp),
                update = { it.text = result })
            TextButton(onClick = {
                val service = ClickAccessibilityService.instance
                if (service == null || !service.canRunLocalCheck() || !target.isShown) {
                    android.widget.Toast.makeText(context,"Activa Accesibilidad y cierra el panel con ✕",android.widget.Toast.LENGTH_LONG).show()
                } else {
                    received = 0
                    checking = true
                    val loc = IntArray(2)
                    target.getLocationOnScreen(loc)
                    val point = android.graphics.Point(loc[0]+target.width/2,loc[1]+target.height/2)
                    ClickEngine.start(probe,listOf(point),ClickEngine.TapDispatcher { pts,ms,done ->
                        target.getLocationOnScreen(loc)
                        if (!target.isShown || !target.hasWindowFocus() ||
                            point.x != loc[0]+target.width/2 || point.y != loc[1]+target.height/2) false
                        else service.localTap(pts,ms,done)
                    })
                }
            }, enabled = state.phase == ClickEngine.Phase.IDLE, modifier = Modifier.fillMaxWidth()) {
                Text("Probar 10 clics · no toques la pantalla")
            }
            TextButton(enabled = !state.isActive, onClick = { dialog = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Diagnóstico y prueba externa")
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(16.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(24.dp))
                    .pointerInteropFilter { e ->
                        val pos = Offset(e.x, e.y)
                        when (e.actionMasked) {
                            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                                contacts++
                                marks.add(Offset(e.getX(e.actionIndex), e.getY(e.actionIndex)))
                                if (marks.size > 60) marks.removeAt(0)
                                if (e.actionMasked == MotionEvent.ACTION_DOWN) detector.down(pos)
                                else detector.reset()
                            }
                            MotionEvent.ACTION_MOVE -> detector.move(pos)
                            MotionEvent.ACTION_CANCEL -> detector.reset()
                            MotionEvent.ACTION_UP -> if (detector.up(pos, e.eventTime - e.downTime)) count++
                        }
                        true
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    marks.forEachIndexed { i, m ->
                        val alpha = 0.15f + 0.85f * (i + 1) / marks.size
                        drawCircle(markColor.copy(alpha = alpha), radius = 14.dp.toPx(), center = m)
                    }
                }
                if (marks.isEmpty()) {
                    Row(Modifier.align(Alignment.Center)) {
                        Text(
                            "Toca aquí o deja que Tiki-Tiki toque",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

internal class TapDetector(private val slop: Int) {
    private var start: Offset? = null
    fun reset() { start = null }
    fun down(position: Offset) { start = position }
    fun move(position: Offset) {
        val origin = start ?: return
        if ((position - origin).getDistance() > slop) reset()
    }
    fun up(position: Offset, elapsedMs: Long): Boolean {
        move(position)
        val valid = start != null && elapsedMs in 0L..499L
        reset()
        return valid
    }
}
