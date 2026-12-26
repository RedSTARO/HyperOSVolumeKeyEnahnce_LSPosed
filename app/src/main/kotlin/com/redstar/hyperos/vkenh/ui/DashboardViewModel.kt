package com.redstar.hyperos.vkenh.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.redstar.hyperos.vkenh.ModuleConfig
import com.redstar.hyperos.vkenh.XposedBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class DashboardViewModel(private val app: Application) : AndroidViewModel(app) {
    // Appearance is local to the UI and never enters the framework settings snapshot.
    private val display = app.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    var appearance by mutableStateOf(Appearance.entries.firstOrNull { it.name == display.getString("theme", null) }
        ?: Appearance.SYSTEM)
        private set
    var dashboard by mutableStateOf(DashboardState(readOptions()))
        private set
    var refreshing by mutableStateOf(false)
        private set
    private var request: Job? = null
    private val events = Channel<String>(Channel.CONFLATED)
    val messages = events.receiveAsFlow()

    fun selectAppearance(value: Appearance) {
        display.edit().putString("theme", value.name).apply()
        appearance = value
    }

    private fun readOptions(): KeyOptions {
        val values = ModuleConfig.snapshot(app) ?: return KeyOptions()
        return KeyOptions(
            enabled = values.getInt(ModuleConfig.KEY_ENABLED, 1) == 1,
            tracks = values.getInt(ModuleConfig.KEY_VOL_SWITCH, 1) == 1,
            threshold = values.getInt(ModuleConfig.KEY_VOL_LONG_MS, 500).coerceIn(300, 1200),
            inverted = values.getInt(ModuleConfig.KEY_VOL_INVERT) == 1,
            haptics = values.getInt(ModuleConfig.KEY_TRACK_HAPTICS, 1) == 1,
            doubleTap = ModuleConfig.doubleTap(values),
        )
    }

    fun changeOptions(value: KeyOptions) {
        val old = dashboard.options
        if (old == value) return
        fun save(key: String, enabled: Boolean) = ModuleConfig.setInt(app, key, if (enabled) 1 else 0)
        if (value.enabled != old.enabled) save(ModuleConfig.KEY_ENABLED, value.enabled)
        if (value.tracks != old.tracks) save(ModuleConfig.KEY_VOL_SWITCH, value.tracks)
        if (value.inverted != old.inverted) save(ModuleConfig.KEY_VOL_INVERT, value.inverted)
        if (value.haptics != old.haptics) save(ModuleConfig.KEY_TRACK_HAPTICS, value.haptics)
        if (value.threshold != old.threshold) ModuleConfig.setInt(app, ModuleConfig.KEY_VOL_LONG_MS, value.threshold)
        if (value.doubleTap != old.doubleTap) ModuleConfig.setDoubleTap(app, value.doubleTap)
        else ModuleConfig.notifyRefresh(app)
        dashboard = dashboard.copy(options = value)
    }

    fun resume() {
        appearance = Appearance.entries.firstOrNull { it.name == display.getString("theme", null) } ?: Appearance.SYSTEM
        dashboard = dashboard.copy(options = readOptions())
        refresh()
    }

    fun refresh(manual: Boolean = false) {
        request?.cancel()
        request = viewModelScope.launch {
            refreshing = manual
            val report = withContext(Dispatchers.IO) { XposedBridge.status(app) }
            dashboard = dashboard.copy(report = report)
            if (manual) {
                delay(350)
                events.trySend("已刷新，${dashboard.status.title}")
            }
            refreshing = false
        }
    }
}
