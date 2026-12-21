package pe.tikitiki.app

import android.graphics.Point
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import pe.tikitiki.app.overlay.*
import pe.tikitiki.app.data.Profile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "mdpi")
class ZoneEditorViewTest {
    private lateinit var editor: ZoneEditor
    private var saved: Zone? = null
    private var positions = emptyList<XY>()

    @Before fun setup() {
        editor = ZoneEditor(RuntimeEnvironment.getApplication(), Zone(), listOf(Point(150,150)),
            { z, pts -> saved = z; positions = pts }, {})
        editor.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
        editor.layout(0,0,480,900)
    }
    private fun tool(name: String) {
        fun find(v: View): Button? {
            if (v is Button && v.text.toString() == name) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) {
                find(v.getChildAt(i))?.let { return it }
            }
            return null
        }
        checkNotNull(find(editor)).performClick()
    }
    private fun event(action: Int,x: Int,y: Int) {
        val ev = MotionEvent.obtain(0,10,action,x.toFloat(),y.toFloat(),0)
        assertTrue(editor.dispatchTouchEvent(ev))
        ev.recycle()
    }
    private fun tap(x: Int,y: Int) { event(0,x,y); event(1,x,y) }
    private fun drag(x: Int,y: Int,a: Int,b: Int) {
        event(0,x,y); event(2,a,b); event(1,a,b)
    }

    @Test fun rectanguloArrastradoSobrePunto() {
        tool("Rectángulo"); drag(150,150,300,350); tool("Guardar")
        assertNull(saved)
        tool("Rectángulo"); drag(130,130,300,350); tool("Guardar")
        assertEquals("R130,130;300,350",saved?.encode())
    }
    @Test fun rectanguloDosToques() {
        tool("Rectángulo"); tap(300,300); tap(50,50); tool("Guardar")
        assertEquals("R300,300;50,50",saved?.encode())
    }
    @Test fun circuloDosToques() {
        tool("Círculo"); tap(150,150); tap(250,150); tool("Guardar")
        assertEquals("C150,150;250,150",saved?.encode())
    }
    @Test fun circuloArrastreYEdicion() {
        tool("Círculo"); drag(150,150,200,150); tool("Ajustar")
        drag(200,150,260,150); tool("Guardar")
        assertEquals("C150,150;260,150",saved?.encode())
    }
    @Test fun cancelacionNoInventaZona() {
        tool("Rectángulo"); event(0,10,10); event(2,300,300); event(3,300,300)
        tool("Guardar"); assertEquals(Zone(),saved)
    }
    @Test fun exclusionYDeshacer() {
        tool("Excluir"); drag(100,100,200,200); tool("Guardar"); assertNull(saved)
        tool("Deshacer"); tool("Guardar"); assertEquals(Zone(),saved)
    }
    @Test fun muevePuntoYRehace() {
        drag(150,150,180,200); tool("Deshacer"); tool("Rehacer"); tool("Guardar")
        assertEquals(XY(180,200),positions.single())
    }
    @Test fun perfilConservaOpciones() {
        val p = Profile(markerSize = 28, numbered = false, ring = false,
            compact = false, opacity = 30, zone = "C150,150;250,150")
        assertEquals(p,Profile.fromJson(p.toJson()))
    }
}
