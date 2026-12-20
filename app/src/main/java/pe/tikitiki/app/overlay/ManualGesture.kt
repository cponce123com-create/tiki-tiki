package pe.tikitiki.app.overlay

import android.annotation.SuppressLint
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.*
import android.widget.*
import kotlin.math.*

enum class MotionKind(val label: String) {
    HOLD("Mantener"), VERTICAL("Vertical"), HORIZONTAL("Horizontal"), DRAG("Arrastrar")
}

data class Route(val kind: MotionKind, val a: XY, val b: XY, val ms: Long) {
    val end get() = when (kind) {
        MotionKind.HOLD -> a
        MotionKind.VERTICAL -> XY(a.x,b.y)
        MotionKind.HORIZONTAL -> XY(b.x,a.y)
        MotionKind.DRAG -> b
    }

    fun at(t: Float): XY {
        val p = end
        val f = t.coerceIn(0f,1f)
        return XY(a.x + ((p.x-a.x)*f).roundToInt(), a.y + ((p.y-a.y)*f).roundToInt())
    }

    fun allowed(zone: Zone, w: Int, h: Int): Boolean {
        if (ms !in 200L..3000L || w <= 0 || h <= 0) return false
        val p = end
        if (listOf(a,p).any { it.x !in 0 until w || it.y !in 0 until h }) return false
        if (kind != MotionKind.HOLD && a.distance(p) < 12) return false
        val steps = max(abs(p.x-a.x),abs(p.y-a.y)).coerceAtLeast(1)
        return (0..steps).all { zone.allows(at(it.toFloat()/steps)) }
    }

    fun scaled(w: Int,h: Int,newW: Int,newH: Int): Route {
        require(minOf(w,h,newW,newH) > 1)
        fun scale(p: XY) = XY((p.x.toDouble()*(newW-1)/(w-1)).roundToInt(),
            (p.y.toDouble()*(newH-1)/(h-1)).roundToInt())
        return copy(a = scale(a), b = scale(b))
    }
}

@SuppressLint("SetTextI18n","ClickableViewAccessibility")
class ManualGesture(context: Context, private val zone: Zone,
    private val execute: (Route) -> Unit, private val exit: () -> Unit) : LinearLayout(context) {
    private var kind = MotionKind.VERTICAL
    private var ms = 800L
    private var route: Route? = null
    private val hint = TextView(context)
    private val density = resources.displayMetrics.density
    private var simulation: ValueAnimator? = null
    private var progress = 0f
    private var confirmed = false
    private val surface = object : View(context) {
        val pen = Paint(Paint.ANTI_ALIAS_FLAG)
        val loc = IntArray(2)
        override fun onSizeChanged(w: Int,h: Int,ow: Int,oh: Int) {
            if (minOf(w,h,ow,oh)>1) {
                route = route?.scaled(ow,oh,w,h)
                resetPreview()
            }
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val p = XY(e.x.roundToInt().coerceIn(0,width-1),e.y.roundToInt().coerceIn(0,height-1))
            when(e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    resetPreview()
                    route = Route(kind,p,p,ms)
                }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> route = route?.copy(b=p)
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                    route = null
                    resetPreview()
                }
            }
            invalidate()
            return true
        }
        override fun onDraw(c: Canvas) {
            val r = route ?: return
            pen.strokeWidth = 3*density
            pen.color = Color.CYAN
            c.drawLine(r.a.x.toFloat(),r.a.y.toFloat(),r.end.x.toFloat(),r.end.y.toFloat(),pen)
            pen.textSize = 16*density
            listOf(r.a,r.end).distinct().forEachIndexed { i,p ->
                c.drawCircle(p.x.toFloat(),p.y.toFloat(),6*density,pen)
                c.drawText(if (i==0) "A" else "B", p.x+8*density,p.y.toFloat(),pen)
            }
            val cursor = r.at(progress)
            pen.color = Color.WHITE
            c.drawCircle(cursor.x.toFloat(),cursor.y.toFloat(),(8+progress*5)*density,pen)
        }
    }
    private val runButton = Button(context)

    private fun resetPreview() {
        simulation?.cancel()
        simulation = null
        confirmed = false
        runButton.text = "Ejecutar"
        progress = 0f
        hint.text = "${kind.label} · $ms ms · " + if (kind == MotionKind.HOLD) "toca el inicio" else "traza de A a B"
        surface.invalidate()
    }

    private fun submit() {
        val r = route ?: return
        val loc = IntArray(2)
        surface.getLocationOnScreen(loc)
        fun absolute(p: XY) = XY(p.x+loc[0],p.y+loc[1])
        val real = r.copy(a=absolute(r.a),b=absolute(r.b))
        if (!real.allowed(zone,loc[0]+surface.width,loc[1]+surface.height)) {
            hint.text = "Revisa la distancia y los límites del perfil"
            return
        }
        if (!confirmed) {
            simulation?.cancel()
            confirmed = true
            runButton.text = "Confirmar"
            hint.text = "Se enviará un único gesto · volumen − cancela antes del envío"
        } else {
            runButton.isEnabled = false
            execute(real)
        }
    }

    init {
        orientation = VERTICAL
        surface.setBackgroundColor(0x44000000)
        addView(surface,LayoutParams(-1,0,1f))
        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF161929.toInt())
            setPadding(0,0,0,(30*density).toInt())
        }
        addView(controls,LayoutParams(-1,-2))
        hint.gravity = Gravity.CENTER
        hint.setTextColor(Color.WHITE)
        hint.maxLines = 2
        controls.addView(hint,-1,(44*density).toInt())
        fun row() = LinearLayout(context).also { controls.addView(it,-1,(48*density).toInt()) }
        fun button(parent: LinearLayout, label: String, v: Button = Button(context), action: () -> Unit) {
            v.text = label
            v.isAllCaps = false
            v.textSize = 12f
            v.setPadding(0,0,0,0)
            v.setOnClickListener { action() }
            parent.addView(v,LayoutParams(0,-1,1f))
        }
        val modes = row()
        MotionKind.entries.forEach { k ->
            button(modes,k.label) {
                kind = k
                route = null
                resetPreview()
            }
        }
        val actions = row()
        button(actions,"Tiempo") {
            ms = when(ms) { 800L -> 1200L; 1200L -> 2000L; else -> 800L }
            route = route?.copy(ms=ms)
            resetPreview()
        }
        button(actions,"Simular") {
            val r = route ?: return@button
            resetPreview()
            val hold = if (kind == MotionKind.DRAG) 600L else 0L
            simulation = ValueAnimator.ofFloat(0f,1f).apply {
                duration = r.ms + hold
                interpolator = android.view.animation.LinearInterpolator()
                addUpdateListener {
                    progress = ((it.currentPlayTime-hold).toFloat()/r.ms).coerceIn(0f,1f)
                    surface.invalidate()
                }
                start()
            }
        }
        button(actions,"Ejecutar",runButton) { submit() }
        button(actions,"Salir") { exit() }
        resetPreview()
    }

    override fun onDetachedFromWindow() {
        simulation?.cancel()
        super.onDetachedFromWindow()
    }
}
