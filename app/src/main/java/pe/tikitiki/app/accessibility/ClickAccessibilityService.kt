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
            if (intent.action == Intent.ACTION_SCREEN_OFF) endSession(ClickEngine.Reason.SCREEN)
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
        lastConfig = android.content.res.Configuration(resources.configuration)
        overlay = OverlayController(this, this, { endSession(ClickEngine.Reason.MANUAL) }, ::showGesture)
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
        if (!allowed()) return
        dismissGesture()
        val view = ManualGesture(this, zone, ::confirmRoute) { endSession(ClickEngine.Reason.MANUAL) }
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
            endSession(ClickEngine.Reason.MANUAL)
        }
        fun send(previous: GestureDescription.StrokeDescription? = null) {
            if (token != generation || !allowed()) return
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
    private var destination: String? = null
    private var waitingProfile: String? = null
    internal val awaitingTikTok get() = waitingProfile != null
    private val expiry = Runnable {
        if (waitingProfile != null) {
            clearSession(ClickEngine.Reason.WINDOW)
            Toast.makeText(this,"No se detectó TikTok. Vuelve a Tiki-Tiki y pulsa Abrir TikTok.",Toast.LENGTH_LONG).show()
        }
    }
    private var lastConfig: android.content.res.Configuration? = null
    private var lastCancel = 0L
    // El usuario abrió la cortina del sistema: seguir solo cuando TikTok recupere el foco.
    private var held = false
    private val resumeHeld = Runnable {
        val s = ClickEngine.state.value
        if (allowed() && s.phase == ClickEngine.Phase.PAUSED && s.reason == ClickEngine.Reason.WINDOW)
            currentPanel?.togglePlay()
    }
    private var showScheduled = false
    private val showWhenStable = Runnable {
        showScheduled = false
        val id = waitingProfile ?: return@Runnable
        if (foreground != destination || destination == null) return@Runnable
        val profile = ProfileStore.get(id)
        waitingProfile = null
        main.removeCallbacks(expiry)
        if (profile != null && allowed()) overlay?.show(profile)
        else clearSession(ClickEngine.Reason.WINDOW)
    }
    internal val currentPanel get() = overlay?.takeIf { it.isShowing }
    private fun allowed() = instance === this && destination != null &&
        destination == foreground && waitingProfile == null &&
        getSystemService(android.os.PowerManager::class.java)?.isInteractive == true &&
        getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == false

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (instance !== this || event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val next = event.packageName?.toString()
        if (next == packageName && event.className?.toString() != pe.tikitiki.app.MainActivity::class.java.name) return
        // Solo una actividad a pantalla completa reemplaza a TikTok. Los avisos de mensajes,
        // el teclado, el volumen y las burbujas son ventanas flotantes que no la sustituyen.
        if (next != destination && next != packageName && !event.isFullScreen) {
            if (next == SYSTEM_UI && android.os.SystemClock.uptimeMillis()-lastCancel < 1500L) hold()
            return
        }
        foreground = next?.takeIf { it == destination || it == packageName }
        if (waitingProfile != null) {
            // El lanzador y el splash pueden alternarse. No autorizar gestos durante la transición.
            if (next != destination) {
                main.removeCallbacks(showWhenStable)
                showScheduled = false
            }
            else if (!showScheduled) {
                showScheduled = true
                main.postDelayed(showWhenStable,350)
            }
        } else if (destination != null && next == destination) {
            overlay?.setSuspended(false)
            if (held) {
                held = false
                main.postDelayed(resumeHeld,500)
            }
        } else if (destination != null) {
            // Abrir Tiki-Tiki o elegir la desconexión automática cierra la sesión.
            // Al pasar a otra app se conserva en pausa hasta volver.
            if (next == packageName || autoOff(this) || currentPanel == null) endSession(ClickEngine.Reason.WINDOW)
            else {
                held = false
                main.removeCallbacks(resumeHeld)
                dismissGesture()
                overlay?.setSuspended(true)
            }
        } else if (destination == null && next != packageName && ClickEngine.state.value.isActive) {
            ClickEngine.stop(ClickEngine.Reason.WINDOW)
        }
    }

    /** Un toque del usuario seguido de una ventana del sistema suele ser la cortina abierta. */
    private fun hold() {
        if (destination == null || ClickEngine.state.value.phase != ClickEngine.Phase.RUNNING) return
        held = true
        ClickEngine.pause(ClickEngine.Reason.WINDOW)
    }

    private fun clearSession(reason: ClickEngine.Reason) {
        held = false
        main.removeCallbacks(resumeHeld)
        main.removeCallbacks(showWhenStable)
        showScheduled = false
        destination = null
        waitingProfile = null
        main.removeCallbacks(expiry)
        dismissGesture()
        ClickEngine.stop(reason)
        overlay?.hide()
    }

    private fun endSession(reason: ClickEngine.Reason) {
        val close = destination != null && autoOff(this)
        clearSession(reason)
        if (close) turnOff()
    }

    fun turnOff() {
        if (instance !== this) return
        shutdown()
        disableSelf()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // El modo oscuro, el teclado o el idioma no mueven los puntos. El tamaño y el giro sí.
        val geometry = android.content.pm.ActivityInfo.CONFIG_ORIENTATION or
            android.content.pm.ActivityInfo.CONFIG_SCREEN_SIZE or
            android.content.pm.ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE or
            android.content.pm.ActivityInfo.CONFIG_DENSITY
        val changes = lastConfig?.diff(newConfig) ?: geometry
        lastConfig = android.content.res.Configuration(newConfig)
        if (changes and geometry != 0) clearSession(ClickEngine.Reason.ROTATION)
    }

    // Otra app puede pedir esta interrupción. Pausar sin perder el panel ni el contador.
    override fun onInterrupt() {
        dismissGesture()
        ClickEngine.pause(ClickEngine.Reason.INTERRUPTED)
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
        if (instance !== this) return
        clearSession(ClickEngine.Reason.INTERRUPTED)
        main.removeCallbacksAndMessages(null)
        overlay = null
        if (instance === this) instance = null
        _connected.value = false
    }

    /** Abre el panel flotante con el perfil indicado. */
    fun canRunLocalCheck() = destination == null && overlay?.isShowing != true && !pending && manual == null &&
        ClickEngine.state.value.phase == ClickEngine.Phase.IDLE

    fun openPanel(profileId: String) = awaitDestination(profileId,TIKTOK)

    private fun awaitDestination(profileId: String, target: String): Boolean {
        if (instance !== this || target.isBlank() || target == packageName ||
            ProfileStore.get(profileId) == null || overlay == null) return false
        clearSession(ClickEngine.Reason.MANUAL)
        destination = target
        waitingProfile = profileId
        main.postDelayed(expiry, 32000)
        return true
    }

    fun localTap(points: List<Point>, durationMs: Long, onResult: (Boolean) -> Unit): Boolean {
        if (instance !== this || destination != null || foreground != packageName) return false
        return dispatchPoints(points,durationMs,onResult)
    }

    override fun tap(points: List<Point>, durationMs: Long, onResult: (Boolean) -> Unit): Boolean {
        if (!allowed()) return false
        return dispatchPoints(points,durationMs,onResult)
    }

    override fun series(points: List<Point>, durationMs: Long, spacingMs: Long, onResult: (Boolean) -> Unit): Boolean {
        if (!allowed()) return false
        return dispatchPoints(points,durationMs,onResult,spacingMs)
    }

    private fun dispatchPoints(points: List<Point>, durationMs: Long, onResult: (Boolean) -> Unit, spacingMs: Long = 0L): Boolean {
        if (points.size > GestureDescription.getMaxStrokeCount()) return false
        val builder = GestureDescription.Builder()
        points.forEachIndexed { i, p ->
            val path = Path().apply { moveTo(p.x.toFloat(), p.y.toFloat()) }
            builder.addStroke(GestureDescription.StrokeDescription(path, i*spacingMs, durationMs))
        }
        val callback = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) = onResult(true)
            override fun onCancelled(gestureDescription: GestureDescription?) {
                lastCancel = android.os.SystemClock.uptimeMillis()
                onResult(false)
            }
        }
        return dispatchGesture(builder.build(), callback, main)
    }

    companion object {
        private const val SYSTEM_UI = "com.android.systemui"
        const val TIKTOK = "com.zhiliaoapp.musically"
        fun autoOff(context: Context) = context.getSharedPreferences("safety",0).getBoolean("autoOff",false)
        fun setAutoOff(context: Context, value: Boolean) =
            context.getSharedPreferences("safety",0).edit().putBoolean("autoOff",value).apply()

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
