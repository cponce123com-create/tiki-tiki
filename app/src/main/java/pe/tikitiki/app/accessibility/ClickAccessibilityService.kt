package pe.tikitiki.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.view.WindowManager
import android.graphics.PixelFormat
import pe.tikitiki.app.overlay.ManualGesture
import pe.tikitiki.app.overlay.Route
import pe.tikitiki.app.overlay.MotionKind
import pe.tikitiki.app.overlay.Zone
import android.graphics.Point
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pe.tikitiki.app.data.ProfileStore
import pe.tikitiki.app.engine.ClickEngine
import pe.tikitiki.app.overlay.OverlayController

/**
 * Servicio de accesibilidad: es lo único que Android permite usar para tocar la pantalla
 * en otras apps. También dibuja el panel flotante (TYPE_ACCESSIBILITY_OVERLAY), así que
 * no hace falta el permiso extra de "mostrar sobre otras apps".
 */
class ClickAccessibilityService : AccessibilityService(), ClickEngine.TapDispatcher {

    private val main = Handler(Looper.getMainLooper())
    private var overlay: OverlayController? = null

    private val screenOff = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) { dismissGesture(); ClickEngine.stop(ClickEngine.Reason.SCREEN) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        androidx.core.content.ContextCompat.registerReceiver(
            this, screenOff, android.content.IntentFilter(Intent.ACTION_SCREEN_OFF),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        ProfileStore.init(this)
        ClickEngine.onFinished = ProfileStore::record
        instance = this
        overlay = OverlayController(this, this, ::showGesture)
        _connected.value = true
    }

    private var manual: ManualGesture? = null
    private var generation = 0
    private var pending = false
    private val gestureWindows get() = getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private fun dismissGesture() {
        generation++
        pending = false
        manual?.let { gestureWindows.removeViewImmediate(it) }
        manual = null
    }

    private fun showGesture(zone: Zone) {
        dismissGesture()
        val view = ManualGesture(this, zone, ::confirmRoute, ::dismissGesture)
        gestureWindows.addView(view, WindowManager.LayoutParams(-1,-1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT))
        manual = view
    }

    private fun confirmRoute(route: Route) {
        dismissGesture()
        val token = generation
        pending = true
        fun finish(message: String) {
            if (token != generation) return
            pending = false
            generation++
            Toast.makeText(this,message,Toast.LENGTH_SHORT).show()
        }
        fun send(previous: GestureDescription.StrokeDescription? = null) {
            if (token != generation) return
            val hold = route.kind == MotionKind.DRAG && previous == null
            val path = Path().apply {
                moveTo(route.a.x.toFloat(),route.a.y.toFloat())
                if (!hold && route.kind != MotionKind.HOLD)
                    lineTo(route.end.x.toFloat(),route.end.y.toFloat())
            }
            val accepted = runCatching {
                val stroke = previous?.continueStroke(path,0,route.ms,false)
                    ?: GestureDescription.StrokeDescription(path,0,if (hold) 600L else route.ms,hold)
                val callback = object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (hold) send(stroke) else finish("Gesto completado por Android")
                    }
                    override fun onCancelled(gestureDescription: GestureDescription?) = finish("Gesto cancelado")
                }
                dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(),callback,main)
            }.getOrDefault(false)
            if (!accepted) finish("Android rechazó el gesto")
        }
        main.postDelayed({ send() }, 700L)
        main.postDelayed({ finish("Sin confirmación del gesto") }, 6500L)
    }

    private var foreground: String? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val next = event.packageName?.toString() ?: return
        if (next == packageName && event.className?.toString() != pe.tikitiki.app.MainActivity::class.java.name) return
        if (foreground != next) dismissGesture()
        if (foreground != next && ClickEngine.state.value.phase != ClickEngine.Phase.IDLE) {
            ClickEngine.stop(ClickEngine.Reason.WINDOW)
        }
        foreground = next
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        dismissGesture()
        ClickEngine.stop(ClickEngine.Reason.ROTATION)
        overlay?.hide()
    }

    override fun onInterrupt() {
        dismissGesture()
        ClickEngine.stop(ClickEngine.Reason.INTERRUPTED)
    }

    /** Botón de pánico: Bajar volumen detiene los toques. */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && (manual != null || pending || ClickEngine.state.value.phase != ClickEngine.Phase.IDLE)) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                dismissGesture()
                ClickEngine.stop()
                Toast.makeText(this, "Toques detenidos", Toast.LENGTH_SHORT).show()
            }
            return true
        }
        return false
    }

    override fun onUnbind(intent: Intent?): Boolean {
        shutdown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        unregisterReceiver(screenOff)
        shutdown()
        super.onDestroy()
    }

    private fun shutdown() {
        dismissGesture()
        ClickEngine.stop(ClickEngine.Reason.INTERRUPTED)
        overlay?.hide()
        overlay = null
        if (instance === this) instance = null
        _connected.value = false
    }

    /** Abre el panel flotante con el perfil indicado. */
    fun canRunLocalCheck() = overlay?.isShowing != true && !pending && manual == null &&
        ClickEngine.state.value.phase == ClickEngine.Phase.IDLE

    fun openPanel(profileId: String): Boolean {
        val profile = ProfileStore.get(profileId) ?: return false
        dismissGesture()
        overlay?.show(profile) ?: return false
        return true
    }

    // El motor llama desde el hilo principal. No dejar gestos en cola al parar.
    override fun tap(points: List<Point>, durationMs: Long, onResult: (Boolean) -> Unit): Boolean {
        if (points.size > GestureDescription.getMaxStrokeCount()) return false
        val builder = GestureDescription.Builder()
        points.forEach { p ->
            val path = Path().apply { moveTo(p.x.toFloat(), p.y.toFloat()) }
            builder.addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
        }
        val callback = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) = onResult(true)
            override fun onCancelled(gestureDescription: GestureDescription?) = onResult(false)
        }
        return dispatchGesture(builder.build(), callback, main)
    }

    companion object {
        @Volatile
        var instance: ClickAccessibilityService? = null
            private set

        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()

        /** Comprueba en Ajustes si el servicio está activado (aunque aún no se haya conectado). */
        fun isEnabledInSettings(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val me = "${context.packageName}/${ClickAccessibilityService::class.java.name}"
            return enabled.split(':').any { it.equals(me, ignoreCase = true) }
        }

        fun openAccessibilitySettings(context: Context) {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
