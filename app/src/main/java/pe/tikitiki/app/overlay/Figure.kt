package pe.tikitiki.app.overlay

import kotlin.math.*

enum class Figure(val symbol: String, val label: String, val minimum: Int) {
    GRID("▦","Cuadrícula",1), TRIANGLE("△","Triángulo",3), DIAMOND("◇","Rombo",4),
    CIRCLE("○","Círculo",3), TRAPEZOID("⏢","Trapecio",4);

    fun positions(zone: Zone, count: Int, diameter: Int): List<XY>? {
        val rect = zone.area ?: return null
        if (rect.mode != "R" || count !in minimum..10 || diameter < 1) return null
        val left = min(rect.a.x,rect.b.x)
        val top = min(rect.a.y,rect.b.y)
        val width = abs(rect.a.x-rect.b.x)
        val height = abs(rect.a.y-rect.b.y)
        val pad = (diameter+1)/2 + 2
        if (min(width,height) <= 2*pad) return null
        val w = width-2*pad
        val h = height-2*pad
        fun point(x:Double,y:Double) = XY(left+pad+(x*w).roundToInt(),top+pad+(y*h).roundToInt())
        val result = when (this) {
            GRID -> (1..count).map { rows -> grid(rect,count,rows) }
                .filter { pts -> zone.accepts(pts,diameter) && pts.all {
                    it.x in left+pad..left+width-pad && it.y in top+pad..top+height-pad
                } }
                .maxByOrNull { pts ->
                    pts.indices.drop(1).minOfOrNull { i ->
                        (0 until i).minOf { pts[it].distance(pts[i]) }
                    } ?: 0.0
                } ?: return null
            CIRCLE -> List(count) { i ->
                val angle = 2*PI*i/count
                val radius = min(w,h)/2.0
                XY((left+width/2.0+radius*sin(angle)).roundToInt(),
                    (top+height/2.0-radius*cos(angle)).roundToInt())
            }
            else -> {
                val vertices = when (this) {
                    TRIANGLE -> listOf(point(.5,0.0),point(1.0,1.0),point(0.0,1.0))
                    DIAMOND -> listOf(point(.5,0.0),point(1.0,.5),point(.5,1.0),point(0.0,.5))
                    else -> listOf(point(.22,0.0),point(.78,0.0),point(1.0,1.0),point(0.0,1.0))
                }
                val segments = IntArray(vertices.size) { 1 }
                fun next(i:Int) = vertices[(i+1)%vertices.size]
                repeat(count-vertices.size) {
                    val i = vertices.indices.maxBy { vertices[it].distance(next(it))/segments[it] }
                    segments[i]++
                }
                vertices.flatMapIndexed { i,a ->
                    val b = next(i)
                    List(segments[i]) { j ->
                        XY((a.x+(b.x-a.x)*j.toDouble()/segments[i]).roundToInt(),
                            (a.y+(b.y-a.y)*j.toDouble()/segments[i]).roundToInt())
                    }
                }
            }
        }
        return result.takeIf { zone.accepts(it,diameter) }
    }

    companion object {
        fun grid(rect: Shape, count: Int, rows: Int): List<XY> {
            val width = abs(rect.a.x-rect.b.x)
            val height = abs(rect.a.y-rect.b.y)
            return (0 until rows).flatMap { row ->
                val n = count/rows + if (row < count%rows) 1 else 0
                List(n) { col -> XY(min(rect.a.x,rect.b.x)+width*(2*col+1)/(2*n),
                    min(rect.a.y,rect.b.y)+height*(2*row+1)/(2*rows)) }
            }
        }
    }
}
