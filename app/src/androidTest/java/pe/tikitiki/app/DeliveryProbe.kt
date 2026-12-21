package pe.tikitiki.app

import android.app.Instrumentation
import android.os.Bundle
import android.os.SystemClock
import pe.tikitiki.app.accessibility.ClickAccessibilityService
import pe.tikitiki.app.data.*
import pe.tikitiki.app.engine.ClickEngine
import pe.tikitiki.app.overlay.OverlayController

class DeliveryProbe : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    private fun pressPlay(panel: OverlayController) {
        runOnMainSync {
            val button = checkNotNull(panel.visiblePlayButton) { "Control de inicio oculto" }
            check(button.isEnabled && button.performClick())
        }
    }

    private fun awaitPhase(phase: ClickEngine.Phase) {
        val deadline = SystemClock.uptimeMillis() + 5000
        while (ClickEngine.state.value.phase != phase && SystemClock.uptimeMillis() < deadline)
            SystemClock.sleep(20)
        check(ClickEngine.state.value.phase == phase) { ClickEngine.state.value.report() }
    }

    override fun onStart() {
        val result = runCatching {
            repeat(200) {
                if (ClickAccessibilityService.instance == null) SystemClock.sleep(100)
            }
            val service = checkNotNull(ClickAccessibilityService.instance) { "Servicio desconectado" }
            val receiver = "pe.tikitiki.app.preview.test"
            val initial = QuickLayout.create(720,1280,6,40L,false)
            runOnMainSync {
                check(!ClickAccessibilityService.autoOff(service))
                ProfileStore.save(initial)
                check(service.openPanel(initial.id))
                check(service.awaitingTikTok && service.currentPanel == null)
                check(!service.tap(listOf(android.graphics.Point(360,462)),50L) {})
                fun window(name: String) {
                    val event = android.view.accessibility.AccessibilityEvent.obtain(
                        android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
                    event.packageName = name
                    service.onAccessibilityEvent(event)
                }
                window("com.zhiliaoapp.musically")
                window("example.launcher")
                window("com.zhiliaoapp.musically.lite")
            }
            SystemClock.sleep(600)
            runOnMainSync {
                check(service.awaitingTikTok && service.currentPanel == null)
                check(!service.tap(listOf(android.graphics.Point(360,462)),50L) {})
                // El receptor aislado sustituye a TikTok solo dentro de esta prueba.
                val arm = service.javaClass.getDeclaredMethod("awaitDestination",String::class.java,String::class.java)
                arm.isAccessible = true
                check(arm.invoke(service,initial.id,receiver) == true)
                check(!service.tap(listOf(android.graphics.Point(360,462)),50L) {})
                android.util.Log.i("TikiGate","READY_FOR_RECEIVER")
            }
            var shown: OverlayController? = null
            repeat(100) {
                if (shown == null) {
                    SystemClock.sleep(100)
                    runOnMainSync { shown = service.currentPanel }
                }
            }
            val actual = checkNotNull(shown) { "Falta ventana autorizada" }
            for (speed in listOf(40L,100L,150L,40L,100L,150L)) {
                val profile = QuickLayout.create(720,1280,6,speed,false).copy(
                    stopMode=StopMode.AFTER_TAPS,stopValue=12)
                lateinit var overlay: OverlayController
                runOnMainSync {
                    ProfileStore.save(profile)
                    overlay = actual
                    overlay.show(profile)
                }
                SystemClock.sleep(1200)
                pressPlay(overlay)
                SystemClock.sleep(5000)
                val state = ClickEngine.state.value
                runOnMainSync { overlay.hide() }
                check(state.taps == 12L && state.reason == ClickEngine.Reason.LIMIT) { state.report() }
            }
            val profile = QuickLayout.create(720,1280,6,100L,false).copy(
                intervalMs=600L,stopMode=StopMode.AFTER_TAPS,stopValue=12,startDelaySec=0)
            lateinit var panel: OverlayController
            runOnMainSync {
                ProfileStore.save(profile)
                panel = actual
                panel.show(profile)
            }
            SystemClock.sleep(900)
            pressPlay(panel)
            // Detener durante una ronda real y reiniciar desde el mismo panel.
            val stopAt = SystemClock.uptimeMillis()+8000
            while (ClickEngine.state.value.completed < 2 && SystemClock.uptimeMillis() < stopAt)
                SystemClock.sleep(15)
            runOnMainSync {
                check(ClickEngine.state.value.completed == 2L)
                check(checkNotNull(panel.visibleStopButton).performClick())
            }
            awaitPhase(ClickEngine.Phase.IDLE)
            SystemClock.sleep(1200)
            runOnMainSync {
                check(ClickEngine.state.value.taps == 2L)
                check(ClickEngine.state.value.reason == ClickEngine.Reason.MANUAL)
                check(service.currentPanel === panel && ClickAccessibilityService.instance === service)
                check(ClickAccessibilityService.isEnabledInSettings(service))
                check(panel.visiblePlayButton != null)
            }
            pressPlay(panel)
            // Pausar entre contactos y conservar el orden que verifica el receptor externo.
            val first = SystemClock.uptimeMillis() + 8000
            while (ClickEngine.state.value.completed < 2 && SystemClock.uptimeMillis() < first)
                SystemClock.sleep(15)
            runOnMainSync {
                check(ClickEngine.state.value.completed == 2L)
                check(checkNotNull(panel.visibleCompactCounter).performClick())
            }
            awaitPhase(ClickEngine.Phase.PAUSED)
            val paused = ClickEngine.state.value
            check(paused.taps == 2L && paused.unresolved == 0L)
            SystemClock.sleep(1200)
            check(ClickEngine.state.value == paused) { "El motor avanzó durante la pausa" }
            pressPlay(panel)
            awaitPhase(ClickEngine.Phase.RUNNING)
            val until = SystemClock.uptimeMillis()+10000
            while (ClickEngine.state.value.completed < 6 && SystemClock.uptimeMillis()<until)
                SystemClock.sleep(15)
            runOnMainSync {
                val before = ClickEngine.state.value
                check(before.completed == 6L && before.phase == ClickEngine.Phase.RUNNING)
                check(panel.visibleStopButton != null)
                check((panel.visibleCycle ?: 0) in 1..6)
                val control = checkNotNull(panel.visibleFigureButton)
                check(control.performClick())
                check(control.text.toString() == "◇") { control.contentDescription.toString() }
                check(ClickEngine.state.value == before)
            }
            SystemClock.sleep(5000)
            val end = ClickEngine.state.value
            runOnMainSync { panel.hide() }
            check(end.completed == 12L && end.reason == ClickEngine.Reason.LIMIT) { end.report() }
            val ten = QuickLayout.create(720,1280,QuickLayout.DEFAULT_COUNT,100L,false)
                .copy(stopMode=StopMode.AFTER_TAPS,stopValue=202)
            repeat(2) {
                runOnMainSync {
                    ProfileStore.save(ten)
                    panel.show(ten)
                }
                SystemClock.sleep(1200)
                pressPlay(panel)
                val deadline = SystemClock.uptimeMillis()+65000
                while (ClickEngine.state.value.isActive && SystemClock.uptimeMillis()<deadline)
                    SystemClock.sleep(100)
                SystemClock.sleep(500)
                val rotated = ClickEngine.state.value
                runOnMainSync { panel.hide() }
                check(rotated.taps == 202L && rotated.reason == ClickEngine.Reason.LIMIT) { rotated.report() }
                check(ProfileStore.get(ten.id) == ten) { "La rotación alteró el perfil original" }
            }
            runOnMainSync {
                val countdown = ten.copy(startDelaySec=10)
                ProfileStore.save(countdown)
                panel.show(countdown)
            }
            SystemClock.sleep(900)
            pressPlay(panel)
            SystemClock.sleep(500)
            runOnMainSync {
                check(ClickEngine.state.value.phase == ClickEngine.Phase.COUNTDOWN)
                check(checkNotNull(panel.visibleStopButton).performClick())
                check(ClickEngine.state.value.phase == ClickEngine.Phase.IDLE)
                check(ClickEngine.state.value.attempts == 0L)
            }
            SystemClock.sleep(500)
            runOnMainSync {
                check(service.currentPanel === panel && ClickAccessibilityService.isEnabledInSettings(service))
                check(checkNotNull(panel.visibleStopButton).performClick())
                check(panel.isShowing && ClickAccessibilityService.instance === service)
                check(checkNotNull(panel.visibleCloseButton).performClick())
            }
            SystemClock.sleep(600)
            runOnMainSync {
                check(!actual.isShowing && ClickAccessibilityService.instance === service)
                check(ClickAccessibilityService.isEnabledInSettings(service))
                check(!service.tap(listOf(android.graphics.Point(248,462)),50L) {})
                // La opción explícita de desconexión sigue respetándose.
                ClickAccessibilityService.setAutoOff(service,true)
                check(service.openPanel(ten.id))
                val event = android.view.accessibility.AccessibilityEvent.obtain(
                    android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
                event.packageName = ClickAccessibilityService.TIKTOK
                service.onAccessibilityEvent(event)
            }
            SystemClock.sleep(1000)
            runOnMainSync { check(checkNotNull(actual.visibleCloseButton).performClick()) }
            repeat(50) {
                if (ClickAccessibilityService.isEnabledInSettings(service)) SystemClock.sleep(100)
            }
            check(!ClickAccessibilityService.isEnabledInSettings(service))
            check(ClickAccessibilityService.instance == null && !actual.isShowing)
            runOnMainSync { check(!service.tap(listOf(android.graphics.Point(360,462)),50L) {}) }
            "DELIVERY_OK PANEL_PLAY_PAUSE_RESUME_OK STOP_RESTART_OK KEEP_ACCESS_OK AUTO_OFF_OK"
        }.getOrElse { it.stackTraceToString() }
        finish(0,Bundle().apply { putString("stream",result) })
    }
}
