package pe.tikitiki.app.engine

import android.graphics.Point
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import pe.tikitiki.app.data.Profile
import pe.tikitiki.app.data.StopMode

/** El servicio y los controles se ejecutan en Main. Solo hay un gesto pendiente. */
object ClickEngine {
    enum class Phase { IDLE, COUNTDOWN, PREPARING, RUNNING, PAUSED }

    enum class Reason(val label: String) {
        NONE("En espera"), MANUAL("Parada manual"), LIMIT("Límite alcanzado"),
        TIME("Tiempo agotado"), USER_PAUSE("Pausa manual"),
        WINDOW("Cambio de app"), SCREEN("Pantalla apagada"), INTERRUPTED("Interrupción"),
        ROTATION("Cambio de pantalla"), CANCELLED("Android canceló"),
        REJECTED("Android rechazó"), TIMEOUT("Sin respuesta"), BLOCKED("Panel sobre punto"), NOT_READY("Panel sin preparar")
    }

    data class State(
        val phase: Phase = Phase.IDLE,
        val countdown: Int = 0,
        val profileId: String? = null,
        val sequential: Boolean = true,
        val attempts: Long = 0,
        val sent: Long = 0,
        val completed: Long = 0,
        val cancelled: Long = 0,
        val rejected: Long = 0,
        val taps: Long = 0,
        val reason: Reason = Reason.NONE,
        val limit: Int? = null,
        val firstConfirmationMs: Long? = null,
        val durationMs: Long = 0,
        val timing: String = "Sin intervalos medidos",
    ) {
        val isActive get() = phase == Phase.RUNNING || phase == Phase.COUNTDOWN || phase == Phase.PREPARING
        val unresolved get() = sent - completed - cancelled
        val cycleProgress: Int get() = if (taps == 0L) 0 else ((taps-1)%FIGURE_INTERVAL+1).toInt()
        val failed get() = cancelled + rejected
        fun report() = """
            Tiki-Tiki · ${if (sequential) "Secuencial" else "Simultáneo"}
            ${if (reason == Reason.NONE && isActive) "En curso" else reason.label} · límite de intentos ${limit ?: "sin tope"}
            Contactos intentados: $attempts · completados: $taps
            Gestos enviados: $sent · completados: $completed
            Cancelados: $cancelled · rechazados: $rejected · sin confirmar: $unresolved
            Primera confirmación tras cuenta atrás: ${firstConfirmationMs?.let { "$it ms" } ?: "pendiente"}
            Duración solicitada al sistema: $durationMs ms
            $timing
            Android confirma gestos. La app de destino decide el resultado.
        """.trimIndent()
    }

    fun interface TapDispatcher {
        fun rotatesFigures(): Boolean = false
        fun advanceFigure() {}
        suspend fun prepare(): Boolean = true
        fun tap(points: List<Point>, durationMs: Long, onResult: (Boolean) -> Unit): Boolean
        /** Toca los puntos uno tras otro, separados por [spacingMs], en un solo gesto de Android. */
        fun series(points: List<Point>, durationMs: Long, spacingMs: Long, onResult: (Boolean) -> Unit): Boolean =
            tap(points,durationMs,onResult)
    }

    // Grupos cortos: una pausa espera como mucho el grupo en curso.
    internal const val SERIES_SIZE = 5
    private const val SERIES_REST = 40L
    internal const val MAX_CANCELLED = 5
    private const val CANCEL_REST = 700L

    internal const val FIGURE_INTERVAL = 200L
    private var wakePause = CompletableDeferred<Unit>()
    private data class Resume(val points: List<Point>, val timing: Profile?)
    private var resumeGate: CompletableDeferred<Resume>? = null
    // Solo Main. El envío en curso conserva su lote y el siguiente usa el cambio completo.
    private var pendingPoints: List<Point>? = null
    fun reposition(id: String, positions: List<Point>): Boolean {
        val s = current.value
        if (!s.isActive || s.profileId != id || positions.size != count) return false
        pendingPoints = positions.toList()
        return true
    }

    private var count = 0
    var onFinished: ((State) -> Unit)? = null

    private var pauseReason = Reason.USER_PAUSE
    fun pause(reason: Reason = Reason.USER_PAUSE) {
        if (current.value.phase == Phase.RUNNING && wakePause.complete(Unit)) pauseReason = reason
    }

    fun resume(points: List<Point>, timing: Profile? = null): Boolean =
        points.size == count && resumeGate?.complete(Resume(points.toList(),timing)) == true

    private fun finish(reason: Reason) {
        pendingPoints = null
        resumeGate = null
        val last = current.value
        if (last.phase == Phase.IDLE) return
        current.value = last.copy(phase = Phase.IDLE, countdown = 0, reason = reason,
            timing = metrics?.summary() ?: last.timing)
        metrics = null
        if (last.attempts > 0 || reason == Reason.NOT_READY) onFinished?.invoke(current.value)
    }

    private var metrics: TimingWindow? = null
    private var job: Job? = null
    private val current = MutableStateFlow(State())
    val state = current.asStateFlow()

    fun start(
        profile: Profile, positions: List<Point>, dispatcher: TapDispatcher,
        clock: () -> Long = { SystemClock.uptimeMillis() },
    ) {
        stop()
        if (positions.isEmpty()) return
        var activePoints = positions.toList()
        val n = positions.size
        count = n
        wakePause = CompletableDeferred()
        val intervals = LongArray(n) { profile.intervalFor(it) }
        var common = profile.sameInterval
        // En secuencial esperamos la confirmación y el margen antes del siguiente envío.
        // Un intervalo de 40 ms no debe recortar un contacto de 50 ms a 20 ms.
        var duration = profile.effectiveDuration(intervals.min())
        var stats = State(Phase.COUNTDOWN, profile.startDelaySec, profile.id, profile.sequential,
            limit = profile.stopValue.takeIf { profile.stopMode == StopMode.AFTER_TAPS })
        current.value = stats
        job = CoroutineScope(Dispatchers.Main).launch {
            var reason = Reason.INTERRUPTED
            try {
                for (s in profile.startDelaySec downTo 1) {
                    current.value = stats.copy(countdown = s)
                    delay(1000)
                }
                val preparation = clock()
                val samples = TimingWindow().also { metrics = it }
                stats = stats.copy(phase = Phase.PREPARING, countdown = 0, durationMs = duration)
                current.value = stats
                if (withTimeoutOrNull(1500) { dispatcher.prepare() } != true) {
                    reason = Reason.NOT_READY
                    return@launch
                }
                stats = stats.copy(phase = Phase.RUNNING)
                current.value = stats
                val start = clock()
                val next = LongArray(n) { start }
                val limit = profile.stopValue.coerceAtLeast(1).toLong()
                var deadline = if (profile.stopMode == StopMode.AFTER_MINUTES)
                    start + limit * 60_000 else Long.MAX_VALUE
                val max = if (profile.stopMode == StopMode.AFTER_TAPS) limit else Long.MAX_VALUE
                var ready = start
                var cursor = 0
                var cancelledInRow = 0
                while (isActive && stats.attempts < max) {
                    val now = clock()
                    if (now >= deadline) { reason = Reason.TIME; break }
                    if (wakePause.isCompleted) {
                        val gate = CompletableDeferred<Resume>()
                        resumeGate = gate
                        current.value = stats.copy(phase = Phase.PAUSED, reason = pauseReason, timing = samples.summary())
                        val updated = gate.await()
                        pendingPoints = null
                        activePoints = updated.points
                        updated.timing?.let { timing ->
                            common = timing.sameInterval
                            for (i in intervals.indices) intervals[i] = timing.intervalFor(i)
                            duration = profile.effectiveDuration(intervals.min())
                            next.fill(clock())
                            ready = clock()
                        }
                        resumeGate = null
                        wakePause = CompletableDeferred()
                        current.value = stats.copy(phase = Phase.PREPARING, durationMs = duration)
                        if (withTimeoutOrNull(1500) { dispatcher.prepare() } != true) {
                            reason = Reason.NOT_READY
                            break
                        }
                        if (deadline != Long.MAX_VALUE) deadline += clock() - now
                        samples.reset()
                        stats = stats.copy(durationMs = duration, timing = samples.summary())
                        current.value = stats
                        continue
                    }
                    val wake = maxOf(ready, next.min()).coerceAtMost(deadline)
                    if (wake > now) {
                        withTimeoutOrNull(wake - now) { wakePause.await() }
                        continue
                    }
                    // Solo entre gestos, después de cualquier pausa y antes del siguiente lote.
                    val rotate = dispatcher.rotatesFigures()
                    val remaining = FIGURE_INTERVAL - stats.taps % FIGURE_INTERVAL
                    if (rotate && stats.taps > 0 && remaining == FIGURE_INTERVAL)
                        dispatcher.advanceFigure()
                    pendingPoints?.let { activePoints = it; pendingPoints = null }
                    val batch = ArrayList<Point>(n)
                    val series = profile.sequential && common && Profile.inSeries(intervals[0])
                    if (series) {
                        var size = minOf(SERIES_SIZE.toLong(), max - stats.attempts)
                        if (rotate) size = minOf(size, remaining)
                        repeat(size.toInt()) {
                            batch.add(activePoints[cursor])
                            cursor = (cursor + 1) % n
                        }
                    } else
                    for (offset in 0 until n) {
                        val i = (cursor + offset) % n
                        if (next[i] > now) continue
                        batch.add(activePoints[i])
                        next[i] = now + intervals[i]
                        if (profile.sequential) {
                            cursor = (i + 1) % n
                            break
                        }
                        if (rotate && batch.size.toLong() >= remaining) break
                        if (stats.attempts + batch.size >= max) break
                    }
                    ready = now + if (series) intervals[0]*batch.size
                        else if (profile.sequential && common) intervals[0] else Profile.MIN_INTERVAL_MS
                    val length = if (series) intervals[0]*(batch.size-1)+duration else duration
                    val result = CompletableDeferred<Boolean>()
                    val accepted = try {
                        if (series) dispatcher.series(batch, duration, intervals[0]) { result.complete(it) }
                        else dispatcher.tap(batch, duration) { result.complete(it) }
                    } catch (_: IllegalArgumentException) {
                        false
                    } catch (_: SecurityException) {
                        false
                    } catch (_: IllegalStateException) {
                        ensureActive()
                        false
                    }
                    ensureActive()
                    if (!accepted) {
                        reason = Reason.REJECTED
                        stats = stats.copy(attempts = stats.attempts + batch.size, rejected = stats.rejected + 1)
                        current.value = stats
                        break
                    }
                    stats = stats.copy(attempts = stats.attempts + batch.size, sent = stats.sent + 1)
                    current.value = stats
                    val ok = withTimeoutOrNull(length + 2000) { result.await() }
                    if (ok == null) { reason = Reason.TIMEOUT; break }
                    stats = if (ok) {
                        val confirmed = clock()
                        samples.add(confirmed)
                        stats.copy(completed = stats.completed + 1, taps = stats.taps + batch.size,
                            firstConfirmationMs = stats.firstConfirmationMs ?: (confirmed-preparation),
                            timing = if (samples.due()) samples.summary() else stats.timing)
                    }
                    else stats.copy(cancelled = stats.cancelled + 1)
                    current.value = stats
                    if (!ok) {
                        // Un dedo en la pantalla cancela el gesto. Dejarle terminar y reintentar.
                        reason = Reason.CANCELLED
                        if (++cancelledInRow >= MAX_CANCELLED) break
                        ready = clock() + CANCEL_REST
                        continue
                    }
                    cancelledInRow = 0
                    reason = Reason.INTERRUPTED
                    // El callback de Android puede preceder al onClick de la ventana receptora.
                    // Evitar que un nuevo DOWN se adelante al procesamiento del UP anterior.
                    if (profile.sequential) {
                        // El primer clic tras cambiar las ventanas puede quedar en cola
                        // mientras la aplicación receptora recupera el foco.
                        val late = (clock()-now-length).coerceIn(0L,100L)
                        val rest = if (stats.completed == 1L && intervals.min() <= 150L)
                            300L else (if (series) SERIES_REST else Profile.REST_MS) + late
                        ready = maxOf(ready, clock() + rest)
                    }
                    if (stats.attempts >= max) reason = Reason.LIMIT
                }
            } finally {
                if (isActive) finish(reason)
            }
        }
    }

    fun stop(reason: Reason = Reason.MANUAL) {
        job?.cancel()
        job = null
        finish(reason)
    }
}
