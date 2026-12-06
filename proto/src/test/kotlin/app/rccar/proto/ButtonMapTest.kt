package app.rccar.proto

import app.rccar.proto.ButtonMap.Companion.KEYCODE_BUTTON_B
import app.rccar.proto.ButtonMap.Companion.KEYCODE_BUTTON_R1
import app.rccar.proto.ButtonMap.Companion.KEYCODE_BUTTON_R2
import app.rccar.proto.ButtonMap.Companion.KEYCODE_BUTTON_START
import app.rccar.proto.ButtonMap.Companion.KEYCODE_BUTTON_Y
import app.rccar.proto.ButtonMap.Companion.KEYCODE_DPAD_LEFT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ButtonMapTest {
    @Test fun defaults() {
        val m = ButtonMap()
        assertEquals(ControllerAction.TOGGLE_SPEED, m.actionFor(KEYCODE_BUTTON_Y))
        assertEquals(ControllerAction.EMERGENCY_STOP, m.actionFor(KEYCODE_BUTTON_B))
        assertEquals(ControllerAction.OPEN_SETTINGS, m.actionFor(KEYCODE_BUTTON_START))
        assertEquals(ControllerAction.SNAPSHOT, m.actionFor(ButtonMap.KEYCODE_BUTTON_X))
        assertEquals(ControllerAction.ZOOM_IN, m.actionFor(KEYCODE_BUTTON_R1))
        assertNull(m.actionFor(ButtonMap.KEYCODE_BUTTON_THUMBL))
    }

    @Test fun assigningTakesTheButtonFromAnotherAction() {
        val m = ButtonMap()
        assertTrue(m.assign(ControllerAction.TOGGLE_SPEED, KEYCODE_BUTTON_B))
        assertEquals(ControllerAction.TOGGLE_SPEED, m.actionFor(KEYCODE_BUTTON_B))
        assertNull(m.keyFor(ControllerAction.EMERGENCY_STOP))
        assertNull(m.actionFor(KEYCODE_BUTTON_Y))
    }

    @Test fun drivingButtonsAreReserved() {
        val m = ButtonMap()
        assertFalse(m.assign(ControllerAction.TOGGLE_SPEED, KEYCODE_DPAD_LEFT))
        assertFalse(m.assign(ControllerAction.TOGGLE_SPEED, KEYCODE_BUTTON_R2))
        assertEquals(KEYCODE_BUTTON_Y, m.keyFor(ControllerAction.TOGGLE_SPEED))
    }

    @Test fun serializeRoundTripAndBadInput() {
        val m = ButtonMap()
        m.assign(ControllerAction.TOGGLE_SPEED, KEYCODE_BUTTON_R1)
        assertEquals(m.bindings(), ButtonMap.parse(m.serialize()).bindings())
        // garbage and unknown actions are ignored; missing actions fall back to defaults
        val p = ButtonMap.parse("NOPE=1;TOGGLE_SPEED=abc;;OPEN_SETTINGS=$KEYCODE_BUTTON_R1")
        assertEquals(KEYCODE_BUTTON_R1, p.keyFor(ControllerAction.OPEN_SETTINGS))
        assertEquals(KEYCODE_BUTTON_Y, p.keyFor(ControllerAction.TOGGLE_SPEED))
        assertEquals(ButtonMap.DEFAULTS, ButtonMap.parse(null).bindings())
    }

    @Test fun parsedDefaultsDontStealAssignedButtons() {
        // Speed moved to Start: settings must not also get Start back as its default.
        val p = ButtonMap.parse("TOGGLE_SPEED=$KEYCODE_BUTTON_START")
        assertEquals(ControllerAction.TOGGLE_SPEED, p.actionFor(KEYCODE_BUTTON_START))
        assertNull(p.keyFor(ControllerAction.OPEN_SETTINGS))
    }

    @Test fun clearedActionStaysClearedAfterReload() {
        val m = ButtonMap()
        m.clear(ControllerAction.OPEN_SETTINGS)
        val p = ButtonMap.parse(m.serialize())
        assertNull(p.keyFor(ControllerAction.OPEN_SETTINGS))
        assertNull(p.actionFor(KEYCODE_BUTTON_START))
        assertEquals(KEYCODE_BUTTON_Y, p.keyFor(ControllerAction.TOGGLE_SPEED))
    }

    @Test fun names() {
        assertEquals("Y / △", ButtonMap.keyName(KEYCODE_BUTTON_Y))
        assertEquals("Button 3", ButtonMap.keyName(190))
        assertEquals("Not set", ButtonMap.keyName(null))
    }
}
