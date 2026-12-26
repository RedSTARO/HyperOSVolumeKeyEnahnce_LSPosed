package com.redstar.hyperos.vkenh.ui

import android.content.Intent
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.redstar.hyperos.vkenh.ModuleConfig
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

class MainActivity : ComponentActivity() {
    private val model: DashboardViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = when (model.appearance) {
                Appearance.SYSTEM -> isSystemInDarkTheme()
                Appearance.LIGHT -> false
                Appearance.DARK -> true
            }
            val view = LocalView.current
            SideEffect {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            KeyTheme(dark) { ModuleApp() }
        }
    }

    @Composable
    private fun ModuleApp() {
        var panel by rememberSaveable { mutableStateOf<Panel?>(null) }
        val messages = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        LifecycleResumeEffect(Unit) {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { model.refresh() }
            }
            contentResolver.registerContentObserver(ModuleConfig.statusUri, false, observer)
            model.resume()
            onPauseOrDispose { contentResolver.unregisterContentObserver(observer) }
        }
        LaunchedEffect(messages) {
            model.messages.collectLatest { messages.showSnackbar(it) }
        }
        fun openSound() {
            panel = null
            try {
                startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
            } catch (_: android.content.ActivityNotFoundException) {
                scope.launch { messages.showSnackbar("未找到声音与振动设置") }
            } catch (_: SecurityException) {
                scope.launch { messages.showSnackbar("系统不允许打开此页面") }
            }
        }
        Dashboard(
            state = model.dashboard,
            appearance = model.appearance,
            refreshing = model.refreshing,
            messages = messages,
            onRefresh = { model.refresh(manual = true) },
            onOptions = model::changeOptions,
            onAppearance = model::selectAppearance,
            onShow = { panel = it },
            onOpenSound = ::openSound,
        )
        ModuleSheets(
            panel = panel,
            state = model.dashboard,
            onDismiss = { panel = null },
            onOpenSound = ::openSound,
            onDoubleTap = { action ->
                model.changeOptions(model.dashboard.options.copy(doubleTap = action))
                panel = null
            },
        )
    }
}

@Composable
internal fun KeyTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors = remember(dark) {
        if (dark) darkColorScheme(
            onBackgroundVariant = Color(0xFFA5ABBD),
            onSurfaceVariantSummary = Color(0xFFA8A8AD),
            onSurfaceVariantActions = Color(0xFF99999F),
        ) else lightColorScheme(
            onBackgroundVariant = Color(0xFF646C80),
            onSurfaceVariantSummary = Color(0xFF676972),
            onSurfaceVariantActions = Color(0xFF737680),
        )
    }
    MiuixTheme(colors = colors, content = content)
}
