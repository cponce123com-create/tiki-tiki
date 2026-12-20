package pe.tikitiki.app

import org.junit.Assert.*
import org.junit.Test
import pe.tikitiki.app.overlay.*

class RouteTest {
    private val r = Route(MotionKind.DRAG,XY(10,20),XY(90,80),800)
    @Test fun vertical() { assertEquals(XY(10,80),r.copy(kind=MotionKind.VERTICAL).end) }
    @Test fun horizontal() { assertEquals(XY(90,20),r.copy(kind=MotionKind.HORIZONTAL).end) }
    @Test fun hold() { assertEquals(r.a,r.copy(kind=MotionKind.HOLD).end) }
    @Test fun preview() { assertEquals(XY(50,50),r.at(0.5f)) }
    @Test fun exclusion() { assertFalse(r.allowed(Zone.decode("|R40,40;60,60"),100,100)) }
    @Test fun allowed() { assertTrue(r.allowed(Zone.decode("R0,0;99,99"),100,100)) }
    @Test fun offscreen() { assertFalse(r.allowed(Zone(),90,100)) }
    @Test fun resize() { assertEquals(XY(180,240),r.scaled(101,101,201,301).end) }
    @Test fun zeroLength() { assertFalse(r.copy(b=r.a).allowed(Zone(),100,100)) }
    @Test fun duration() { assertFalse(r.copy(ms=0).allowed(Zone(),100,100)) }
}
