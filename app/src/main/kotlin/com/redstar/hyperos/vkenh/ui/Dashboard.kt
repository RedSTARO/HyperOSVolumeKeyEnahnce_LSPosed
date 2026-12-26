package com.redstar.hyperos.vkenh.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.redstar.hyperos.vkenh.BuildConfig
import com.redstar.hyperos.vkenh.R
import com.redstar.settings.LauncherPreference
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
internal fun Dashboard(
    state: DashboardState,
    appearance: Appearance,
    refreshing: Boolean,
    messages: SnackbarHostState,
    onRefresh: () -> Unit,
    onOptions: (KeyOptions) -> Unit,
    onAppearance: (Appearance) -> Unit,
    onShow: (Panel) -> Unit,
    onOpenSound: () -> Unit,
) {
    val bar = MiuixScrollBehavior()
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val compact = with(density) { window.height.toDp() < 480.dp || fontScale > 1.5f }
    val wide = with(density) { window.width.toDp() >= 720.dp && fontScale < 1.3f }
    val options = state.options
    val actions = @Composable {
        val angle by animateFloatAsState(if (refreshing) 360f else 0f, tween(if (refreshing) 350 else 0))
        IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp), enabled = !refreshing) {
            Icon(painterResource(R.drawable.ic_refresh), "刷新模块状态", Modifier.size(24.dp).rotate(angle))
        }
        IconButton(onClick = { onShow(Panel.GUIDE) }, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_guide), "使用说明", Modifier.size(24.dp))
        }
    }
    Scaffold(
        topBar = {
            val title = stringResource(R.string.app_name)
            if (compact) SmallTopAppBar(title = title, scrollBehavior = bar, actions = { actions() })
            else TopAppBar(title = title, scrollBehavior = bar, actions = { actions() })
        },
        snackbarHost = { SnackbarHost(messages) },
    ) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().overScrollVertical()
                .nestedScroll(bar.nestedScrollConnection).consumeWindowInsets(insets),
            contentPadding = insets,
            horizontalAlignment = Alignment.CenterHorizontally,
            overscrollEffect = null,
        ) {
            item {
                val section = Modifier.widthIn(max = if (wide) 1024.dp else 600.dp).fillMaxWidth()
                    .padding(horizontal = if (wide) 24.dp else 12.dp).padding(top = 8.dp, bottom = 24.dp)
                val controls = @Composable {
                    StatusCard(state) { onShow(Panel.STATUS) }
                    Spacer(Modifier.height(12.dp))
                    Card {
                        SettingSwitch("启用按键增强", checked = options.enabled) {
                            onOptions(options.copy(enabled = it))
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        ArrowPreference(
                            title = "声音与振动",
                            endActions = { ValueLabel("系统设置") },
                            onClick = onOpenSound,
                        )
                    }
                }
                val more = @Composable {
                    SectionTitle("更多")
                    Card {
                        WindowDropdownPreference(
                            title = "外观",
                            items = Appearance.entries.map { it.label },
                            selectedIndex = appearance.ordinal,
                            onSelectedIndexChange = { onAppearance(Appearance.entries[it]) },
                        )
                        LauncherPreference()
                        ArrowPreference(
                            title = "关于模块",
                            endActions = { ValueLabel("v${BuildConfig.VERSION_NAME}") },
                            onClick = { onShow(Panel.ABOUT) },
                        )
                    }
                }
                val features = @Composable {
                    VolumeOptions(options, wide, onOptions)
                    SectionTitle("侧边指纹")
                    Card {
                        val large = LocalDensity.current.fontScale >= 1.3f
                        ArrowPreference(
                            title = "双击触摸",
                            modifier = Modifier.semantics(mergeDescendants = true) {
                                role = Role.Button
                                if (!options.enabled) disabled()
                            },
                            summary = if (large) options.doubleTap.label else "解锁后轻触两次指纹区",
                            startAction = featureIcon(R.drawable.ic_fingerprint, Color(0xFF8160E8), options.enabled),
                            endActions = { if (!large) ValueLabel(options.doubleTap.label, enabled = options.enabled) },
                            insideMargin = rowPadding,
                            enabled = options.enabled,
                            onClick = { onShow(Panel.DOUBLE_TAP) },
                        )
                    }
                }
                if (wide) {
                    Row(section, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Column(Modifier.weight(1f)) { controls(); more() }
                        Column(Modifier.weight(1f)) { features() }
                    }
                } else {
                    Column(section) { controls(); features(); more() }
                }
            }
        }
    }
}

private val rowPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)

@Composable
private fun VolumeOptions(options: KeyOptions, wide: Boolean, onOptions: (KeyOptions) -> Unit) {
    val active = options.enabled && options.tracks
    SectionTitle("音量键", first = wide)
    Card {
        SettingSwitch(
            title = "长按切歌", summary = "播放时长按切歌，短按调节音量",
            icon = R.drawable.ic_skip, color = Color(0xFF246FEE),
            checked = options.tracks, enabled = options.enabled,
        ) { onOptions(options.copy(tracks = it)) }
        SettingSwitch(
            title = "反转方向", summary = options.direction,
            icon = R.drawable.ic_reverse, color = Color(0xFF009D83),
            checked = options.inverted, enabled = active,
        ) { onOptions(options.copy(inverted = it)) }
        SettingSwitch(
            title = "切歌触感", summary = "切歌时轻震一次，跟随系统触感设置",
            icon = R.drawable.ic_haptics, color = Color(0xFFCB6418),
            checked = options.haptics, enabled = options.enabled,
        ) { onOptions(options.copy(haptics = it)) }
        var threshold by remember(options.threshold, active) { mutableIntStateOf(options.threshold) }
        SliderPreference(
            title = "长按时长", enabled = active,
            startAction = featureIcon(R.drawable.ic_timer, Color(0xFF4975D1), active),
            value = threshold.toFloat(), valueRange = 300f..1200f, steps = 8,
            valueText = "$threshold 毫秒", insideMargin = rowPadding,
            onValueChange = { threshold = (it / 100).roundToInt() * 100 },
            onValueChangeFinished = { onOptions(options.copy(threshold = threshold)) },
        )
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    checked: Boolean,
    enabled: Boolean = true,
    summary: String? = null,
    @DrawableRes icon: Int? = null,
    color: Color = Color.Unspecified,
    onChange: (Boolean) -> Unit,
) {
    SwitchPreference(
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = listOfNotNull(title, summary).joinToString("，")
            role = Role.Switch
            toggleableState = ToggleableState(checked)
            if (enabled) onClick { onChange(!checked); true } else disabled()
        },
        title = title, summary = summary, insideMargin = rowPadding,
        checked = checked, onCheckedChange = onChange, enabled = enabled,
        startAction = featureIcon(icon, color, enabled),
    )
}

@Composable
private fun featureIcon(@DrawableRes icon: Int?, color: Color, enabled: Boolean): (@Composable () -> Unit)? {
    if (icon == null || LocalDensity.current.fontScale >= 1.5f) return null
    return {
        Box(
            Modifier.padding(end = 4.dp).size(32.dp)
                .background(color.copy(alpha = if (enabled) 1f else 0.4f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), null, Modifier.size(21.dp), Color.White)
        }
    }
}

@Composable
private fun SectionTitle(title: String, first: Boolean = false) {
    SmallTitle(
        text = title, modifier = Modifier.semantics { heading() },
        insideMargin = PaddingValues(start = 16.dp, top = if (first) 0.dp else 20.dp, bottom = 8.dp),
    )
}

@Composable
internal fun ValueLabel(text: String, enabled: Boolean = true) {
    val color = MiuixTheme.colorScheme.onSurfaceVariantSummary
    Text(text, color = if (enabled) color else color.copy(alpha = 0.45f), style = MiuixTheme.textStyles.body1)
}
