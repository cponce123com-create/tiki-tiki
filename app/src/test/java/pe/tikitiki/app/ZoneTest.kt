package pe.tikitiki.app

import org.junit.Test
import org.junit.Assert.*
import pe.tikitiki.app.overlay.*

class ZoneTest {
    @Test fun sinZonaConservaPerfiles() {
        assertTrue(Zone.decode("").allows(XY(300,500)))
    }

    @Test fun rectanguloInvertidoConExclusion() {
        val z = Zone.decode("R100,100;0,0|R20,20;40,40")
        assertFalse(z.allows(XY(20,30)))
        assertTrue(z.allows(XY(10,30)))
        assertFalse(z.allows(XY(101,30)))
        assertEquals(z, Zone.decode(z.encode()))
    }

    @Test fun circulo() {
        val z = Zone.decode("C50,50;60,50")
        assertTrue(z.allows(XY(50,60)))
        assertFalse(z.allows(XY(60,60)))
    }

    @Test fun libreConcavo() {
        val z = Zone.decode("L0,0;90,0;90,20;20,20;20,90;0,90")
        assertTrue(z.allows(XY(10,50)))
        assertFalse(z.allows(XY(50,50)))
    }

    @Test fun exclusionesSinArea() {
        val z = Zone.decode("|R0,0;10,10|R20,20;30,30")
        assertFalse(z.allows(XY(5,5)))
        assertFalse(z.allows(XY(25,25)))
        assertTrue(z.allows(XY(15,15)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rechazaDatosInvalidos() { Zone.decode("R0,0;0,0") }
}
