package com.redstar.hyperos.vkenh.ui

import com.redstar.hyperos.vkenh.DoubleTapAction
import com.redstar.hyperos.vkenh.FrameworkState
import com.redstar.hyperos.vkenh.HookReport
import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardStateTest {
    private val loaded = HookReport(FrameworkState.LOADED, 102, volume = true, doubleTap = true)
    private val state = DashboardState(KeyOptions(), loaded)

    @Test fun activationRequiresLiveFrameworkAndBothHooks() {
        assertEquals(ModuleState.READY, state.status)
        assertEquals(ModuleState.CHECKING, DashboardState(KeyOptions()).status)
        assertEquals(ModuleState.PARTIAL, state.copy(report = loaded.copy(doubleTap = false)).status)
        assertEquals(ModuleState.PARTIAL, state.copy(report = loaded.copy(volume = false)).status)
        assertEquals(ModuleState.FAILED, state.copy(report = loaded.copy(doubleTap = false, volume = false)).status)
        assertEquals(ModuleState.FAILED, state.copy(report = loaded.copy(framework = FrameworkState.FAILED)).status)
        for (framework in listOf(FrameworkState.DISCONNECTED, FrameworkState.NOT_LOADED, FrameworkState.STARTING, FrameworkState.STALE)) {
            assertEquals(ModuleState.WAITING, state.copy(report = loaded.copy(framework = framework)).status)
        }
    }

    @Test fun disabledOrEmptyConfigurationIsNotActiveEvenIfHooksAreReady() {
        assertEquals(ModuleState.DISABLED, state.copy(options = KeyOptions(enabled = false)).status)
        val idle = KeyOptions(tracks = false, haptics = true)
        assertEquals(ModuleState.IDLE, state.copy(options = idle).status)
        assertEquals(ModuleState.READY, state.copy(options = idle.copy(doubleTap = DoubleTapAction.PLAY_PAUSE)).status)
    }

    @Test fun displayedVolumeOrderTracksTheSavedDirection() {
        assertEquals("音量＋下一曲，音量－上一曲", state.options.direction)
        assertEquals("音量＋上一曲，音量－下一曲", state.options.copy(inverted = true).direction)
    }
}
