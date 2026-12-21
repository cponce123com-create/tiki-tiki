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
}
