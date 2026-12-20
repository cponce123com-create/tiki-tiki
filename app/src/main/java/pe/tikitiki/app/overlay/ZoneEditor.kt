package pe.tikitiki.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.view.*
import android.widget.*
import kotlin.math.*

@SuppressLint("ClickableViewAccessibility", "SetTextI18n")
class ZoneEditor(
    context: Context, initial: Zone, centers: List<Point>,
    private val applyZone: (Zone, List<XY>) -> Unit, cancel: () -> Unit
) : FrameLayout(context) {
    private var zone = initial
    private val points = centers.map { XY(it.x, it.y) }.toMutableList()
    private var mode = "M"
    private val stroke = mutableListOf<XY>()
    private var moving = -1
    private val unit = resources.displayMetrics.density
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val origin = IntArray(2)
    private val hint = TextView(context)
    private val tools = LinearLayout(context)

    init {
        setWillNotDraw(false)
        setBackgroundColor(0x35000000)
        val menu = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xEE151725.toInt())
            setPadding(0,0,0,(24*unit).toInt())
            addView(hint)
            addView(HorizontalScrollView(context).apply { addView(tools) })
        }
        addView(menu, LayoutParams(-1,-2,Gravity.BOTTOM))
        hint.setTextColor(Color.WHITE)
        hint.gravity = Gravity.CENTER
        hint.text = "Arrastra puntos o elige una forma · desliza el menú"
        fun tool(label: String, action: () -> Unit) {
            tools.addView(Button(context).apply {
                text = label
                isAllCaps = false
                setOnClickListener { action(); invalidate() }
            })
        }
        tool("Guardar") {
            if (points.all { zone.allows(it) && visible(it) }) applyZone(zone, points.toList())
            else hint.text = "Mueve los puntos rojos o pulsa Distribuir"
        }
        tool("Salir", cancel)
        tool("Rectángulo") { mode = "R"; hint.text = "Arrastra entre dos esquinas" }
        tool("Círculo") { mode = "C"; hint.text = "Arrastra del centro al borde" }
        tool("Libre") { mode = "L"; hint.text = "Dibuja el contorno y suelta" }
        tool("Excluir") { mode = "X"; hint.text = "Dibuja un rectángulo prohibido" }
        tool("Mover") { mode = "M"; hint.text = "Arrastra los puntos numerados" }
        tool("Distribuir") { distribute() }
        tool("Quitar exclusión") { zone = zone.copy(holes = zone.holes.dropLast(1)) }
        tool("Limpiar") { zone = Zone(); mode = "M"; hint.text = "Sin restricciones de área" }
    }

    private fun visible(p: XY) = p.x-origin[0] in 0 until width &&
        p.y-origin[1] in 0 until getChildAt(0).top

    // Reparto determinista a petición del usuario, nunca durante la ejecución.
    private fun distribute() {
        val step = (26*unit).toInt().coerceAtLeast(1)
        val candidates = mutableListOf<XY>()
        for (y in step until getChildAt(0).top step step)
            for (x in step until width step step) {
                val p = XY(x+origin[0], y+origin[1])
                if (zone.allows(p)) candidates.add(p)
            }
        val selected = mutableListOf<XY>()
        repeat(points.size) {
            val best = candidates.maxByOrNull { p ->
                selected.minOfOrNull { it.distance(p) } ?: -p.distance(XY(width/2+origin[0],height/2+origin[1]))
            } ?: run { hint.text = "Amplía la zona para separar los puntos"; return }
            selected.add(best)
            candidates.removeAll { it.distance(best) < step*2 }
        }
        points.clear()
        points.addAll(selected)
        mode = "M"
        hint.text = "Vista previa · ajusta los puntos y guarda"
    }

    private fun draft() = Shape(if (mode == "X") "R" else mode,
        if (mode == "L") stroke.toList() else listOf(stroke.first(),stroke.last()))

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val p = XY(e.rawX.roundToInt(),e.rawY.roundToInt())
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stroke.clear()
                if (mode == "M") moving = points.indices.minByOrNull { points[it].distance(p) }
                    ?.takeIf { points[it].distance(p) < 36*unit } ?: -1
                else stroke.add(p)
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (moving >= 0) points[moving] = p
                if (stroke.isNotEmpty()) {
                    if (mode != "L" && stroke.size == 2) stroke.removeAt(1)
                    if (stroke.size < 512 && (mode != "L" || stroke.last().distance(p) >= 3*unit)) stroke.add(p)
                    if (e.actionMasked == MotionEvent.ACTION_UP) {
                        val shape = draft()
                        if (shape.valid()) {
                            zone = if (mode == "X") zone.copy(holes = zone.holes + shape)
                                else zone.copy(area = shape)
                            mode = "M"
                            hint.text = "Arrastra puntos · desliza el menú para Distribuir"
                        } else hint.text = "Traza una zona más grande"
                        stroke.clear()
                    }
                }
                if (e.actionMasked == MotionEvent.ACTION_UP) moving = -1
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> { moving = -1; stroke.clear() }
        }
        invalidate()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        getLocationOnScreen(origin)
        canvas.save()
        canvas.translate(-origin[0].toFloat(), -origin[1].toFloat())
        fun drawShape(s: Shape, color: Int) {
            val path = Path()
            val a = s.a
            val b = s.b
            when (s.mode) {
                "C" -> path.addCircle(a.x.toFloat(),a.y.toFloat(),a.distance(b).toFloat(),Path.Direction.CW)
                "R" -> path.addRect(min(a.x,b.x).toFloat(),min(a.y,b.y).toFloat(),
                    max(a.x,b.x).toFloat(),max(a.y,b.y).toFloat(),Path.Direction.CW)
                else -> {
                    path.fillType = Path.FillType.EVEN_ODD
                    path.moveTo(a.x.toFloat(),a.y.toFloat())
                    s.pts.forEach { path.lineTo(it.x.toFloat(),it.y.toFloat()) }
                    path.close()
                }
            }
            pen.color = color
            pen.style = Paint.Style.FILL
            pen.alpha = 55
            canvas.drawPath(path,pen)
            pen.alpha = 255
            pen.style = Paint.Style.STROKE
            pen.strokeWidth = 2*unit
            canvas.drawPath(path,pen)
        }
        zone.area?.let { drawShape(it, Color.CYAN) }
        zone.holes.forEach { drawShape(it, Color.RED) }
        if (stroke.isNotEmpty()) drawShape(draft(), if (mode == "X") Color.RED else Color.CYAN)
        pen.style = Paint.Style.FILL
        pen.textAlign = Paint.Align.CENTER
        pen.textSize = 16*unit
        points.forEachIndexed { i,p ->
            pen.color = if (zone.allows(p) && visible(p)) 0xFF5942DC.toInt() else Color.RED
            canvas.drawCircle(p.x.toFloat(),p.y.toFloat(),20*unit,pen)
            pen.color = Color.WHITE
            canvas.drawText((i+1).toString(),p.x.toFloat(),p.y+6*unit,pen)
        }
        canvas.restore()
    }
}
