package pe.tikitiki.app.data

import pe.tikitiki.app.overlay.Shape
import pe.tikitiki.app.overlay.XY
import kotlin.math.ceil
import kotlin.math.sqrt

object QuickLayout {
    const val ID = "quick-center"
    val speeds = listOf(40L,100L,150L)
    fun create(w: Int, h: Int, count: Int, speed: Long, varied: Boolean): Profile {
        require(w >= 100 && h >= 100 && count in 1..Profile.MAX_POINTS && speed in speeds)
        val box = Shape("R", listOf(XY(w*12/100,h*33/100),XY(w-w*12/100,h-h*33/100)))
        val cols = ceil(sqrt(count.toDouble())).toInt()
        val rows = (count+cols-1)/cols
        val points = List(count) { i ->
            val row = i/cols
            val n = minOf(cols, count-row*cols)
            val x = box.a.x + (box.b.x-box.a.x)*(2*(i%cols)+1)/(2*n)
            val y = box.a.y + (box.b.y-box.a.y)*(2*row+1)/(2*rows)
            TapPoint(x,y, if (varied) speeds[(speeds.indexOf(speed)+i)%speeds.size] else speed)
        }
        return Profile(id=ID,name="Zona central",points=points,zone=box.encode(),intervalMs=speed,
            sameInterval=!varied,tapDurationMs=20L,pauseEvery=1000,startDelaySec=1,
            compact=true,opacity=90,markerSize=38)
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
