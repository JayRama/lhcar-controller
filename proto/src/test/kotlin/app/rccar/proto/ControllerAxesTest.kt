package app.rccar.proto

import app.rccar.proto.ControllerAxes.AXIS_BRAKE
import app.rccar.proto.ControllerAxes.AXIS_GAS
import app.rccar.proto.ControllerAxes.AXIS_HAT_X
import app.rccar.proto.ControllerAxes.AXIS_HAT_Y
import app.rccar.proto.ControllerAxes.AXIS_LTRIGGER
import app.rccar.proto.ControllerAxes.AXIS_RTRIGGER
import app.rccar.proto.ControllerAxes.AXIS_RX
import app.rccar.proto.ControllerAxes.AXIS_RY
import app.rccar.proto.ControllerAxes.AXIS_RZ
import app.rccar.proto.ControllerAxes.AXIS_X
import app.rccar.proto.ControllerAxes.AXIS_Y
import app.rccar.proto.ControllerAxes.AXIS_Z
import app.rccar.proto.ControllerAxes.Mapping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ControllerAxesTest {
    private val sticks = setOf(AXIS_X, AXIS_Y, AXIS_HAT_X, AXIS_HAT_Y)

    @Test fun xboxBluetooth() {
        val m = ControllerAxes.detect(sticks + setOf(AXIS_Z, AXIS_RZ, AXIS_LTRIGGER, AXIS_RTRIGGER, AXIS_BRAKE, AXIS_GAS), 0x045E)
        assertEquals(Mapping(AXIS_Z, AXIS_RZ, listOf(AXIS_LTRIGGER, AXIS_BRAKE), listOf(AXIS_RTRIGGER, AXIS_GAS)), m)
    }

    @Test fun dualSenseOnCurrentAndroid() {
        // hid-playstation: also exposes RX/RY on some kernels; dedicated trigger axes win.
        val m = ControllerAxes.detect(sticks + setOf(AXIS_Z, AXIS_RZ, AXIS_RX, AXIS_RY, AXIS_LTRIGGER, AXIS_RTRIGGER), ControllerAxes.VENDOR_SONY)
        assertEquals(AXIS_Z, m.rightX); assertEquals(AXIS_RZ, m.rightY)
        assertEquals(listOf(AXIS_LTRIGGER), m.leftTrigger); assertEquals(listOf(AXIS_RTRIGGER), m.rightTrigger)
    }

    @Test fun dualShockOnOlderDriver() {
        val m = ControllerAxes.detect(sticks + setOf(AXIS_Z, AXIS_RZ, AXIS_RX, AXIS_RY), ControllerAxes.VENDOR_SONY)
        assertEquals(Mapping(AXIS_Z, AXIS_RZ, listOf(AXIS_RX), listOf(AXIS_RY)), m)
    }

    @Test fun xboxStyleHidWithoutLayout() {
        val m = ControllerAxes.detect(sticks + setOf(AXIS_Z, AXIS_RZ, AXIS_RX, AXIS_RY), 0x2DC8)
        assertEquals(Mapping(AXIS_RX, AXIS_RY, listOf(AXIS_Z), listOf(AXIS_RZ)), m)
    }

    @Test fun genericDirectInputHasDigitalTriggers() {
        val m = ControllerAxes.detect(sticks + setOf(AXIS_Z, AXIS_RZ), 0x0079)
        assertEquals(AXIS_Z, m.rightX); assertEquals(AXIS_RZ, m.rightY)
        assertFalse(m.analogTriggers)
    }

    @Test fun triggerRangesNormalised() {
        assertEquals(0f, ControllerAxes.normalizeTrigger(-1f, -1f), 0f)
        assertEquals(0.5f, ControllerAxes.normalizeTrigger(0f, -1f), 0f)
        assertEquals(1f, ControllerAxes.normalizeTrigger(1f, -1f), 0f)
        assertEquals(0.3f, ControllerAxes.normalizeTrigger(0.3f, 0f), 0f)
    }
}
