package app.rccar.proto

import app.rccar.proto.GamepadMixer.Axis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GamepadMixerTest {
    private var now = 1_000_000L
    private fun mixer() = GamepadMixer { now }.also { m -> Axis.values().forEach { m.setAxis(it, 0f) } }

    @Test fun triggersDriveForwardAndReverse() {
        val m = mixer()
        m.setAxis(Axis.RIGHT_TRIGGER, 1f)
        assertEquals(100f, m.throttle, 0.01f)
        m.setAxis(Axis.LEFT_TRIGGER, 1f)
        assertEquals(0f, m.throttle, 0.01f) // both pressed cancel out
        m.setAxis(Axis.RIGHT_TRIGGER, 0f)
        assertEquals(-100f, m.throttle, 0.01f)
    }

    @Test fun stickSteersWithDeadZoneRescaled() {
        val m = mixer()
        m.setAxis(Axis.STICK_X, 0.1f)
        assertEquals(0f, m.steer, 0f) // inside the dead zone
        m.setAxis(Axis.STICK_X, -1f)
        assertEquals(-100f, m.steer, 0.01f)
        m.setAxis(Axis.STICK_X, 0.56f) // halfway between dead zone and full
        assertEquals(50f, m.steer, 0.5f)
    }

    @Test fun stickTakesPriorityOverHatAndDpad() {
        val m = mixer()
        m.setDpadX(-1f)
        assertEquals(-100f, m.steer, 0f)
        m.setAxis(Axis.HAT_X, 1f)
        assertEquals(100f, m.steer, 0f)
        m.setAxis(Axis.STICK_X, -0.56f)
        assertEquals(-50f, m.steer, 0.5f)
    }

    @Test fun triggersLayoutIgnoresRightStickAndStickY() {
        val m = mixer()
        m.setAxis(Axis.RIGHT_Y, 1f)
        m.setAxis(Axis.STICK_Y, 1f)
        m.setAxis(Axis.RIGHT_X, 1f)
        assertEquals(0f, m.throttle, 0f)
        assertEquals(0f, m.steer, 0f)
    }

    @Test fun twinStickLayout() {
        val m = mixer().apply { layout = ControlLayout.TWIN_STICK }
        m.setAxis(Axis.STICK_Y, 1f)
        m.setAxis(Axis.RIGHT_X, -1f)
        m.setAxis(Axis.STICK_X, 1f) // left stick X does nothing in twin stick
        assertEquals(100f, m.throttle, 0.01f)
        assertEquals(-100f, m.steer, 0.01f)
    }

    @Test fun singleStickLayoutAndTriggersStillWork() {
        val m = mixer().apply { layout = ControlLayout.SINGLE_STICK }
        m.setAxis(Axis.STICK_Y, -1f)
        m.setAxis(Axis.STICK_X, 1f)
        assertEquals(-100f, m.throttle, 0.01f)
        assertEquals(100f, m.steer, 0.01f)
        m.setAxis(Axis.STICK_Y, 0.3f)
        m.setAxis(Axis.RIGHT_TRIGGER, 1f) // trigger pushed further than the stick: trigger wins
        assertEquals(100f, m.throttle, 0.01f)
    }

    @Test fun changingLayoutRecomputes() {
        val m = mixer()
        m.setAxis(Axis.STICK_Y, 1f)
        assertEquals(0f, m.throttle, 0f)
        m.layout = ControlLayout.SINGLE_STICK
        assertEquals(100f, m.throttle, 0.01f)
    }

    @Test fun axisIgnoredUntilSeenAtRest() {
        // A pad that reports a trigger on a stick axis rests at -1: must not mean full lock / reverse.
        val m = GamepadMixer { now }
        m.setAxis(Axis.STICK_X, -1f)
        assertEquals(0f, m.steer, 0f)
        m.setAxis(Axis.STICK_X, 0f)
        m.setAxis(Axis.STICK_X, -1f)
        assertEquals(-100f, m.steer, 0.01f)
    }

    @Test fun emergencyStopHoldsUntilEverythingReleased() {
        val m = mixer()
        m.setAxis(Axis.RIGHT_TRIGGER, 1f)
        m.setAxis(Axis.STICK_X, 1f)
        m.emergencyStop()
        assertEquals(0f, m.throttle, 0f)
        assertEquals(0f, m.steer, 0f)
        m.setAxis(Axis.STICK_X, 0f)
        assertEquals(0f, m.throttle, 0f) // trigger still held: still stopped
        m.setAxis(Axis.RIGHT_TRIGGER, 0f)
        m.setAxis(Axis.RIGHT_TRIGGER, 1f)
        assertEquals(100f, m.throttle, 0.01f) // released and pressed again: drives
    }

    @Test fun resetGoesNeutralAndKeepsSendingBriefly() {
        val m = mixer()
        m.setAxis(Axis.RIGHT_TRIGGER, 1f)
        assertTrue(m.reset())
        assertEquals(0f, m.throttle, 0f)
        assertTrue(m.isActive(now + 2000)) // neutral frames keep going for 3 s
        assertFalse(m.isActive(now + 3500))
        m.setAxis(Axis.RIGHT_TRIGGER, 1f) // rest state forgotten after reset
        assertEquals(0f, m.throttle, 0f)
    }

    @Test fun digitalTriggersDriveWithoutRestCheck() {
        val m = GamepadMixer { now }
        m.setTriggerButton(Axis.RIGHT_TRIGGER, true)
        assertEquals(100f, m.throttle, 0f)
        m.setTriggerButton(Axis.RIGHT_TRIGGER, false)
        m.setTriggerButton(Axis.LEFT_TRIGGER, true)
        assertEquals(-100f, m.throttle, 0f)
    }

    @Test fun invertAndExpo() {
        val m = mixer().apply { tuning = ControlTuning(invertSteer = true, invertThrottle = true) }
        m.setAxis(Axis.STICK_X, 1f)
        m.setAxis(Axis.RIGHT_TRIGGER, 1f)
        assertEquals(-100f, m.steer, 0.01f)
        assertEquals(-100f, m.throttle, 0.01f)
        m.tuning = ControlTuning(steerExpo = 1f)
        m.setAxis(Axis.STICK_X, 0.56f) // 0.5 after dead zone -> 0.125 on a full cubic
        assertEquals(12.5f, m.steer, 0.5f)
        m.setAxis(Axis.STICK_X, 1f)
        assertEquals(100f, m.steer, 0.01f) // full lock still reachable
    }

    @Test fun throttleLimit() {
        assertEquals(60f, limitThrottle(100f, 60), 0.001f)
        assertEquals(-60f, limitThrottle(-100f, 60), 0.001f)
        assertEquals(10f, limitThrottle(100f, 0), 0.001f) // never below 10 %
    }

    @Test fun nanIsNeutral() {
        val m = mixer()
        m.setAxis(Axis.STICK_X, Float.NaN)
        assertEquals(0f, m.steer, 0f)
    }
}
