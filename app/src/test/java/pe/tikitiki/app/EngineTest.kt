package pe.tikitiki.app

import android.graphics.Point
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import pe.tikitiki.app.data.Profile
import pe.tikitiki.app.data.StopMode
import pe.tikitiki.app.engine.ClickEngine
import pe.tikitiki.app.ui.TapDetector

@OptIn(ExperimentalCoroutinesApi::class)
class EngineTest {
    private val main = StandardTestDispatcher()
    private val scheduler = main.scheduler
    private val points = List(5) { Point() }
    private val profile = Profile(startDelaySec = 0, stopMode = StopMode.AFTER_TAPS, stopValue = 7)
    private val state get() = ClickEngine.state.value
    private fun start(p: Profile = profile, d: ClickEngine.TapDispatcher) {
        ClickEngine.start(p, points, d) { scheduler.currentTime }
    }

    @Before fun setup() { Dispatchers.setMain(main) }
    @After fun cleanup() {
        ClickEngine.stop()
        scheduler.advanceUntilIdle()
        Dispatchers.resetMain()
    }

    @Test fun alternaCincoPuntos() {
        val order = mutableListOf<Int>()
        start { batch, _, done ->
            order.add(points.indexOfFirst { it === batch.single() })
            done(true)
            true
        }
        scheduler.advanceUntilIdle()
        assertEquals(listOf(0,1,2,3,4,0,1), order)
        assertEquals(7L, state.completed)
        assertFalse(state.isActive)
    }

    @Test fun simultaneoRespetaLimiteParcial() {
        start(profile.copy(sequential = false)) { _, _, done -> done(true); true }
        scheduler.advanceUntilIdle()
        assertEquals(2L, state.sent)
        assertEquals(7L, state.taps)
    }

    @Test fun esperaUltimaConfirmacion() {
        lateinit var finish: (Boolean) -> Unit
        start(profile.copy(stopValue = 1)) { _, _, done -> finish = done; true }
        scheduler.advanceTimeBy(500)
        assertTrue(state.isActive)
        assertEquals(0L, state.taps)
        finish(true)
        scheduler.advanceUntilIdle()
        assertEquals(1L, state.taps)
    }

    @Test fun timeoutNoSolapaGestos() {
        start { _, _, _ -> true }
        scheduler.advanceUntilIdle()
        assertEquals(1L, state.sent)
        assertEquals(1L, state.unresolved)
        assertFalse(state.isActive)
    }

    @Test fun detieneDuranteCuentaRegresiva() {
        start(profile.copy(startDelaySec = 3)) { _, _, _ -> error("Envío prematuro") }
        scheduler.advanceTimeBy(1000)
        ClickEngine.stop()
        scheduler.advanceUntilIdle()
        assertEquals(0L, state.sent)
        assertFalse(state.isActive)
    }

    @Test fun respetaIntervaloComun() {
        val times = mutableListOf<Long>()
        start(profile.copy(intervalMs = 500, stopValue = 3)) { _, _, done ->
            times.add(scheduler.currentTime)
            done(true)
            true
        }
        scheduler.advanceUntilIdle()
        assertEquals(listOf(500L, 500L), times.zipWithNext { a, b -> b - a })
    }

    @Test fun rechazo() {
        start { _, _, _ -> false }
        scheduler.advanceUntilIdle()
        assertEquals(0L, state.sent)
        assertEquals(1L, state.rejected)
    }

    @Test fun cancelacion() {
        start { _, _, done -> done(false); true }
        scheduler.advanceUntilIdle()
        assertEquals(ClickEngine.MAX_CANCELLED.toLong(), state.cancelled)
        assertEquals(0L, state.taps)
        assertEquals(ClickEngine.Reason.CANCELLED,state.reason)
    }

    @Test fun reintentaTrasUnaCancelacion() {
        val times = mutableListOf<Long>()
        start { _, _, done ->
            times.add(scheduler.currentTime)
            done(times.size != 2)
            true
        }
        scheduler.advanceUntilIdle()
        assertEquals(1L,state.cancelled)
        assertEquals(6L,state.taps)
        assertEquals(700L,times[2]-times[1])
        assertEquals(ClickEngine.Reason.LIMIT,state.reason)
    }

    @Test fun rapidaAlternaEnGruposConRitmoFijo() {
        val order = mutableListOf<Int>()
        val sizes = mutableListOf<Int>()
        val times = mutableListOf<Long>()
        ClickEngine.start(profile.withSpeed(Profile.FAST_MS).copy(stopValue=22),points,object : ClickEngine.TapDispatcher {
            override fun tap(points: List<Point>, durationMs: Long, onResult: (Boolean) -> Unit) = error("Se esperaba una serie")
            override fun series(points: List<Point>, durationMs: Long, spacingMs: Long, onResult: (Boolean) -> Unit): Boolean {
                assertEquals(10L,durationMs)
                assertEquals(80L,spacingMs)
                times.add(scheduler.currentTime)
                sizes.add(points.size)
                points.forEach { p -> order.add(this@EngineTest.points.indexOfFirst { it === p }) }
                CoroutineScope(main).launch { delay((points.size-1)*spacingMs+durationMs); onResult(true) }
                return true
            }
        }) { scheduler.currentTime }
        scheduler.advanceUntilIdle()
        assertEquals(List(22) { it%5 },order)
        assertEquals(listOf(5,5,5,5,2),sizes)
        assertEquals(22L,state.taps)
        assertTrue(times.drop(1).zipWithNext().all { (a,b) -> b-a in 400L..420L })
    }

    @Test fun pausaPorOtraAppConservaElContador() {
        start { _, _, done ->
            if (state.taps == 2L) ClickEngine.pause(ClickEngine.Reason.WINDOW)
            done(true)
            true
        }
        scheduler.advanceUntilIdle()
        assertEquals(ClickEngine.Phase.PAUSED,state.phase)
        assertEquals(ClickEngine.Reason.WINDOW,state.reason)
        assertEquals(3L,state.taps)
        assertTrue(ClickEngine.resume(points))
        scheduler.advanceUntilIdle()
        assertEquals(7L,state.taps)
    }

    @Test fun reinicioInmediatoAislaLaRespuestaDeLaRondaDetenida() {
        lateinit var anterior: (Boolean) -> Unit
        start { _, _, done -> anterior = done; true }
        scheduler.runCurrent()
        ClickEngine.stop()
        assertEquals(ClickEngine.Reason.MANUAL,state.reason)
        lateinit var actual: (Boolean) -> Unit
        start(profile.copy(stopValue=1)) { batch, _, done ->
            assertSame(points.first(),batch.single())
            actual = done
            true
        }
        scheduler.runCurrent()
        anterior(true)
        scheduler.runCurrent()
        assertTrue(state.isActive)
        assertEquals(0L,state.taps)
        actual(true)
        scheduler.advanceUntilIdle()
        assertEquals(1L,state.taps)
        assertEquals(ClickEngine.Reason.LIMIT,state.reason)
    }

    @Test fun ignoraRespuestaTrasParar() {
        lateinit var finish: (Boolean) -> Unit
        start { _, _, done -> finish = done; true }
        scheduler.advanceTimeBy(500)
        ClickEngine.stop()
        finish(true)
        scheduler.advanceUntilIdle()
        assertEquals(0L, state.completed)
        assertFalse(state.isActive)
    }

    @Test fun soloClicBreveSinArrastreNiSegundoDedo() {
        val detector = TapDetector(8)
        detector.down(Offset.Zero)
        assertTrue(detector.up(Offset.Zero, 50))
        detector.down(Offset.Zero)
        detector.move(Offset(20f, 0f))
        assertFalse(detector.up(Offset.Zero, 50))
        detector.down(Offset.Zero)
        detector.reset()
        assertFalse(detector.up(Offset.Zero, 50))
        detector.down(Offset.Zero)
        assertFalse(detector.up(Offset.Zero, 600))
    }

    @Test fun pausaExactaYReanudaConOtrosCentros() {
        val moved = List(5) { Point() }
        val batches = mutableListOf<List<Point>>()
        start(profile.copy(sequential = false)) { pts, _, done ->
            batches.add(pts)
            if (batches.size == 1) ClickEngine.pause()
            done(true)
            true
        }
        scheduler.advanceUntilIdle()
        assertEquals(ClickEngine.Phase.PAUSED, state.phase)
        assertEquals(5L, state.taps)
        assertFalse(ClickEngine.resume(emptyList()))
        assertTrue(ClickEngine.resume(moved))
        scheduler.advanceUntilIdle()
        assertTrue(batches[1].all { p -> moved.any { it === p } })
        assertEquals(7L, state.taps)
        assertEquals(ClickEngine.Phase.IDLE, state.phase)
    }

    @Test fun paradaEnPausaNoReanuda() {
        start { _, _, done -> ClickEngine.pause(); done(true); true }
        scheduler.advanceUntilIdle()
        ClickEngine.stop()
        assertFalse(ClickEngine.resume(points))
        scheduler.advanceUntilIdle()
        assertEquals(1L, state.attempts)
    }

    @Test fun pausaManualDuranteEspera() {
        start(profile.copy(intervalMs = 60000)) { _, _, done -> done(true); true }
        scheduler.advanceTimeBy(500)
        ClickEngine.pause()
        scheduler.runCurrent()
        assertEquals(ClickEngine.Phase.PAUSED, state.phase)
        assertEquals(1L, state.sent)
    }

    @Test fun limiteFinalTienePrioridad() {
        start(profile) { _, _, done -> done(true); true }
        scheduler.advanceUntilIdle()
        assertEquals(ClickEngine.Phase.IDLE, state.phase)
        assertEquals(7L, state.taps)
    }

    @Test fun limiteRealCincuenta() {
        start(profile.copy(stopValue = 50)) { _, _, done -> done(true); true }
        scheduler.advanceUntilIdle()
        assertEquals(50L,state.attempts)
        assertEquals(ClickEngine.Reason.LIMIT,state.reason)
    }

    @Test fun pausa45YFin50() {
        start(profile.copy(stopValue = 50)) { _, _, done ->
            if (state.taps == 44L) ClickEngine.pause()
            done(true); true
        }
        scheduler.advanceUntilIdle()
        assertEquals(45L,state.taps)
        assertEquals(ClickEngine.Reason.USER_PAUSE,state.reason)
        assertTrue(ClickEngine.resume(points))
        scheduler.advanceUntilIdle()
        assertEquals(50L,state.attempts)
        assertEquals(ClickEngine.Reason.LIMIT,state.reason)
    }

    @Test fun plantillaManualSupera50() {
        start(profile.copy(stopMode = Profile.templateStop(false), stopValue = 50)) { _, _, done -> done(true); true }
        scheduler.advanceTimeBy(9000)
        assertTrue(state.attempts > 50)
        ClickEngine.pause()
        scheduler.runCurrent()
        assertEquals(ClickEngine.Reason.USER_PAUSE,state.reason)
        ClickEngine.stop()
        assertEquals(ClickEngine.Reason.MANUAL,state.reason)
    }

    @Test fun plantillaPruebaLimitada() {
        assertEquals(StopMode.AFTER_TAPS,Profile.templateStop(true))
    }

    @Test fun bloqueoPanelNoCuenta() {
        start { _, _, _ -> ClickEngine.stop(ClickEngine.Reason.BLOCKED); false }
        scheduler.advanceUntilIdle()
        assertEquals(ClickEngine.Reason.BLOCKED,state.reason)
        assertEquals(0L,state.attempts)
    }

    @Test fun cancelacionEnUltimoIntento() {
        start(profile.copy(stopValue=1)) { _, _, done -> done(false); true }
        scheduler.advanceUntilIdle()
        assertEquals(ClickEngine.Reason.CANCELLED,state.reason)
    }

    @Test fun sinPanelListoNoCuentaIntentos() {
        start(d = object : ClickEngine.TapDispatcher {
            override suspend fun prepare(): Boolean { kotlinx.coroutines.delay(2000); return true }
            override fun tap(points: List<Point>, durationMs: Long, onResult: (Boolean) -> Unit) =
                error("El panel aún no está listo")
        })
        scheduler.advanceUntilIdle()
        assertEquals(ClickEngine.Reason.NOT_READY,state.reason)
        assertEquals(0L,state.attempts)
    }

    @Test fun esperaAntesDeReanudar() {
        var preparations = 0
        start(profile.copy(stopValue = 3), object : ClickEngine.TapDispatcher {
            override suspend fun prepare() = ++preparations == 1
            override fun tap(points: List<Point>, durationMs: Long, onResult: (Boolean) -> Unit): Boolean {
                if (state.taps == 1L) ClickEngine.pause()
                onResult(true)
                return true
            }
        })
        scheduler.advanceUntilIdle()
        assertTrue(ClickEngine.resume(points))
        scheduler.advanceUntilIdle()
        assertEquals(2L,state.attempts)
        assertEquals(ClickEngine.Reason.NOT_READY,state.reason)
    }

    @Test fun cambiaRitmoAlReanudar() {
        val times = mutableListOf<Long>()
        start(profile.copy(stopValue=5)) { _,_,done ->
            times.add(scheduler.currentTime)
            if (times.size == 3) ClickEngine.pause()
            done(true)
            true
        }
        scheduler.advanceUntilIdle()
        assertTrue(ClickEngine.resume(points,profile.copy(intervalMs=500)))
        scheduler.advanceUntilIdle()
        assertEquals(5L,state.taps)
        assertEquals(500L,times.last()-times[3])
    }

    @Test fun quickContinuesPastOneThousand() {
        val quick = pe.tikitiki.app.data.QuickLayout.create(720,1280,6,Profile.NORMAL_MS)
        ClickEngine.start(quick.copy(stopMode=StopMode.AFTER_TAPS,stopValue=1002),
            List(6) { Point() }, ClickEngine.TapDispatcher { _, _, done -> done(true); true }) {
            scheduler.currentTime
        }
        scheduler.advanceUntilIdle()
        assertEquals(1002L,state.taps)
        assertEquals(ClickEngine.Reason.LIMIT,state.reason)
    }

    @Test fun dejaMargenDespuesDeLaConfirmacion() {
        val times = mutableListOf<Long>()
        start(profile.copy(intervalMs=100L,stopValue=3)) { _,duration,done ->
            assertEquals(50L,duration)
            times.add(scheduler.currentTime)
            done(true)
            true
        }
        scheduler.advanceUntilIdle()
        assertEquals(3,times.size)
        assertTrue(times[1]-times[0] >= 300L)
        assertTrue(times.zipWithNext().all { (a,b) -> b-a >= Profile.REST_MS })
    }

    @Test fun cambioEnCalienteSinReinicio() {
        val changed = List(5) { Point() }
        val seen = mutableListOf<Point>()
        start(profile.copy(intervalMs=500)) { batch,_,done ->
            seen.add(batch.single())
            done(true)
            true
        }
        scheduler.advanceTimeBy(700)
        val before = state
        assertEquals(2L,before.attempts)
        assertFalse(ClickEngine.reposition("otro",changed))
        assertFalse(ClickEngine.reposition(profile.id,changed.take(1)))
        assertTrue(ClickEngine.reposition(profile.id,changed))
        assertEquals(before,state)
        scheduler.advanceUntilIdle()
        assertSame(changed[2],seen[2])
        assertEquals(7L,state.completed)
        assertFalse(ClickEngine.reposition(profile.id,points))
    }

    @Test fun rotaAntesDelContacto201Y401() {
        for (sequential in listOf(true,false)) {
            val groups = List(3) { List(6) { Point() } }
            var index = 0
            var received = 0
            val config = profile.copy(sequential = sequential, stopValue = 600)
            ClickEngine.start(config, groups.first(), object : ClickEngine.TapDispatcher {
                override fun rotatesFigures() = true
                override fun advanceFigure() {
                    assertEquals(200 * ++index, received)
                    assertTrue(ClickEngine.reposition(config.id, groups[index]))
                }
                override fun tap(points: List<Point>, durationMs: Long, onResult: (Boolean) -> Unit): Boolean {
                    points.forEach { point ->
                        assertTrue(groups[received / 200].any { it === point })
                        received++
                    }
                    onResult(true)
                    return true
                }
            }) { scheduler.currentTime }
            scheduler.advanceUntilIdle()
            assertEquals(600L, state.taps)
            assertEquals(2, index)
        }
    }

    @Test fun usaCoordenadasActualizadasAntesDelPrimerContacto() {
        val updated = points.map { Point() }
        start(profile.copy(stopValue = 1), object : ClickEngine.TapDispatcher {
            override suspend fun prepare() = ClickEngine.reposition(profile.id, updated)
            override fun tap(points: List<Point>, durationMs: Long, onResult: (Boolean) -> Unit): Boolean {
                assertSame(updated.first(), points.single())
                onResult(true)
                return true
            }
        })
        scheduler.advanceUntilIdle()
        assertEquals(1L, state.taps)
    }

    @Test fun separaPreparacionYConfirmacion() {
        start(profile.copy(stopValue=1),object : ClickEngine.TapDispatcher {
            override suspend fun prepare(): Boolean {
                assertEquals(ClickEngine.Phase.PREPARING,state.phase)
                kotlinx.coroutines.delay(175)
                return true
            }
            override fun tap(points: List<Point>, durationMs: Long, onResult: (Boolean)->Unit): Boolean {
                assertEquals(ClickEngine.Phase.RUNNING,state.phase)
                onResult(true)
                return true
            }
        })
        scheduler.advanceUntilIdle()
        assertEquals(175L,state.firstConfirmationMs!!)
    }
    @Test fun estadisticasAcotadas() {
        val window = pe.tikitiki.app.engine.TimingWindow()
        repeat(200) { window.add(it*100L) }
        assertTrue(window.summary().contains("10.00 gestos/s · 128 intervalos"))
        window.reset()
        assertEquals("Sin intervalos medidos",window.summary())
    }

    @Test fun concedeMargenSiLaConfirmacionLlegaTarde() {
        val times = mutableListOf<Long>()
        lateinit var confirm: (Boolean) -> Unit
        start(profile.copy(intervalMs=100L,stopValue=3)) { _,_,done ->
            times.add(scheduler.currentTime)
            confirm = done
            true
        }
        scheduler.runCurrent()
        confirm(true)
        scheduler.advanceTimeBy(301)
        scheduler.advanceTimeBy(99)
        confirm(true)
        scheduler.advanceTimeBy(147)
        assertEquals(listOf(0L,300L,546L),times)
        confirm(true)
        scheduler.advanceUntilIdle()
        assertEquals(3L,state.taps)
    }

    @Test fun progresoDelCiclo() {
        listOf(0L to 0, 1L to 1, 199L to 199, 200L to 200, 201L to 1, 400L to 200,
            10000000001L to 1).forEach { (taps,expected) ->
            assertEquals(expected,ClickEngine.State(taps=taps).cycleProgress)
        }
    }

    @Test fun limitaCalculosYReiniciaMuestras() {
        val window = pe.tikitiki.app.engine.TimingWindow()
        var summaries = 0
        repeat(1000) {
            window.add(40L*it)
            if (window.due()) {
                window.summary()
                summaries++
            }
        }
        assertEquals(20,summaries)
        window.reset()
        window.add(50000)
        assertFalse(window.due())
        window.add(50250)
        assertTrue(window.due())
        assertTrue(window.summary().contains("4.00 gestos/s"))
    }

    @Test fun cierreIncluyeUltimosIntervalos() {
        start(profile.copy(stopValue=5)) { _,_,done -> done(true); true }
        scheduler.advanceUntilIdle()
        assertTrue(state.timing.contains("4 intervalos"))
    }
}
