package pe.tikitiki.app.overlay

import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import pe.tikitiki.app.data.Profile
import pe.tikitiki.app.data.ProfileStore
import pe.tikitiki.app.engine.ClickEngine
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Dibuja el panel flotante y los puntos numerados encima de cualquier app.
 *
 * Panel:  [⠿ mover] [▶/■] [estado] [+] [−] [✕]
 * Puntos: círculos numerados que se arrastran con el dedo. Mientras corre la secuencia
 *         se retiran y se vuelven a colocar al pausar o finalizar.
 */
@SuppressLint("ClickableViewAccessibility", "SetTextI18n")
class OverlayController(
    private val context: Context,
    private val dispatcher: ClickEngine.TapDispatcher,
    private val openGesture: (Zone) -> Unit,
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = context.resources.displayMetrics.density

    private var profileId: String? = null
    private var editor: ZoneEditor? = null
    private var panel: View? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var playBtn: TextView? = null
    private var statusTxt: TextView? = null
    private var addBtn: TextView? = null
    private var removeBtn: TextView? = null
    private val targets = mutableListOf<Pair<TextView, WindowManager.LayoutParams>>()
    private var scope: CoroutineScope? = null

    private var settings = Profile()
    private var fold: ((Boolean) -> Unit)? = null
    private var previousPhase = ClickEngine.Phase.IDLE
    private val targetSize get() = dp(settings.markerSize)
    private val maxPoints get() = min(Profile.MAX_POINTS, GestureDescription.getMaxStrokeCount())

    val isShowing get() = panel != null

    // ───────────────────────── Mostrar / ocultar ─────────────────────────

    fun show(profile: Profile) {
        hide()
        settings = profile
        profileId = profile.id

        val metrics = context.resources.displayMetrics
        val points = profile.points.ifEmpty {
            listOf(Profile.defaultPoint(0, metrics.widthPixels, metrics.heightPixels, profile.intervalMs))
        }
        points.take(maxPoints).forEach { addTarget(it.x, it.y) }
        createPanel(profile.name)

        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { s ->
            s.launch { ClickEngine.state.collect { render(it) } }
        }
    }

    fun hide() {
        closeEditor()
        if (panel != null && !ClickEngine.state.value.isActive) savePositions()
        ClickEngine.stop()
        scope?.cancel()
        scope = null
        targets.forEach { (v, _) -> runCatching { wm.removeView(v) } }
        targets.clear()
        detached = false
        panel?.let { runCatching { wm.removeView(it) } }
        fold = null
        previousPhase = ClickEngine.Phase.IDLE
        panel = null
        panelParams = null
        profileId = null
    }

    // ───────────────────────── Panel de control ─────────────────────────

    private fun createPanel(title: String) {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(30).toFloat()
                setColor(Color.parseColor("#EE1C1B29"))
            }
            elevation = dp(8).toFloat()
        }

        val handle = iconButton("⠿", Color.TRANSPARENT, Color.parseColor("#99FFFFFF"), "Mover panel")
        val play = iconButton("▶", ACCENT, Color.WHITE, "Iniciar o detener").apply {
            textSize = 18f
            setOnClickListener { togglePlay() }
        }
        val status = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), 0, dp(10), 0)
            minWidth = dp(92)
            maxLines = 2
            text = title
        }
        val add = iconButton("+", Color.parseColor("#33FFFFFF"), Color.WHITE, "Agregar punto").apply {
            setOnClickListener { addPoint() }
        }
        val remove = iconButton("−", Color.parseColor("#33FFFFFF"), Color.WHITE, "Quitar punto").apply {
            setOnClickListener { removePoint() }
        }
        val close = iconButton("✕", Color.TRANSPARENT, Color.parseColor("#CCFFFFFF"), "Cerrar panel").apply {
            setOnClickListener { hide() }
        }

        val stop = iconButton("■", STOP_RED, Color.WHITE, "Finalizar").apply {
            setOnClickListener { ClickEngine.stop() }
        }
        val zone = iconButton("Zona", ACCENT, Color.WHITE, "Editar zona").apply {
            textSize = 13f
            setOnClickListener { editZone() }
        }
        val gesture = iconButton("Gesto", ACCENT, Color.WHITE, "Gesto manual").apply {
            textSize = 12f
            setOnClickListener {
                if (ClickEngine.state.value.phase != ClickEngine.Phase.IDLE) {
                    notifyUser("Finaliza primero con ■")
                    return@setOnClickListener
                }
                val raw = profileId?.let { ProfileStore.get(it) }?.zone ?: return@setOnClickListener
                val limits = runCatching { Zone.decode(raw) }.getOrNull()
                    ?: return@setOnClickListener notifyUser("Revisa la zona")
                hide()
                openGesture(limits)
            }
        }
        val extras = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            listOf(zone, gesture, add, remove, close).forEach { addView(it, dp(48), dp(44)) }
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = bar.background
            bar.background = null
            addView(bar)
            addView(extras)
        }
        status.maxWidth = dp(146)
        status.textSize = 11f
        status.contentDescription = "Mostrar u ocultar herramientas"
        status.setOnClickListener {
            extras.visibility = if (extras.visibility == View.GONE) View.VISIBLE else View.GONE
        }
        listOf(handle, play, status, stop).forEachIndexed { i, v ->
            val lp = LinearLayout.LayoutParams(
                if (v === status) LinearLayout.LayoutParams.WRAP_CONTENT else dp(44),
                dp(44)
            )
            if (i > 0) lp.marginStart = dp(4)
            bar.addView(v, lp)
        }

        val params = baseParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT
        ).apply {
            x = dp(12)
            y = dp(80)
        }
        val bubble = iconButton("▶", ACCENT, Color.WHITE, "Abrir controles").apply {
            alpha = 0.78f
            textSize = 15f
        }
        container.addView(bubble, dp(48), dp(48))
        bubble.visibility = View.GONE
        var oldX = params.x
        var oldY = params.y
        fold = { small ->
            if (small != (bubble.visibility == View.VISIBLE)) {
                if (small) {
                    oldX = params.x
                    oldY = params.y
                    params.x = if (params.x > context.resources.displayMetrics.widthPixels/2)
                        context.resources.displayMetrics.widthPixels - dp(48) else 0
                } else {
                    params.x = oldX
                    params.y = oldY
                }
                bubble.visibility = if (small) View.VISIBLE else View.GONE
                bar.visibility = if (small) View.GONE else View.VISIBLE
                extras.visibility = bar.visibility
                wm.updateViewLayout(container, params)
            }
        }
        handle.contentDescription = "Toca para minimizar o arrastra para mover"
        handle.setOnClickListener { fold?.invoke(true) }
        bubble.setOnClickListener {
            if (ClickEngine.state.value.isActive) togglePlay()
            fold?.invoke(false)
        }
        makeDraggable(bubble, container, params)
        makeDraggable(handle, container, params)
        wm.addView(container, params)

        panel = container
        panelParams = params
        playBtn = play
        statusTxt = status
        addBtn = add
        removeBtn = remove
    }

    private var detached = false
    private var lastRender = 0L

    private fun render(state: ClickEngine.State) {
        // Limitar los redibujados sin retrasar inicio, parada ni cuenta regresiva.
        val now = android.os.SystemClock.uptimeMillis()
        if (state.phase == ClickEngine.Phase.RUNNING && state.attempts > 0 &&
            lastRender != 0L && now - lastRender < 200L) return
        lastRender = if (state.phase == ClickEngine.Phase.RUNNING) now else 0L
        val running = state.isActive
        if (previousPhase != state.phase) {
            if (!running || settings.compact) fold?.invoke(running)
            previousPhase = state.phase
        }
        val bubble = (panel as? LinearLayout)?.getChildAt(2) as? TextView
        bubble?.text = if (state.phase == ClickEngine.Phase.RUNNING)
            "Ⅱ\n${state.attempts}" else if (running) "${state.countdown}" else "▶"
        bubble?.textSize = if (running) 11f else 15f
        bubble?.contentDescription = if (running) "Pausar y mostrar controles" else "Mostrar controles"

        playBtn?.text = if (state.phase == ClickEngine.Phase.RUNNING) "Ⅱ" else if (running) "■" else "▶"
        (playBtn?.background as? GradientDrawable)?.setColor(if (running) STOP_RED else ACCENT)

        statusTxt?.text = when (state.phase) {
            ClickEngine.Phase.PAUSED -> "${state.reason.label}\n${state.attempts} · ▶ reanudar"
            ClickEngine.Phase.COUNTDOWN -> "Empieza en ${state.countdown}…"
            ClickEngine.Phase.RUNNING ->
                "Android: ${state.completed}\n${state.attempts}/${state.limit ?: "∞"} intentos"
            ClickEngine.Phase.IDLE -> when {
                state.profileId != profileId || state.reason == ClickEngine.Reason.NONE ->
                    "${targets.size} puntos\n${settings.stopLabel()}"
                else -> "${state.reason.label}\n${state.attempts} intentos"
            }
        }

        val editable = state.phase == ClickEngine.Phase.IDLE
        listOf(addBtn, removeBtn).forEach {
            it?.isEnabled = editable
            it?.alpha = if (editable) 1f else 0.35f
        }

        // Retirar las ventanas completas. Conservar sus parámetros para pausa y parada.
        if (running && !detached) {
            targets.forEach { (v, _) -> if (v.isAttachedToWindow) wm.removeViewImmediate(v) }
            detached = true
        } else if (!running && detached) {
            targets.forEach { (v, params) -> if (!v.isAttachedToWindow) wm.addView(v, params) }
            detached = false
        }
        if (!running) targets.forEach { (v, _) ->
            v.visibility = if (editor != null) View.INVISIBLE else View.VISIBLE
        }
    }

    internal fun togglePlay() {
        if (ClickEngine.state.value.phase == ClickEngine.Phase.RUNNING) return ClickEngine.pause()
        if (ClickEngine.state.value.isActive) {
            ClickEngine.stop()
            return
        }
        val id = profileId ?: return
        if (targets.any { !it.first.isLaidOut || !it.first.isAttachedToWindow }) {
            notifyUser("Espera a que aparezcan los puntos")
            return
        }
        savePositions()
        val profile = ProfileStore.get(id) ?: return
        val points = currentCenters()
        val area = runCatching { Zone.decode(profile.zone) }.getOrNull()
        val bounds = android.graphics.Rect()
        panel?.getGlobalVisibleRect(bounds)
        panel?.let {
            val loc = IntArray(2)
            it.getLocationOnScreen(loc)
            bounds.set(loc[0], loc[1], loc[0]+it.width, loc[1]+it.height)
        }
        if (area == null || points.any { !area.allows(XY(it.x,it.y)) || bounds.contains(it.x,it.y) }) {
            notifyUser("Revisa Zona y aparta el panel de los puntos")
            return
        }
        if (ClickEngine.state.value.phase == ClickEngine.Phase.PAUSED) {
            if (!ClickEngine.resume(points)) notifyUser("Finaliza con ■ y vuelve a iniciar")
        } else {
            // Tras plegarse o moverse, el panel puede ocupar un punto que antes estaba libre.
            val location = IntArray(2)
            ClickEngine.start(profile, points, object : ClickEngine.TapDispatcher {
                override suspend fun prepare(): Boolean {
                    var stable = 0
                    while (stable < 2) {
                        val view = panel ?: return false
                        if (!view.isAttachedToWindow) return false
                        kotlinx.coroutines.suspendCancellableCoroutine<Unit> { continuation ->
                            view.postOnAnimation { if (continuation.isActive) continuation.resumeWith(Result.success(Unit)) }
                        }
                        stable = if (detached && targets.none { it.first.isAttachedToWindow } &&
                            view.isLaidOut && !view.isLayoutRequested) stable + 1 else 0
                    }
                    return true
                }

                override fun tap(batch: List<Point>, ms: Long, done: (Boolean) -> Unit): Boolean {
                val view = panel
                view?.getLocationOnScreen(location)
                return if (view == null || batch.any {
                    it.x in location[0] until location[0] + view.width &&
                    it.y in location[1] until location[1] + view.height
                }) {
                    ClickEngine.stop(ClickEngine.Reason.BLOCKED)
                    false
                } else dispatcher.tap(batch, ms, done)
                }
            })
        }
    }

    private fun notifyUser(message: String) {
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun closeEditor() {
        editor?.let { wm.removeView(it) }
        editor = null
        panel?.visibility = View.VISIBLE
        render(ClickEngine.state.value)
    }

    private fun editZone() {
        if (ClickEngine.state.value.isActive) return notifyUser("Primero pulsa pausa")
        val id = profileId ?: return
        val profile = ProfileStore.get(id) ?: return
        val area = runCatching { Zone.decode(profile.zone) }.getOrElse {
            notifyUser("Zona ilegible. Dibuja una nueva antes de guardar")
            Zone()
        }
        val centers = currentCenters()
        val view = ZoneEditor(context, area, centers, { zone, points ->
            ProfileStore.get(id)?.let { ProfileStore.save(it.copy(zone = zone.encode())) }
            ProfileStore.updatePositions(id, points.map { it.x to it.y })
            targets.forEachIndexed { i, (v,p) ->
                p.x += points[i].x - centers[i].x
                p.y += points[i].y - centers[i].y
                wm.updateViewLayout(v,p)
            }
            closeEditor()
        }, ::closeEditor)
        wm.addView(view, baseParams(-1,-1))
        editor = view
        panel?.visibility = View.GONE
        targets.forEach { it.first.visibility = View.INVISIBLE }
    }

    // ───────────────────────── Puntos ─────────────────────────

    private fun addPoint() {
        if (targets.size >= maxPoints) {
            statusTxt?.text = "Máximo $maxPoints puntos"
            return
        }
        val m = context.resources.displayMetrics
        val p = Profile.defaultPoint(targets.size, m.widthPixels, m.heightPixels, 0)
        addTarget(p.x, p.y)
        targets.last().first.post { savePositions() }
        render(ClickEngine.state.value)
    }

    private fun removePoint() {
        if (targets.size <= 1) {
            statusTxt?.text = "Necesitas al menos 1 punto"
            return
        }
        val (v, _) = targets.removeAt(targets.lastIndex)
        runCatching { wm.removeView(v) }
        savePositions()
        render(ClickEngine.state.value)
    }

    private fun addTarget(centerX: Int, centerY: Int) {
        val number = targets.size + 1
        val size = targetSize
        val view = TextView(context).apply {
            text = if (settings.numbered) number.toString() else ""
            alpha = settings.opacity / 100f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            contentDescription = "Punto $number"
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (settings.ring) 0x410C1220 else ACCENT)
                setStroke(dp(2), Color.WHITE)
            }
        }
        val params = baseParams(size, size).apply {
            x = centerX - size / 2
            y = centerY - size / 2
        }
        makeDraggable(view, view, params) { savePositions() }
        wm.addView(view, params)
        targets.add(view to params)

        // Algunas pantallas desplazan la ventana (barra de estado, notch). Corregimos una vez
        // para que el centro del círculo quede exactamente donde se guardó.
        view.post {
            val loc = IntArray(2)
            view.getLocationOnScreen(loc)
            val dx = (centerX - size / 2) - loc[0]
            val dy = (centerY - size / 2) - loc[1]
            if (dx != 0 || dy != 0) {
                params.x += dx
                params.y += dy
                runCatching { wm.updateViewLayout(view, params) }
            }
        }
    }

    /** Centro real de cada punto en coordenadas de pantalla: ahí es donde se toca. */
    private fun currentCenters(): List<Point> = targets.map { (v, p) ->
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        if (loc[0] == 0 && loc[1] == 0 && !v.isAttachedToWindow) {
            Point(p.x + targetSize / 2, p.y + targetSize / 2)
        } else {
            Point(loc[0] + v.width / 2, loc[1] + v.height / 2)
        }
    }

    private fun savePositions() {
        if (detached) return
        val id = profileId ?: return
        if (targets.isEmpty() || targets.any { it.first.width == 0 }) return
        val centers = currentCenters().map { it.x to it.y }
        if (ProfileStore.get(id)?.points?.map { it.x to it.y } != centers)
            ProfileStore.updatePositions(id, centers)
    }

    // ───────────────────────── Utilidades ─────────────────────────

    private fun baseParams(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    /** Arrastrar [handle] mueve la ventana de [window]. Un toque sin mover se trata como clic. */
    private fun makeDraggable(
        handle: View,
        window: View,
        params: WindowManager.LayoutParams,
        onDrop: (() -> Unit)? = null,
    ) {
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        val slop = dp(6)
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x; startY = params.y
                    touchX = e.rawX; touchY = e.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - touchX
                    val dy = e.rawY - touchY
                    if (!moved && (abs(dx) > slop || abs(dy) > slop)) moved = true
                    if (moved) {
                        val screen = context.resources.displayMetrics
                        params.x = (startX + dx.roundToInt()).coerceIn(0,(screen.widthPixels-window.width).coerceAtLeast(0))
                        params.y = (startY + dy.roundToInt()).coerceIn(0,(screen.heightPixels-window.height).coerceAtLeast(0))
                        runCatching { wm.updateViewLayout(window, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (moved) onDrop?.invoke() else if (e.actionMasked == MotionEvent.ACTION_UP) handle.performClick()
                    true
                }
                else -> false
            }
        }
    }

    private fun iconButton(label: String, bg: Int, fg: Int, desc: String) = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        textSize = 20f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(fg)
        contentDescription = desc
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(bg)
        }
    }

    private fun dp(v: Int) = (v * density).roundToInt()

    private companion object {
        val ACCENT = Color.parseColor("#5B3DF5")
        val STOP_RED = Color.parseColor("#E5484D")
    }
}
