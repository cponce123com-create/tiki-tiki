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

    override fun onStart() {
        val result = runCatching {
            repeat(200) {
                if (ClickAccessibilityService.instance == null) SystemClock.sleep(100)
            }
            val service = checkNotNull(ClickAccessibilityService.instance) { "Servicio desconectado" }
            val points = listOf(180,360,540,240,480).mapIndexed { i,x ->
                TapPoint(x, if (i<3) 600 else 800, 400)
            }
            val profile = QuickLayout.create(720,1280,5,150L,false).copy(points=points, intervalMs=400, sequential=true,
                stopMode=StopMode.AFTER_TAPS,stopValue=10,startDelaySec=0,compact=true)
            lateinit var overlay: OverlayController
            runOnMainSync {
                ProfileStore.save(profile)
                overlay = OverlayController(service,service) { error("Editor inesperado") }
                overlay.show(profile)
            }
            SystemClock.sleep(1200)
            runOnMainSync { overlay.togglePlay() }
            SystemClock.sleep(7000)
            val state = ClickEngine.state.value
            runOnMainSync { overlay.hide() }
            check(state.taps == 10L && state.reason == ClickEngine.Reason.LIMIT) { state.report() }
            "DELIVERY_OK"
        }.getOrElse { it.stackTraceToString() }
        finish(0,Bundle().apply { putString("stream",result) })
    }
}
