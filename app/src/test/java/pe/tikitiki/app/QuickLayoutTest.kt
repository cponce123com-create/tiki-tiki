package pe.tikitiki.app

import org.junit.Assert.*
import org.junit.Test
import pe.tikitiki.app.data.*
import pe.tikitiki.app.overlay.*

class QuickLayoutTest {
    private val p = QuickLayout.centered(1080,2400,6,100L,false,0)
    @Test fun central() {
        val r = Zone.decode(p.zone).area!!
        assertEquals(1080,r.a.x+r.b.x)
        assertEquals(2400,r.a.y+r.b.y)
        assertEquals("R",r.mode)
    }
    @Test fun allCounts() {
        for ((w,h) in listOf(693 to 1541,720 to 1280,1080 to 2400,1920 to 1080)) for (n in 1..10) {
            val item = QuickLayout.create(w,h,n,40L,false)
            val area = Zone.decode(item.zone).area!!
            assertEquals(w*2/100,area.a.x)
            assertEquals(w*67/100,area.b.x)
            assertEquals(h,area.a.y + area.b.y)
            assertEquals(n,item.points.distinct().size)
            assertTrue(item.points.all { Zone.decode(item.zone).allows(XY(it.x,it.y)) })
        }
    }
    @Test fun leftLivePreservesGuestColumnAcrossFigures() {
        for ((w,h,d) in listOf(Triple(694,1536,68),Triple(720,1280,76),Triple(1080,2400,114))) {
            val profile = QuickLayout.create(w,h,10,100L,false,d)
            val zone = Zone.decode(profile.zone)
            for (figure in Figure.entries) {
                val pts = checkNotNull(figure.positions(zone,10,d)) { "$figure $w" }
                assertTrue(zone.accepts(pts,d))
                assertTrue(pts.all { it.x+d/2 <= w*67/100 && it.x-d/2 >= w*2/100 })
            }
        }
    }

    @Test fun migrationPreservesEditsAndPerPointTiming() {
        val old = QuickLayout.centered(720,1280,10,100L,true,76)
        val moved = QuickLayout.alignDefault(old,2f)
        assertEquals("R14,422;482,858",moved.zone)
        assertEquals(old.points.map { it.intervalMs },moved.points.map { it.intervalMs })
        assertEquals(moved,QuickLayout.alignDefault(moved,2f))
        for (custom in listOf(old.copy(manual=true),old.copy(id="mine"),old.copy(points=old.points.reversed())))
            assertEquals(custom,QuickLayout.alignDefault(custom,2f))
    }

    @Test fun presets() {
        assertEquals(listOf(40L,100L,150L),QuickLayout.speeds)
        assertEquals(50L,p.tapDurationMs)
        assertEquals(10,QuickLayout.DEFAULT_COUNT)
    }
    @Test fun upgradeQuick() {
        assertEquals(p,QuickLayout.migrate(p.copy(tapDurationMs=20),1000,2))
    }
    @Test fun upgradeImported() {
        assertEquals(p.copy(id="restored"),QuickLayout.migrate(p.copy(id="restored",tapDurationMs=20),1000,2))
    }
    @Test fun preservesCustom() {
        val custom = p.copy(id="advanced",name="Otro",tapDurationMs=20)
        assertEquals(custom,QuickLayout.migrate(custom,1000))
    }
    @Test fun actualizaSoloLaCuadriculaAntigua() {
        assertEquals(10,QuickLayout.migrate(p,0).points.size)
        assertEquals(p,QuickLayout.migrate(p,0,2))
        val moved = p.copy(points=p.points.reversed())
        assertEquals(moved,QuickLayout.migrate(moved,0))
    }
    @Test fun perPoint() {
        val changed = QuickLayout.setInterval(p,1,150)
        assertFalse(changed.sameInterval)
        assertEquals(150L,changed.intervalFor(1))
        assertEquals(100L,changed.intervalFor(0))
        assertTrue(QuickLayout.setInterval(changed,1,100).sameInterval)
    }
    @Test fun pattern() {
        val q = QuickLayout.create(720,1280,6,100,true)
        assertEquals(listOf(100L,150L,40L,100L,150L,40L),q.points.map { it.intervalMs })
    }
    @Test(expected=IllegalArgumentException::class)
    fun invalidSpeed() { QuickLayout.setInterval(p,0,50L) }

    @Test fun duracionCompartidaConElMotor() {
        assertEquals(50L,p.copy(intervalMs=40).effectiveDuration())
        assertTrue(p.copy(intervalMs=40).timingSummary().contains("146 ms"))
        assertTrue(p.copy(intervalMs=100).timingSummary().contains("146 ms"))
        assertEquals(20L,p.copy(intervalMs=40,sequential=false).effectiveDuration())
        assertTrue(p.copy(intervalMs=150).timingSummary().contains("150 ms"))
    }
}
