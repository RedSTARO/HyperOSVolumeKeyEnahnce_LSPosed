package com.redstar.hyperos.vkenh.hook

import com.redstar.hyperos.vkenh.DoubleTapAction
import org.junit.Assert.*
import org.junit.Test

class DoubleTapInputTest {
    private val input = DoubleTapInput()
    private val play = DoubleTapAction.PLAY_PAUSE

    private fun key(down: Boolean, time: Long = 10, repeat: Boolean = false, canceled: Boolean = false,
                    native: Boolean = false, action: DoubleTapAction = play) =
        input.key(6, time, down, repeat, canceled, native, action)

    @Test fun onlyTheDedicatedXiaomiButtonQualifies() {
        assertTrue(DoubleTapInput.matchesDevice("uinput-xiaomi", 0x666, 0x888))
        assertFalse(DoubleTapInput.matchesDevice("gamepad", 0x666, 0x888))
        assertFalse(DoubleTapInput.matchesDevice("uinput-xiaomi", 1, 1))
        assertTrue(DoubleTapInput.matchesKey(98, 306))
        for ((code, scan) in listOf(98 to 0, 26 to 116, 24 to 115, 25 to 114, 19 to 103, 20 to 108)) {
            assertFalse(DoubleTapInput.matchesKey(code, scan))
        }
    }

    @Test fun nativeShortcutAndDisabledSelectionPassThrough() {
        for (down in listOf(true, false)) {
            assertFalse(key(down, native = true).consume)
            assertFalse(key(down, action = DoubleTapAction.NONE).consume)
        }
    }

    @Test fun dedicatedPressDispatchesExactlyOnceOnRelease() {
        assertTrue(key(true).consume)
        assertNull(key(true, repeat = true).action)
        assertFalse(key(false, time = 5).consume)
        assertEquals(play, key(false).action)
        assertFalse(key(false).consume)
    }

    @Test fun cancellationAndConfigurationChangesNeverTriggerAnAction() {
        key(true)
        assertNull(key(false, canceled = true).action)
        key(true)
        assertNull(key(false, native = true).action)
        key(true)
        assertNull(key(false, action = DoubleTapAction.CAMERA).action)
        key(true)
        input.remove(6)
        assertFalse(key(false).consume)
    }

    @Test fun savedSelectionsRoundTripAndUnknownIdsPassThrough() {
        DoubleTapAction.entries.forEach { assertEquals(it, DoubleTapAction.fromId(it.id)) }
        assertEquals(play, DoubleTapAction.fromId("play_pause"))
        assertEquals(DoubleTapAction.NONE, DoubleTapAction.fromId("unsupported"))
        assertEquals(DoubleTapAction.NONE, DoubleTapAction.fromId(null))
    }
}
