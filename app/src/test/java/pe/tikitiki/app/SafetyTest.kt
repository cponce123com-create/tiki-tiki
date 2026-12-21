package pe.tikitiki.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Point
import android.view.accessibility.AccessibilityEvent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import pe.tikitiki.app.accessibility.ClickAccessibilityService

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SafetyTest {
    @Test fun disconnectsByDefaultAndRemembersChoice() {
        val context = RuntimeEnvironment.getApplication()
        assertTrue(ClickAccessibilityService.autoOff(context))
        ClickAccessibilityService.setAutoOff(context,false)
        assertFalse(ClickAccessibilityService.autoOff(context))
        ClickAccessibilityService.setAutoOff(context,true)
        assertTrue(ClickAccessibilityService.autoOff(context))
    }

    @Test fun noKeyFilteringOrWindowReading() {
        val context = RuntimeEnvironment.getApplication()
        val ns = "http://schemas.android.com/apk/res/android"
        context.resources.getXml(R.xml.accessibility_service_config).use { xml ->
            while (xml.eventType != org.xmlpull.v1.XmlPullParser.START_TAG &&
                xml.eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) xml.next()
            assertEquals("accessibility-service",xml.name)
            assertFalse(xml.getAttributeBooleanValue(ns,"canRequestFilterKeyEvents",false))
            assertFalse(xml.getAttributeBooleanValue(ns,"canRetrieveWindowContent",true))
            assertTrue(xml.getAttributeBooleanValue(ns,"canPerformGestures",false))
            val flags = xml.getAttributeIntValue(ns,"accessibilityFlags",0)
            assertEquals(0,flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS)
            assertEquals(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                xml.getAttributeIntValue(ns,"accessibilityEventTypes",0))
        }
    }

    @Test fun disconnectedServiceCannotDispatch() {
        val controller = Robolectric.buildService(ClickAccessibilityService::class.java).create()
        val service = controller.get()
        try {
            val points = listOf(Point(240,360))
            assertFalse(service.tap(points,50L) { fail() })
            assertFalse(service.localTap(points,50L) { fail() })
            assertFalse(service.openPanel("unknown","example.test"))
        } finally {
            controller.destroy()
        }
    }
}
