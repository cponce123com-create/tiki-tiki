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
            for (speed in listOf(40L,100L,150L,40L,100L,150L)) {
                val profile = QuickLayout.create(720,1280,6,speed,false).copy(
                    stopMode=StopMode.AFTER_TAPS,stopValue=12)
                lateinit var overlay: OverlayController
                runOnMainSync {
                    ProfileStore.save(profile)
                    overlay = OverlayController(service,service) { error("Editor inesperado") }
                    overlay.show(profile)
                }
                SystemClock.sleep(1200)
                runOnMainSync { overlay.togglePlay() }
                SystemClock.sleep(5000)
                val state = ClickEngine.state.value
                runOnMainSync { overlay.hide() }
                check(state.taps == 12L && state.reason == ClickEngine.Reason.LIMIT) { state.report() }
            }
            "DELIVERY_OK"
        }.getOrElse { it.stackTraceToString() }
        finish(0,Bundle().apply { putString("stream",result) })
    }
}
