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
    private val applyZone: (Zone, List<XY>) -> Unit, cancel: () -> Unit,
    private val diameter: Int = 1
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
    private var anchor: XY? = null
    private var drawing = false
    private var adjust = -1
    private val undo = ArrayDeque<Pair<Zone,List<XY>>>()
    private val redo = ArrayDeque<Pair<Zone,List<XY>>>()
    private fun snapshot() = zone to points.toList()
    private fun rememberEdit() {
        if (undo.size >= 25) undo.removeFirst()
        undo.addLast(snapshot())
        redo.clear()
    }
    private fun restore(from: ArrayDeque<Pair<Zone,List<XY>>>, to: ArrayDeque<Pair<Zone,List<XY>>>) {
        if (from.isEmpty()) return
        to.addLast(snapshot())
        val old = from.removeLast()
        zone = old.first
        points.clear()
        points.addAll(old.second)
        select("M")
    }
    private fun select(value: String) {
        mode = value
        anchor = null
        stroke.clear()
        hint.text = when (mode) {
            "C" -> "Círculo · arrastra o toca centro y borde"
            "R" -> "Rectángulo · arrastra o toca dos esquinas"
            "X" -> "Excluir · arrastra o toca dos esquinas"
            "L" -> "Libre · dibuja el contorno"
            "A" -> "Ajustar · arrastra un extremo blanco"
            else -> "Mueve puntos o elige una forma"
        }
    }

    init {
        setWillNotDraw(false)
        setBackgroundColor(0x35000000)
        val menu = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xF2151725.toInt())
            setPadding(0,0,0,(24*unit).toInt())
            addView(hint)
        }
        addView(menu, LayoutParams(-1,-2,Gravity.BOTTOM))
        hint.setTextColor(Color.WHITE)
        hint.gravity = Gravity.CENTER
        hint.setPadding(0,8,0,8)
        select("M")
        var row = LinearLayout(context)
        fun line() {
            row = LinearLayout(context)
            menu.addView(row, -1, (44*unit).toInt())
        }
        fun tool(label: String, action: () -> Unit) {
            row.addView(Button(context).apply {
                text = label
                textSize = 12f
                setPadding(0,0,0,0)
                isAllCaps = false
                setTextColor(Color.WHITE)
                setBackgroundColor(if (label == "Guardar") 0xFF5942DC.toInt() else 0xFF292D40.toInt())
                setOnClickListener { action(); invalidate() }
            }, LinearLayout.LayoutParams(0,-1,1f).apply { setMargins(2,2,2,2) })
        }
        line()
        tool("Rectángulo") { select("R") }
        tool("Círculo") { select("C") }
        tool("Libre") { select("L") }
        tool("Excluir") { select("X") }
        line()
        tool("Mover") { select("M") }
        tool("Ajustar") {
            if (zone.area?.mode in listOf("R","C")) select("A")
            else hint.text = "Primero dibuja un rectángulo o círculo"
        }
        tool("Distribuir") { select("M"); distribute() }
        tool("Limpiar") { rememberEdit(); zone = Zone(); select("M") }
        line()
        tool("Deshacer") { restore(undo, redo) }
        tool("Rehacer") { restore(redo, undo) }
        tool("Salir", cancel)
        tool("Guardar") {
            if (anchor != null) hint.text = "Falta el segundo toque"
            else if (zone.accepts(points,diameter) && points.all { visible(it) }) applyZone(zone, points.toList())
            else hint.text = "Mueve los puntos rojos o pulsa Distribuir"
        }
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
                if (zone.fits(p,(diameter+1)/2)) candidates.add(p)
            }
        val selected = mutableListOf<XY>()
        repeat(points.size) {
            val best = candidates.maxByOrNull { p ->
                selected.minOfOrNull { it.distance(p) } ?: -p.distance(XY(width/2+origin[0],height/2+origin[1]))
            } ?: run { hint.text = "Amplía la zona para separar los puntos"; return }
            selected.add(best)
            candidates.removeAll { it.distance(best) < diameter+2 }
        }
        rememberEdit()
        points.clear()
        points.addAll(selected)
        mode = "M"
        hint.text = "Vista previa · ajusta los puntos y guarda"
    }

    private fun draft() = Shape(if (mode == "A") zone.area!!.mode else if (mode == "X") "R" else mode,
        if (mode == "L") stroke.toList() else listOf(stroke.first(),stroke.last()))

    // El destino se decide al bajar el dedo. La barra nunca roba un trazo iniciado arriba.
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) drawing = e.y < getChildAt(0).top
        if (!drawing) return super.dispatchTouchEvent(e)
        getLocationOnScreen(origin)
        val p = XY(e.x.roundToInt()+origin[0],e.y.roundToInt()+origin[1])
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                stroke.clear()
                when (mode) {
                    "M" -> {
                        moving = points.indices.minByOrNull { points[it].distance(p) }
                            ?.takeIf { points[it].distance(p) < 36*unit } ?: -1
                        if (moving >= 0) rememberEdit()
                    }
                    "A" -> zone.area?.let { shape ->
                        adjust = if (shape.a.distance(p) < shape.b.distance(p)) 0 else 1
                        stroke.addAll(shape.pts)
                    }
                    else -> {
                        stroke.add(anchor ?: p)
                        if (anchor != null) stroke.add(p)
                    }
                }
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (moving >= 0 && visible(p)) points[moving] = p
                if (stroke.isNotEmpty()) {
                    when {
                        adjust >= 0 -> stroke[adjust] = p
                        mode == "L" -> if (stroke.size < 512 && stroke.last().distance(p) >= 2*unit) stroke.add(p)
                        stroke.size == 1 -> stroke.add(p)
                        else -> stroke[1] = p
                    }
                    if (e.actionMasked == MotionEvent.ACTION_UP) {
                        val shape = draft()
                        if (shape.valid()) {
                            rememberEdit()
                            zone = if (mode == "X") zone.copy(holes = zone.holes + shape)
                                else zone.copy(area = shape)
                            select("M")
                            hint.text = "Zona lista · mueve los puntos o pulsa Distribuir"
                        } else if (mode in listOf("C","R","X")) {
                            anchor = stroke.first()
                            hint.text = if (mode == "C") "Toca el borde del círculo" else "Toca la esquina opuesta"
                        } else hint.text = "Traza una zona más grande"
                        stroke.clear()
                    }
                }
                if (e.actionMasked == MotionEvent.ACTION_UP) { moving = -1; adjust = -1 }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                moving = -1; adjust = -1; anchor = null; stroke.clear()
            }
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
            pen.color = if (zone.fits(p,(diameter+1)/2) && visible(p)) 0xFF5942DC.toInt() else Color.RED
            canvas.drawCircle(p.x.toFloat(),p.y.toFloat(),20*unit,pen)
            pen.color = Color.WHITE
            canvas.drawText((i+1).toString(),p.x.toFloat(),p.y+6*unit,pen)
        }
        pen.color = Color.WHITE
        anchor?.let { canvas.drawCircle(it.x.toFloat(),it.y.toFloat(),7*unit,pen) }
        if (mode == "A") (if (stroke.isEmpty()) zone.area?.pts.orEmpty() else stroke).forEach {
            canvas.drawCircle(it.x.toFloat(),it.y.toFloat(),8*unit,pen)
        }
        canvas.restore()
    }
}
