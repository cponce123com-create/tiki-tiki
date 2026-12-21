package pe.tikitiki.app.data

import pe.tikitiki.app.overlay.Shape
import pe.tikitiki.app.overlay.XY
import kotlin.math.ceil
import kotlin.math.sqrt

object QuickLayout {
    const val ID = "quick-center"
    const val DEFAULT_COUNT = 10
    val speeds = listOf(40L,100L,150L)
    fun create(w: Int, h: Int, count: Int, speed: Long, varied: Boolean, diameter: Int = 1): Profile {
        require(w >= 100 && h >= 100 && count in 1..Profile.MAX_POINTS && speed in speeds)
        val box = Shape("R", listOf(XY(w*12/100,h*33/100),XY(w-w*12/100,h-h*33/100)))
        // El diámetro cero reproduce las posiciones antiguas solo para la migración.
        val layout = pe.tikitiki.app.overlay.Figure.GRID.positions(
            pe.tikitiki.app.overlay.Zone(box),count,diameter)
        val cols = ceil(sqrt(count.toDouble())).toInt()
        val rows = (count+cols-1)/cols
        val points = List(count) { i ->
            val row = i/cols
            val n = minOf(cols, count-row*cols)
            val x = box.a.x + (box.b.x-box.a.x)*(2*(i%cols)+1)/(2*n)
            val y = box.a.y + (box.b.y-box.a.y)*(2*row+1)/(2*rows)
            TapPoint(layout?.get(i)?.x ?: x,layout?.get(i)?.y ?: y, if (varied) speeds[(speeds.indexOf(speed)+i)%speeds.size] else speed)
        }
        return Profile(id=ID,name="Zona central",points=points,zone=box.encode(),intervalMs=speed,
            sameInterval=!varied,tapDurationMs=50L,startDelaySec=1,
            screenWidth=w,screenHeight=h,compact=true,opacity=90,markerSize=38)
    }

    fun migrate(p: Profile, legacyPause: Int, defaults: Int = 0): Profile {
        val oldQuick = p.id == ID || (p.name == "Zona central" && p.markerSize == 38 &&
            p.opacity == 90 && p.startDelaySec == 1 && p.zone.startsWith("R") && p.intervalMs in speeds)
        val updated = if (oldQuick && legacyPause == 1000 && p.tapDurationMs == 20L)
            p.copy(tapDurationMs = 50L) else p
        if (defaults >= 2 || p.id != ID || p.points.size != 6 || p.intervalMs !in speeds) return updated
        val box = runCatching { pe.tikitiki.app.overlay.Zone.decode(p.zone).area }.getOrNull() ?: return updated
        val width = box.a.x + box.b.x
        val height = box.a.y + box.b.y
        if (width !in 100..32768 || height !in 100..32768) return updated
        val old = create(width,height,6,p.intervalMs,!p.sameInterval,0)
        if (old.zone != p.zone || old.points != p.points) return updated
        return updated.copy(points = create(width,height,DEFAULT_COUNT,p.intervalMs,!p.sameInterval).points)
    }

    fun setInterval(profile: Profile, index: Int, speed: Long): Profile {
        require(index in profile.points.indices && speed in speeds)
        val points = profile.points.mapIndexed { i,p ->
            p.copy(intervalMs=if (i==index) speed else profile.intervalFor(i))
        }
        val common = points.all { it.intervalMs == points.first().intervalMs }
        return profile.copy(points=points,sameInterval=common,
            intervalMs=if (common) points.first().intervalMs else profile.intervalMs)
    }
}
