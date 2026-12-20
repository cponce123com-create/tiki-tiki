package pe.tikitiki.app.engine

import android.graphics.Point
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import pe.tikitiki.app.data.Profile
import pe.tikitiki.app.data.StopMode

/**
 * Motor de toques.
 *
 * Android cancela un gesto en curso cuando se envía otro, así que NO usamos un bucle
 * independiente por punto. En su lugar, un único bucle calcula qué puntos "tocan" en
 * cada momento y los envía juntos en un solo gesto (un trazo por punto).
 */
object ClickEngine {

    enum class Phase { IDLE, COUNTDOWN, RUNNING }

    data class State(
        val phase: Phase = Phase.IDLE,
        val countdown: Int = 0,
        /** Toques que Android confirmó como completados. */
        val taps: Long = 0,
        /** Toques que Android canceló o rechazó. */
        val failed: Long = 0,
        val profileId: String? = null,
    ) {
        val isActive get() = phase != Phase.IDLE
    }

    /**
     * Envía un gesto con varios toques simultáneos. Lo implementa el servicio de accesibilidad.
     * [onResult] se llama con (puntos, completado) cuando Android termina o cancela el gesto.
     */
    fun interface TapDispatcher {
        fun tap(points: List<Point>, durationMs: Long, onResult: (Int, Boolean) -> Unit)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    @Volatile private var generation = 0

    private val completed = AtomicLong()
    private val failed = AtomicLong()

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun start(profile: Profile, positions: List<Point>, dispatcher: TapDispatcher) {
        stop()
        if (positions.isEmpty()) return
        val gen = ++generation
        val n = positions.size
        val intervals = LongArray(n) { profile.intervalFor(it) }
        // El toque debe durar menos que el intervalo más corto, si no se pisan entre sí.
        val duration = profile.tapDurationMs.coerceIn(1, (intervals.min() / 2).coerceAtLeast(1))

        job = scope.launch {
            try {
                for (s in profile.startDelaySec downTo 1) {
                    _state.value = State(Phase.COUNTDOWN, s, 0, 0, profile.id)
                    delay(1000)
                }
                completed.set(0)
                failed.set(0)
                _state.value = State(Phase.RUNNING, 0, 0, 0, profile.id)

                val start = SystemClock.uptimeMillis()
                val next = LongArray(n) { start }
                val deadline = if (profile.stopMode == StopMode.AFTER_MINUTES)
                    start + profile.stopValue.coerceAtLeast(1) * 60_000L else Long.MAX_VALUE
                val maxTaps = if (profile.stopMode == StopMode.AFTER_TAPS)
                    profile.stopValue.coerceAtLeast(1).toLong() else Long.MAX_VALUE
                var taps = 0L

                while (isActive && gen == generation) {
                    val now = SystemClock.uptimeMillis()
                    if (now >= deadline) break

                    val due = ArrayList<Point>(n)
                    for (i in 0 until n) {
                        if (next[i] <= now) {
                            if (taps + due.size >= maxTaps) break
                            due.add(positions[i])
                            next[i] += intervals[i]
                            // Si el sistema se atrasó, no acumulamos toques pendientes.
                            if (next[i] < now) next[i] = now + intervals[i]
                        }
                    }
                    if (due.isNotEmpty()) {
                        dispatcher.tap(due, duration) { count, ok ->
                            if (gen != generation || _state.value.phase != Phase.RUNNING) return@tap
                            if (ok) completed.addAndGet(count.toLong()) else failed.addAndGet(count.toLong())
                            _state.value = State(Phase.RUNNING, 0, completed.get(), failed.get(), profile.id)
                        }
                        taps += due.size
                        if (taps >= maxTaps) break
                    }

                    val wait = next.min() - SystemClock.uptimeMillis()
                    if (wait > 0) delay(wait)
                }
            } finally {
                // Solo limpia el estado si nadie inició otra secuencia mientras tanto.
                if (gen == generation) _state.value = State()
            }
        }
    }

    fun stop() {
        generation++
        job?.cancel()
        job = null
        _state.value = State()
    }
}
