package com.redstar.hyperos.vkenh.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.redstar.hyperos.vkenh.DoubleTapAction
import com.redstar.hyperos.vkenh.FrameworkState
import com.redstar.hyperos.vkenh.HookReport
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import top.yukonga.miuix.kmp.basic.SnackbarHostState

/** Exercise the actual composables without writing preferences or changing the device configuration. */
@OptIn(ExperimentalTestApi::class)
class DashboardLayoutTest {
    @get:Rule val compose = createComposeRule()
    private var options by mutableStateOf(KeyOptions())
    private var appearance by mutableStateOf(Appearance.LIGHT)
    private var refreshes = 0
    private var size by mutableStateOf(DpSize(412.dp, 1050.dp))
    private var scale by mutableStateOf(1f)
    private var scenario by mutableStateOf(0)

    // Keep one foreground test activity. HyperOS may block repeated background launches.
    @Test fun dashboardLayoutsAndActions() {
        compose.setContent {
            key(scenario) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(size) then DeviceConfigurationOverride.FontScale(scale),
                ) {
                    KeyTheme(appearance == Appearance.DARK) {
                        var panel by remember { mutableStateOf<Panel?>(null) }
                        val state = DashboardState(options, HookReport(FrameworkState.LOADED, 102, volume = true, doubleTap = true))
                        Dashboard(
                            state, appearance, false, remember { SnackbarHostState() },
                            onRefresh = { refreshes++ }, onOptions = { options = it },
                            onAppearance = { appearance = it }, onShow = { panel = it }, onOpenSound = {},
                        )
                        ModuleSheets(state = state, panel = panel, onDismiss = { panel = null }, onOpenSound = {},
                            onDoubleTap = { options = options.copy(doubleTap = it); panel = null })
                    }
                }
            }
        }
        phoneThemesKeepTheSameControls()
        landscapeUsesTwoColumnsInDarkMode()
        largeTextAndSmallPhone()
        switchesRetainSelectionsWhenDisabled()
        openStatusGuideAndAbout()
        chooseDoubleTapAndAppearance()
    }

    private fun show(size: DpSize, scale: Float = 1f, dark: Boolean = false) {
        compose.runOnIdle {
            this.size = size
            this.scale = scale
            appearance = if (dark) Appearance.DARK else Appearance.LIGHT
            options = KeyOptions()
            scenario++
        }
    }

    private fun largeTextAndSmallPhone() {
        show(DpSize(320.dp, 640.dp), 2f)
        compose.onNodeWithContentDescription("使用说明").assertIsDisplayed()
        compose.onNodeWithText("模块已激活").assertIsDisplayed()
        for (title in listOf("启用按键增强", "长按切歌", "反转方向", "切歌触感")) {
            val row = compose.onNodeWithContentDescription(title, substring = true).performScrollTo().assertIsDisplayed()
            if (title == "反转方向") row.assertIsOff() else row.assertIsOn()
        }
        for (title in listOf("长按时长", "双击触摸", "外观", "关于模块")) {
            compose.onNodeWithText(title).performScrollTo().assertIsDisplayed()
        }
    }

    private fun landscapeUsesTwoColumnsInDarkMode() {
        show(DpSize(915.dp, 412.dp), dark = true)
        val card = compose.onNodeWithText("模块已激活").assertIsDisplayed().fetchSemanticsNode()
        val features = compose.onNodeWithText("音量键").assertIsDisplayed().fetchSemanticsNode()
        check(features.boundsInRoot.left > card.boundsInRoot.right)
        compose.onNodeWithText("双击触摸").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("关于模块").performScrollTo().assertIsDisplayed()
    }

    private fun phoneThemesKeepTheSameControls() {
        for (theme in listOf(Appearance.LIGHT, Appearance.DARK)) {
            compose.runOnIdle { appearance = theme }
            compose.onNodeWithText("模块已激活").assertIsDisplayed()
            compose.onNodeWithText("双击触摸").assertIsDisplayed()
            // Optional docs images contain only this test composition, not system UI.
            if (InstrumentationRegistry.getArguments().getString("screenshots") == "true") {
                val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
                val image = compose.onRoot().captureToImage().asAndroidBitmap()
                File(cache, "dashboard-${theme.name.lowercase()}.png").outputStream().use {
                    check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            }
        }
        compose.onNodeWithText("关于模块").performScrollTo().assertIsDisplayed()
    }

    private fun switchesRetainSelectionsWhenDisabled() {
        show(DpSize(390.dp, 844.dp))
        compose.onNodeWithContentDescription("反转方向", substring = true).performScrollTo().performClick()
        compose.onNodeWithContentDescription("长按切歌", substring = true).performScrollTo().performClick()
        compose.onNodeWithContentDescription("反转方向", substring = true).assertIsOn().assertIsNotEnabled()
        compose.onNodeWithContentDescription("启用按键增强").performScrollTo().performClick()
        compose.onNodeWithText("增强已关闭").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("双击触摸").performScrollTo().assertIsNotEnabled()
        compose.runOnIdle { assertEquals(KeyOptions(enabled = false, tracks = false, inverted = true), options) }
    }

    private fun openStatusGuideAndAbout() {
        show(DpSize(410.dp, 880.dp))
        compose.onNodeWithContentDescription("刷新模块状态").performClick()
        compose.runOnIdle { assertEquals(1, refreshes) }
        compose.onNodeWithText("模块已激活").performClick()
        compose.onNodeWithText("libxposed API 102").assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭模块状态").performClick()
        compose.onNodeWithContentDescription("使用说明").performClick()
        compose.onNodeWithContentDescription("关闭使用说明").assertIsDisplayed().performClick()
        compose.onNodeWithText("关于模块").performScrollTo().performClick()
        compose.onNodeWithText("复制诊断信息").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("关闭关于模块").performClick()
    }

    private fun chooseDoubleTapAndAppearance() {
        show(DpSize(400.dp, 840.dp))
        compose.onNodeWithText("双击触摸").performScrollTo().performClick()
        compose.onNodeWithText("播放 / 暂停").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(DoubleTapAction.PLAY_PAUSE, options.doubleTap) }
        compose.onNodeWithText("外观").performScrollTo().performClick()
        compose.onNodeWithText("深色").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(Appearance.DARK, appearance) }
    }
}
