package com.redstar.hyperos.vkenh.hook

import com.redstar.hyperos.vkenh.hook.VolumePress.Key
import com.redstar.hyperos.vkenh.hook.VolumePress.Result.*
import org.junit.Assert.assertEquals
import org.junit.Test

class VolumePressTest {
    private val volume = VolumePress()
    private val up = Key(24, 3, 1000)
    private val down = Key(25, 4, 1050)

    @Test fun shortAdjustsOnlyOnceOnRelease() {
        assertEquals(CONSUME, volume.begin(up, 500, true, true))
        assertEquals(ADJUST, volume.release(up, 1499, false))
        assertEquals(PASS, volume.timeout(up, 1501))
    }

    @Test fun longConsumesRepeatsAndRelease() {
        volume.begin(up, 900, true, true)
        assertEquals(CONSUME, volume.repeat(up))
        assertEquals(PASS, volume.timeout(up, 1899))
        assertEquals(NEXT, volume.timeout(up, 1900))
        assertEquals(CONSUME, volume.repeat(up))
        assertEquals(PASS, volume.timeout(up, 2000))
        assertEquals(CONSUME, volume.release(up, 2150, false))
    }

    @Test fun releaseCanWinTimeoutRaceAndHonorInversion() {
        volume.begin(up, 300, false, true)
        assertEquals(PREVIOUS, volume.release(up, 1300, false))
        assertEquals(PASS, volume.timeout(up, 1310))
    }

    @Test fun disabledOrInactivePassesThrough() {
        assertEquals(PASS, volume.begin(up, 500, true, false))
        assertEquals(PASS, volume.repeat(up))
        assertEquals(PASS, volume.release(up, 1600, false))
    }

    @Test fun canceledOrOverlappingPressNeverSkips() {
        volume.begin(up, 300, true, true)
        assertEquals(CONSUME, volume.release(up, 1400, true))
        volume.begin(up, 300, true, true)
        assertEquals(PASS, volume.begin(down, 300, false, true))
        assertEquals(PASS, volume.timeout(up, 1550))
        assertEquals(CONSUME, volume.release(up, 1551, false))
        assertEquals(PASS, volume.release(down, 1552, false))
    }

    @Test fun staleTimersAndOtherDevicesCannotEndNewPress() {
        volume.begin(up, 500, true, true)
        val second = up.copy(downTime = 1200)
        volume.begin(second, 500, true, true)
        assertEquals(PASS, volume.timeout(up, 1500))
        assertEquals(PASS, volume.release(second.copy(device = 9), 1502, false))
        volume.cancel()
        assertEquals(PASS, volume.timeout(second, 1800))
        assertEquals(CONSUME, volume.release(second, 2100, false))
    }
}
