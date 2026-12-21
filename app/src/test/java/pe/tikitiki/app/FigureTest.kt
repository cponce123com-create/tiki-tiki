package pe.tikitiki.app

import org.junit.Assert.*
import org.junit.Test
import pe.tikitiki.app.overlay.*

class FigureTest {
    private val zone = Zone.decode("R86,422;634,858")
    @Test fun seisPuntosEnTodasLasFiguras() {
        val figures = Figure.entries.map { it.positions(zone,6,76)!! }
        assertEquals(5,figures.distinct().size)
        figures.forEach { pts ->
            assertEquals(6,pts.size)
            pts.forEachIndexed { i,p ->
                assertTrue(zone.allows(p))
                assertTrue(pts.take(i).all { it.distance(p) >= 78 })
            }
        }
    }
    @Test fun excluyeCentroProhibido() {
        val z = Zone.decode("R86,422;634,858|R300,420;400,520")
        assertNull(Figure.TRIANGLE.positions(z,6,76))
    }
    @Test fun sinEspacio() {
        Figure.entries.forEach { assertNull(it.positions(Zone.decode("R0,0;90,90"),6,76)) }
    }
    @Test fun rectanguloInvertido() {
        val z = Zone.decode("R634,858;86,422")
        Figure.entries.forEach { assertEquals(it.positions(zone,6,76),it.positions(z,6,76)) }
    }
    @Test fun minimoDeVertices() {
        assertNull(Figure.DIAMOND.positions(zone,3,76))
        assertNull(Figure.TRIANGLE.positions(zone,2,76))
    }

    @Test fun circuloEnAlturaImpar() {
        val z = Zone.decode("R86,422;634,859")
        val pts = Figure.CIRCLE.positions(z,10,76)!!
        assertTrue(pts.all { it.y in 462..819 })
    }
    @Test fun barridoDeResoluciones() {
        for (w in 300..720 step 21) for (h in 301..721 step 21) {
            val z = Zone.decode("R0,0;$w,$h")
            for (figure in Figure.entries) for (n in figure.minimum..10) {
                val pts = figure.positions(z,n,38) ?: continue
                assertEquals(n,pts.distinct().size)
                assertTrue(pts.all { it.x in 19..w-19 && it.y in 19..h-19 })
                pts.forEachIndexed { i,p -> assertTrue(pts.take(i).all { it.distance(p)>=40 }) }
            }
        }
    }
    @Test fun cuadriculaApaisada() {
        val z = Zone.decode("R0,0;1000,100")
        assertEquals(1,Figure.GRID.positions(z,10,60)!!.map { it.y }.distinct().size)
    }
    @Test fun evitaInvadirExclusiones() {
        val z = Zone.decode("R0,0;300,300|R100,100;200,200")
        assertFalse(z.fits(XY(95,150),10))
        assertFalse(z.accepts(listOf(XY(50,50),XY(60,60)),20))
        assertTrue(z.fits(XY(80,150),10))
    }
    @Test fun adaptaCoordenadasYZona() {
        val profile = pe.tikitiki.app.data.Profile(screenWidth=101,screenHeight=101,
            points=listOf(pe.tikitiki.app.data.TapPoint(25,75)),zone="R0,0;100,100|R10,10;20,20")
        val next = profile.onScreen(201,301)
        assertEquals(50,next.points.first().x)
        assertEquals(225,next.points.first().y)
        assertEquals("R0,0;200,300|R20,30;40,60",next.zone)
        assertEquals(profile,next.onScreen(101,101))
    }
}
