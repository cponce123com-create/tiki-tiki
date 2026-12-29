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
import pe.tikitiki.app.data.QuickLayout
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
    private val finishSession: (() -> Unit)? = null,
    private val openGesture: (Zone) -> Unit,
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = context.resources.displayMetrics.density

    private var profileId: String? = null
    private var editor: ZoneEditor? = null
    private var panel: View? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var playBtn: TextView? = null
    private var compactCounter: TextView? = null
    private var cycleBar: android.widget.ProgressBar? = null
    private var closeButton: TextView? = null
    private var expandedStop: TextView? = null
    private var compactStop: TextView? = null
    private var statusTxt: TextView? = null
    private var addBtn: TextView? = null
    private var removeBtn: TextView? = null
    private val targets = mutableListOf<Pair<TextView, WindowManager.LayoutParams>>()
    private var scope: CoroutineScope? = null

    private var settings = Profile()
    private var figure: Figure? = null
    private var figureButtons = emptyList<TextView>()
    private var placed = emptyList<XY>()

    private fun showFigure(value: Figure?) {
        figure = value
        figureButtons.forEach {
            it.text = value?.symbol ?: "M"
            it.contentDescription = "Cambiar figura · " + (value?.label ?: "Manual")
        }
    }

    internal val visiblePlayButton get() = playBtn?.takeIf { it.isShown }
    internal val visibleCompactCounter get() = compactCounter?.takeIf { it.isShown }
    internal val visibleCloseButton get() = closeButton?.takeIf { it.isShown }
    internal val visibleStopButton get() = compactStop?.takeIf { it.isShown }
        ?: expandedStop?.takeIf { it.isShown }
    internal val visibleCycle get() = cycleBar?.takeIf { it.isShown }?.progress

    internal val visibleFigureButton: TextView?
        get() = figureButtons.firstOrNull { it.isShown }

    private fun activeProfile(id: String): Profile? {
        val m = context.resources.displayMetrics
        return ProfileStore.get(id)?.onScreen(m.widthPixels,m.heightPixels)
    }

    private fun changeFigure(automatic: Boolean = false) {
        val id = profileId ?: return
        val profile = activeProfile(id) ?: return
        val zone = runCatching { Zone.decode(profile.zone) }.getOrNull()
        if (zone?.area?.mode != "R") return notifyUser("Elige una zona rectangular")
        if (targets.size < 3) return notifyUser("Se necesitan al menos tres puntos")
        val view = panel ?: return
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val margin = targetSize / 2
        val bounds = android.graphics.Rect(loc[0]-margin,loc[1]-margin,
            loc[0]+view.width+margin,loc[1]+view.height+margin)
        val metrics = context.resources.displayMetrics
        val before = if (detached) placed else currentCenters().map { XY(it.x,it.y) }
        if (before.size != targets.size) return
        for (offset in 1..Figure.entries.size) {
            val next = Figure.entries[((figure?.ordinal ?: -1)+offset)%Figure.entries.size]
            val points = next.positions(zone,targets.size,targetSize) ?: continue
            if (points == before || points.any { bounds.contains(it.x,it.y) ||
                    it.x !in margin until metrics.widthPixels-margin ||
                    it.y !in margin until metrics.heightPixels-margin }) continue
            if (ClickEngine.state.value.isActive &&
                !ClickEngine.reposition(id,points.map { Point(it.x,it.y) })) return
            targets.forEachIndexed { i,(v,params) ->
                params.x += points[i].x-before[i].x
                params.y += points[i].y-before[i].y
                if (v.isAttachedToWindow) wm.updateViewLayout(v,params)
            }
            placed = points
            if (!automatic) ProfileStore.save(withPositions(profile,points,false))
            showFigure(next)
            timingBar?.visibility = View.GONE
            return
        }
        notifyUser("Amplía la zona o aparta el panel para separar los puntos")
    }

    private var frame: View? = null
    private var frameParams: WindowManager.LayoutParams? = null
    private var timingBar: LinearLayout? = null
    private var fold: ((Boolean) -> Unit)? = null
    private var previousPhase = ClickEngine.Phase.IDLE
    private val targetSize get() = dp(settings.markerSize)
    private val maxPoints get() = min(Profile.MAX_POINTS, GestureDescription.getMaxStrokeCount())

    val isShowing get() = panel != null
    internal val isSuspended get() = suspended
    private var suspended = false

    /** Oculta el panel mientras otra app ocupa la pantalla. Conserva puntos, figura y contador. */
    fun setSuspended(value: Boolean) {
        if (panel == null || suspended == value) return
        if (value) {
            closeEditor()
            when (ClickEngine.state.value.phase) {
                ClickEngine.Phase.RUNNING -> ClickEngine.pause(ClickEngine.Reason.WINDOW)
                ClickEngine.Phase.COUNTDOWN, ClickEngine.Phase.PREPARING -> ClickEngine.stop(ClickEngine.Reason.WINDOW)
                else -> Unit
            }
        }
        suspended = value
        panel?.visibility = if (value) View.GONE else View.VISIBLE
        lastTaps = -1L
        lastRender = 0L
        render(ClickEngine.state.value)
    }

    // ───────────────────────── Mostrar / ocultar ─────────────────────────

    fun show(source: Profile) {
        hide()
        val m = context.resources.displayMetrics
        val profile = source.onScreen(m.widthPixels,m.heightPixels)
        settings = profile
        profileId = profile.id

        val metrics = context.resources.displayMetrics
        val points = profile.points.ifEmpty {
            listOf(Profile.defaultPoint(0, metrics.widthPixels, metrics.heightPixels, profile.intervalMs))
        }
        if (profile.id == QuickLayout.ID) {
            val area = runCatching { Zone.decode(profile.zone).area }.getOrNull()
            if (area?.mode == "R") {
                val left = minOf(area.a.x,area.b.x)
                val top = minOf(area.a.y,area.b.y)
                val params = baseParams(abs(area.a.x-area.b.x),abs(area.a.y-area.b.y)).apply {
                    x = left
                    y = top
                    flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                }
                frameParams = params
                frame = View(context).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(18).toFloat()
                        setColor(0x14092839)
                        setStroke(dp(1),0xAC67EADD.toInt(),dp(7).toFloat(),dp(5).toFloat())
                    }
                    wm.addView(this,params)
                    post {
                        if (isAttachedToWindow) {
                            val loc = IntArray(2)
                            getLocationOnScreen(loc)
                            params.x += left-loc[0]
                            params.y += top-loc[1]
                            wm.updateViewLayout(this,params)
                        }
                    }
                }
            }
        }
        points.take(maxPoints).forEach { addTarget(it.x, it.y) }
        placed = points.take(maxPoints).map { XY(it.x,it.y) }
        createPanel(profile.name)
        val zone = runCatching { Zone.decode(profile.zone) }.getOrNull()
        showFigure(if (profile.manual) null else zone?.let { z -> Figure.entries.firstOrNull {
            it.positions(z,placed.size,targetSize) == placed
        } })

        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { s ->
            s.launch { ClickEngine.state.collect { render(it) } }
        }
    }

    fun hide() {
        closeEditor()
        suspended = false
        if (panel != null && figure == null && !ClickEngine.state.value.isActive) savePositions()
        ClickEngine.stop()
        scope?.cancel()
        scope = null
        targets.forEach { (v, _) -> runCatching { wm.removeViewImmediate(v) } }
        frame?.takeIf { it.isAttachedToWindow }?.let { wm.removeViewImmediate(it) }
        frame = null
        frameParams = null
        timingBar = null
        targets.clear()
        detached = false
        panel?.let { runCatching { wm.removeViewImmediate(it) } }
        figureButtons = emptyList()
        placed = emptyList()
        fold = null
        previousPhase = ClickEngine.Phase.IDLE
        panel = null
        compactCounter = null
        closeButton = null
        expandedStop = null
        compactStop = null
        cycleBar = null
        statusTxt = null
        playBtn = null
        addBtn = null
        removeBtn = null
        lastTaps = -1L
        lastRender = 0L
        panelParams = null
        profileId = null
    }

    // ───────────────────────── Panel de control ─────────────────────────

    private fun createPanel(title: String) {
        val screen = context.resources.displayMetrics
        val actionWidth = min(dp(48), (screen.widthPixels-dp(12))/6)
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(Color.parseColor("#F20C1828"))
                setStroke(dp(1),0x665DDFD4)
            }
            elevation = dp(8).toFloat()
        }

        val handle = iconButton("⠿", Color.TRANSPARENT, Color.parseColor("#99FFFFFF"), "Mover panel")
        val play = iconButton("▶", ACCENT, 0xFF0A2130.toInt(), "Iniciar o detener").apply {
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
            setOnClickListener { finishSession?.invoke() ?: hide() }
        }

        val stop = iconButton("■", STOP_RED, Color.WHITE, "Detener toques y conservar el panel").apply {
            setOnClickListener { ClickEngine.stop() }
        }
        closeButton = close
        expandedStop = stop
        val zone = iconButton("Zona", 0xFF1F3D50.toInt(), ACCENT, "Editar zona").apply {
            textSize = 13f
            setOnClickListener { editZone() }
        }
        val gesture = iconButton("Gesto", 0xFF1F3D50.toInt(), ACCENT, "Gesto manual").apply {
            textSize = 12f
            setOnClickListener {
                if (ClickEngine.state.value.phase != ClickEngine.Phase.IDLE) {
                    notifyUser("Finaliza primero con ■")
                    return@setOnClickListener
                }
                val raw = profileId?.let { activeProfile(it) }?.zone ?: return@setOnClickListener
                val limits = runCatching { Zone.decode(raw) }.getOrNull()
                    ?: return@setOnClickListener notifyUser("Revisa la zona")
                hide()
                openGesture(limits)
            }
        }
        val config = iconButton("⚙", 0xFF1F3D50.toInt(), ACCENT, "Volver a editar el perfil").apply {
            setOnClickListener {
                val id = profileId ?: return@setOnClickListener
                hide()
                val intent = android.content.Intent(context, pe.tikitiki.app.MainActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                        android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("editProfile", id)
                runCatching { context.startActivity(intent) }.onFailure {
                    notifyUser("Abre Tiki-Tiki y edita el perfil guardado")
                }
            }
        }
        val extras = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            listOf(config, zone, gesture, add, remove, close).forEach { addView(it, actionWidth, dp(48)) }
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = bar.background
            bar.background = null
            addView(bar)
            addView(extras)
        }
        status.gravity = Gravity.CENTER
        status.minWidth = 0
        status.textSize = 11f
        status.ellipsize = android.text.TextUtils.TruncateAt.END
        status.contentDescription = "Mostrar u ocultar herramientas"
        status.setOnClickListener {
            extras.visibility = if (extras.visibility == View.GONE) View.VISIBLE else View.GONE
        }
        fun figureButton() = iconButton("M",0xFF1F3D50.toInt(),ACCENT,"Cambiar figura").apply {
            textSize = 21f
            setOnClickListener { changeFigure() }
        }
        val expandedFigure = figureButton()
        val compactFigure = figureButton()
        figureButtons = listOf(expandedFigure,compactFigure)
        status.maxWidth = min(dp(116),screen.widthPixels-4*actionWidth-dp(28)).coerceAtLeast(dp(48))
        listOf(handle, play, status, expandedFigure, stop).forEachIndexed { i, v ->
            val lp = LinearLayout.LayoutParams(
                if (v === status) LinearLayout.LayoutParams.WRAP_CONTENT else actionWidth,
                dp(48)
            )
            if (i > 0) lp.marginStart = dp(4)
            bar.addView(v, lp)
        }

        val params = baseParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT
        ).apply {
            x = ((context.resources.displayMetrics.widthPixels - dp(288))/2).coerceAtLeast(0)
            y = (context.resources.displayMetrics.heightPixels * 0.135f).roundToInt()
        }
        val bubble = iconButton("▶", ACCENT, Color.WHITE, "Abrir controles").apply {
            alpha = 0.95f
            textSize = 15f
            setTextColor(0xFF08222B.toInt())
        }
        compactCounter = bubble
        container.addView(bubble, dp(48), dp(48))
        bubble.visibility = View.GONE
        container.addView(compactFigure,dp(48),dp(48))
        compactFigure.visibility = View.GONE
        val cycle = android.widget.ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal).apply {
            max = ClickEngine.FIGURE_INTERVAL.toInt()
            progressTintList = android.content.res.ColorStateList.valueOf(ACCENT)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0xFF375364.toInt())
            visibility = View.GONE
        }
        cycleBar = cycle
        container.addView(cycle,dp(40),dp(8))
        val finishButton = iconButton("■",0xFF482632.toInt(),0xFFFFA6AC.toInt(),"Detener toques y conservar el panel").apply {
            visibility = View.GONE
            setOnClickListener { ClickEngine.stop() }
        }
        compactStop = finishButton
        container.addView(finishButton,dp(48),dp(48))
        val chooser = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        timingBar = chooser
        container.addView(chooser)
        var oldX = params.x
        var oldY = params.y
        fold = { small ->
            if (small != (bubble.visibility == View.VISIBLE)) {
                if (small) {
                    oldX = params.x
                    oldY = params.y
                    // Plegar en el lado contrario a los puntos para no taparlos.
                    val center = if (placed.isEmpty()) params.x + container.width/2
                        else screen.widthPixels - placed.sumOf { it.x }/placed.size
                    params.x = if (center > screen.widthPixels/2) screen.widthPixels - dp(48) else 0
                } else {
                    params.x = oldX
                    params.y = oldY
                }
                chooser.visibility = View.GONE
                bubble.visibility = if (small) View.VISIBLE else View.GONE
                compactFigure.visibility = bubble.visibility
                if (!small) {
                    cycle.visibility = View.GONE
                    finishButton.visibility = View.GONE
                }
                bar.visibility = if (small) View.GONE else View.VISIBLE
                extras.visibility = bar.visibility
                wm.updateViewLayout(container, params)
            }
        }
        handle.contentDescription = "Toca para minimizar o arrastra para mover"
        handle.setOnClickListener {
            fold?.invoke(true)
            lastTaps = -1
            lastRender = 0
            if (ClickEngine.state.value.isActive) {
                compactStop?.visibility = View.VISIBLE
                render(ClickEngine.state.value)
            }
        }
        bubble.setOnClickListener {
            if (ClickEngine.state.value.isActive) togglePlay()
            fold?.invoke(false)
        }
        makeDraggable(bubble, container, params)
        makeDraggable(handle, container, params)
        container.addOnLayoutChangeListener { v,_,_,_,_,_,_,_,_ ->
            val x = params.x.coerceIn(0,(screen.widthPixels-v.width).coerceAtLeast(0))
            val y = params.y.coerceIn(0,(screen.heightPixels-v.height).coerceAtLeast(0))
            if (v.isAttachedToWindow && (params.x != x || params.y != y)) {
                params.x = x
                params.y = y
                wm.updateViewLayout(v,params)
            }
        }
        wm.addView(container, params)
        container.post {
            if (container.isAttachedToWindow && bubble.visibility == View.GONE) {
                params.x = ((context.resources.displayMetrics.widthPixels - container.width)/2).coerceAtLeast(0)
                wm.updateViewLayout(container,params)
            }
        }

        panel = container
        panelParams = params
        playBtn = play
        statusTxt = status
        addBtn = add
        removeBtn = remove
    }

    private var detached = false
    private var lastRender = 0L
    private var lastTaps = -1L

    private fun render(state: ClickEngine.State) {
        // Limitar los redibujados sin retrasar inicio, parada ni cuenta regresiva.
        val now = android.os.SystemClock.uptimeMillis()
        val running = state.isActive
        val active = state.phase == ClickEngine.Phase.RUNNING
        val transition = previousPhase != state.phase
        val counterOnly = active && !transition && detached
        if (counterOnly && (state.taps == lastTaps ||
            (now-lastRender < 300 && state.cycleProgress != ClickEngine.FIGURE_INTERVAL.toInt()))) return
        lastTaps = state.taps
        lastRender = now
        if (transition) {
            if (!running || settings.compact) fold?.invoke(running)
            previousPhase = state.phase
        }
        val bubble = compactCounter
        val compact = bubble?.visibility == View.VISIBLE
        val cycling = figure != null && targets.size >= 3
        if (compact && active) {
            bubble?.text = "Ⅱ\n${state.taps}"
            cycleBar?.apply {
                visibility = if (cycling) View.VISIBLE else View.GONE
                progress = state.cycleProgress
                contentDescription = "Ciclo ${state.cycleProgress} de $max"
            }
        } else if (active) {
            val detail = if (cycling) "${state.cycleProgress}/${ClickEngine.FIGURE_INTERVAL} · ${figure?.label}" else "Manual"
            val total = state.limit?.let { "${state.taps}/$it" } ?: state.taps.toString()
            statusTxt?.text = "Android · $total\n$detail"
        }
        if (counterOnly) return
        compactStop?.visibility = if (compact && running) View.VISIBLE else View.GONE
        if (!active) cycleBar?.apply {
            visibility = if (compact && running && cycling) View.VISIBLE else View.GONE
            progress = state.cycleProgress
        }
        frame?.visibility = if (running || editor != null || suspended) View.GONE else View.VISIBLE
        if (running) timingBar?.visibility = View.GONE
        if (!active) bubble?.text = when {
            state.phase == ClickEngine.Phase.PREPARING -> "…"
            running -> "${state.countdown}"
            else -> "▶"
        }
        bubble?.textSize = if (running) 11f else 15f
        bubble?.contentDescription = if (active) "Pausar y mostrar controles" else if (running) "Cancelar inicio" else "Mostrar controles"

        playBtn?.text = if (state.phase == ClickEngine.Phase.RUNNING) "Ⅱ" else if (running) "■" else "▶"
        (playBtn?.background as? GradientDrawable)?.setColor(if (running) STOP_RED else ACCENT)

        playBtn?.contentDescription = if (active) "Pausar" else if (running) "Cancelar inicio" else "Iniciar o reanudar"
        if (!active) statusTxt?.text = when (state.phase) {
            ClickEngine.Phase.PREPARING -> "Preparando puntos…"
            ClickEngine.Phase.PAUSED -> "${state.reason.label}\n${state.attempts} · ▶ reanudar"
            ClickEngine.Phase.COUNTDOWN -> "Empieza en ${state.countdown}…"
            ClickEngine.Phase.RUNNING -> ""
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
            frame?.takeIf { it.isAttachedToWindow }?.let { wm.removeViewImmediate(it) }
            targets.forEach { (v, _) -> if (v.isAttachedToWindow) wm.removeViewImmediate(v) }
            detached = true
        } else if (!running && detached) {
            frame?.let { v -> if (!v.isAttachedToWindow) frameParams?.let { wm.addView(v,it) } }
            targets.forEach { (v, params) -> if (!v.isAttachedToWindow) wm.addView(v, params) }
            detached = false
        }
        if (!running) targets.forEach { (v, _) ->
            v.visibility = if (editor != null || suspended) View.INVISIBLE else View.VISIBLE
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
        // Una figura puede seguir pendiente de layout al pulsar iniciar.
        // Solo el modo manual depende de las ventanas de los marcadores.
        val points = if (figure != null && placed.size == targets.size) {
            placed.map { Point(it.x,it.y) }
        } else {
            savePositions()
            currentCenters()
        }
        val profile = activeProfile(id) ?: return
        placed = points.map { XY(it.x,it.y) }
        val area = runCatching { Zone.decode(profile.zone) }.getOrNull()
        val bounds = android.graphics.Rect()
        panel?.getGlobalVisibleRect(bounds)
        panel?.let {
            val loc = IntArray(2)
            it.getLocationOnScreen(loc)
            bounds.set(loc[0], loc[1], loc[0]+it.width, loc[1]+it.height)
        }
        val m = context.resources.displayMetrics
        val radius = (targetSize+1)/2
        if (area == null || !area.accepts(placed,targetSize) ||
            placed.any { it.x !in radius until m.widthPixels-radius || it.y !in radius until m.heightPixels-radius }) {
            return notifyUser("Separa los puntos y deja espacio en los bordes de la zona")
        }
        if (points.any { bounds.contains(it.x,it.y) }) {
            notifyUser("Revisa Zona y aparta el panel de los puntos")
            return
        }
        if (ClickEngine.state.value.phase == ClickEngine.Phase.PAUSED) {
            if (!ClickEngine.resume(points, profile)) notifyUser("Finaliza con ■ y vuelve a iniciar")
        } else {
            // Tras plegarse o moverse, el panel puede ocupar un punto que antes estaba libre.
            val location = IntArray(2)
            ClickEngine.start(profile, points, object : ClickEngine.TapDispatcher {
                private var firstStart = true
                override fun rotatesFigures() = figure != null && targets.size >= 3
                override fun advanceFigure() = changeFigure(automatic=true)

                override suspend fun prepare(): Boolean {
                    var stable = 0
                    while (stable < 2) {
                        val view = panel ?: return false
                        if (!view.isAttachedToWindow) return false
                        kotlinx.coroutines.suspendCancellableCoroutine<Unit> { continuation ->
                            view.postOnAnimation { if (continuation.isActive) continuation.resumeWith(Result.success(Unit)) }
                        }
                        stable = if (detached && frame?.isAttachedToWindow != true && targets.none { it.first.isAttachedToWindow } &&
                            view.isLaidOut && !view.isLayoutRequested) stable + 1 else 0
                    }
                    // Dejar que Android retire las superficies de entrada antes del primer DOWN.
                    kotlinx.coroutines.delay(150)
                    if (!detached || !viewReady()) return false
                    // Aplicar la misma transición que el botón antes del primer envío.
                    // Respetar los puntos manuales y la figura al reanudar.
                    if (firstStart && id == QuickLayout.ID && figure == Figure.GRID && targets.size >= 3) {
                        changeFigure(automatic=true)
                    }
                    firstStart = false
                    return ClickEngine.reposition(id, placed.map { Point(it.x,it.y) })
                }

                private fun viewReady() = panel?.isAttachedToWindow == true &&
                    targets.none { it.first.isAttachedToWindow } && frame?.isAttachedToWindow != true

                private fun free(batch: List<Point>): Boolean {
                    val view = panel
                    view?.getLocationOnScreen(location)
                    val blocked = view == null || batch.any {
                        it.x in location[0] until location[0] + view.width &&
                        it.y in location[1] until location[1] + view.height
                    }
                    if (blocked) ClickEngine.stop(ClickEngine.Reason.BLOCKED)
                    return !blocked
                }

                override fun tap(batch: List<Point>, ms: Long, done: (Boolean) -> Unit) =
                    free(batch) && dispatcher.tap(batch, ms, done)

                override fun series(batch: List<Point>, ms: Long, spacing: Long, done: (Boolean) -> Unit) =
                    free(batch) && dispatcher.series(batch, ms, spacing, done)
            })
        }
    }

    private fun notifyUser(message: String) {
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun closeEditor() {
        editor?.let { wm.removeViewImmediate(it) }
        editor = null
        panel?.visibility = View.VISIBLE
        render(ClickEngine.state.value)
    }

    private fun editZone() {
        if (ClickEngine.state.value.isActive) return notifyUser("Primero pulsa pausa")
        val id = profileId ?: return
        val profile = activeProfile(id) ?: return
        val area = runCatching { Zone.decode(profile.zone) }.getOrElse {
            notifyUser("Zona ilegible. Dibuja una nueva antes de guardar")
            Zone()
        }
        val centers = currentCenters()
        val view = ZoneEditor(context, area, centers, { zone, points ->
            if (profile.zone != zone.encode()) {
                frame?.takeIf { it.isAttachedToWindow }?.let { wm.removeViewImmediate(it) }
                frame = null
            }
            ProfileStore.save(withPositions(profile.copy(zone=zone.encode()),points,true))
            showFigure(null)
            targets.forEachIndexed { i, (v,p) ->
                p.x += points[i].x - centers[i].x
                p.y += points[i].y - centers[i].y
                wm.updateViewLayout(v,p)
            }
            closeEditor()
        }, ::closeEditor, targetSize)
        wm.addView(view, baseParams(-1,-1))
        editor = view
        timingBar?.visibility = View.GONE
        frame?.visibility = View.GONE
        panel?.visibility = View.GONE
        targets.forEach { it.first.visibility = View.INVISIBLE }
    }

    // ───────────────────────── Puntos ─────────────────────────

    private fun chooseSpeed() {
        if (ClickEngine.state.value.isActive) return
        val row = timingBar ?: return
        val id = profileId ?: return
        val profile = activeProfile(id) ?: return
        if (row.visibility == View.VISIBLE) {
            row.visibility = View.GONE
            return
        }
        row.removeAllViews()
        Profile.SPEEDS.forEach { speed ->
            val active = profile.intervalMs == speed
            row.addView(TextView(context).apply {
                text = Profile.speedName(speed)
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(if (active) ACCENT else Color.WHITE)
                setOnClickListener {
                    val latest = activeProfile(id) ?: return@setOnClickListener
                    if (ClickEngine.state.value.isActive) return@setOnClickListener
                    settings = latest.withSpeed(speed)
                    ProfileStore.save(settings)
                    row.visibility = View.GONE
                    notifyUser("Velocidad ${settings.speedSummary()}")
                }
            },dp(96),dp(48))
        }
        row.visibility = View.VISIBLE
    }

    private fun addPoint() {
        timingBar?.visibility = View.GONE
        if (targets.size >= maxPoints) {
            statusTxt?.text = "Máximo $maxPoints puntos"
            return
        }
        val m = context.resources.displayMetrics
        val p = if (profileId == QuickLayout.ID) {
            val occupied = currentCenters()
            val candidates = QuickLayout.create(m.widthPixels,m.heightPixels,10,Profile.NORMAL_MS).points
            candidates.maxBy { candidate ->
                occupied.minOf { kotlin.math.hypot((it.x-candidate.x).toDouble(),(it.y-candidate.y).toDouble()) }
            }
        } else Profile.defaultPoint(targets.size, m.widthPixels, m.heightPixels, 0)
        showFigure(null)
        addTarget(p.x, p.y)
        targets.last().first.post { savePositions() }
        render(ClickEngine.state.value)
    }

    private fun removePoint() {
        timingBar?.visibility = View.GONE
        if (targets.size <= 1) {
            statusTxt?.text = "Necesitas al menos 1 punto"
            return
        }
        showFigure(null)
        val (v, _) = targets.removeAt(targets.lastIndex)
        runCatching { wm.removeViewImmediate(v) }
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
                setColor(if (settings.ring) 0xCF0B1D30.toInt() else 0xFF155F72.toInt())
                setStroke(dp(2), ACCENT)
            }
        }
        val params = baseParams(size, size).apply {
            x = centerX - size / 2
            y = centerY - size / 2
        }
        view.setOnClickListener { chooseSpeed() }
        makeDraggable(view, view, params) {
            showFigure(null)
            view.postOnAnimation { view.post { if (view.isAttachedToWindow) savePositions() } }
        }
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

    private fun withPositions(profile: Profile, points: List<XY>, manual: Boolean) =
        profile.copy(manual=manual,points=points.mapIndexed { i,p ->
            pe.tikitiki.app.data.TapPoint(p.x,p.y,profile.points.getOrNull(i)?.intervalMs ?: profile.intervalMs)
        })

    private fun savePositions() {
        if (detached || figure != null || targets.isEmpty() || targets.any { it.first.width == 0 }) return
        val profile = activeProfile(profileId ?: return) ?: return
        val centers = currentCenters().map { XY(it.x,it.y) }
        ProfileStore.save(withPositions(profile,centers,true))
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
        val ACCENT = Color.parseColor("#67EADD")
        val STOP_RED = Color.parseColor("#E45767")
    }
}
