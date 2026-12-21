package pe.tikitiki.app.overlay

import kotlin.math.*

data class XY(val x: Int, val y: Int) {
    fun distance(p: XY) = hypot((x - p.x).toDouble(), (y - p.y).toDouble())
}

data class Shape(val mode: String, val pts: List<XY>) {
    val a get() = pts.first()
    val b get() = pts.last()
    fun contains(p: XY): Boolean {
        if (mode == "C") return a.distance(p) <= a.distance(b)
        if (mode == "R") return p.x in min(a.x,b.x)..max(a.x,b.x) &&
            p.y in min(a.y,b.y)..max(a.y,b.y)
        var inside = false
        var prev = b
        for (v in pts) {
            if ((v.y > p.y) != (prev.y > p.y) &&
                p.x < (prev.x - v.x).toDouble() * (p.y - v.y) / (prev.y - v.y) + v.x)
                inside = !inside
            prev = v
        }
        return inside
    }

    fun valid() = when (mode) {
        "R" -> pts.size == 2 && abs(a.x-b.x) >= 8 && abs(a.y-b.y) >= 8
        "C" -> pts.size == 2 && a.distance(b) >= 8
        "L" -> pts.size in 3..512
        else -> false
    }

    fun encode() = mode + pts.joinToString(";") { "${it.x},${it.y}" }
}

data class Zone(val area: Shape? = null, val holes: List<Shape> = emptyList()) {
    fun allows(p: XY) = area?.contains(p) != false && holes.none { it.contains(p) }

    fun fits(p: XY, radius: Int): Boolean {
        if (!allows(p)) return false
        fun clearance(s: Shape): Double {
            if (s.mode == "C") return abs(s.a.distance(p) - s.a.distance(s.b))
            if (s.mode == "R") {
                val x = p.x.coerceIn(min(s.a.x,s.b.x),max(s.a.x,s.b.x))
                val y = p.y.coerceIn(min(s.a.y,s.b.y),max(s.a.y,s.b.y))
                if (x != p.x || y != p.y) return p.distance(XY(x,y))
                return minOf(abs(x-s.a.x),abs(x-s.b.x),abs(y-s.a.y),abs(y-s.b.y)).toDouble()
            }
            return s.pts.indices.minOf { i ->
                val a = s.pts[i]
                val b = s.pts[(i+1)%s.pts.size]
                val dx = (b.x-a.x).toDouble()
                val dy = (b.y-a.y).toDouble()
                val t = (((p.x-a.x)*dx+(p.y-a.y)*dy)/(dx*dx+dy*dy).coerceAtLeast(1.0)).coerceIn(0.0,1.0)
                hypot(p.x-a.x-t*dx,p.y-a.y-t*dy)
            }
        }
        return (area == null || clearance(area) >= radius) && holes.none { clearance(it) <= radius }
    }

    fun accepts(points: List<XY>, diameter: Int): Boolean =
        points.isNotEmpty() && points.indices.all { i ->
            fits(points[i],(diameter+1)/2) &&
                (0 until i).all { points[it].distance(points[i]) >= diameter+2 }
        }

    fun encode() = (listOf(area?.encode().orEmpty()) + holes.map { it.encode() }).joinToString("|")

    companion object {
        fun decode(raw: String): Zone {
            fun read(s: String): Shape {
                val points = s.drop(1).split(";").map {
                    val values = it.split(",")
                    XY(values[0].toInt(), values[1].toInt())
                }
                return Shape(s.take(1), points).also { require(it.valid()) }
            }
            val parts = raw.split("|")
            return Zone(parts.first().takeIf { it.isNotEmpty() }?.let { read(it) },
                parts.drop(1).map { read(it) })
        }
    }
}
