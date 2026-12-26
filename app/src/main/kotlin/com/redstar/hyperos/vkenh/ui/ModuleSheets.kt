package com.redstar.hyperos.vkenh.ui

import android.content.ClipData
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.redstar.hyperos.vkenh.BuildConfig
import com.redstar.hyperos.vkenh.DoubleTapAction
import com.redstar.hyperos.vkenh.FrameworkState
import com.redstar.hyperos.vkenh.R
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Close
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowBottomSheet

internal enum class Panel(val title: String) {
    GUIDE("使用说明"), STATUS("模块状态"), DOUBLE_TAP("双击触摸动作"), ABOUT("关于模块"),
}

@Composable
internal fun ModuleSheets(
    panel: Panel?,
    state: DashboardState,
    onDismiss: () -> Unit,
    onOpenSound: () -> Unit,
    onDoubleTap: (DoubleTapAction) -> Unit,
) {
    Panel.entries.forEach { page ->
        WindowBottomSheet(
            show = panel == page,
            title = page.title,
            backgroundColor = MiuixTheme.colorScheme.surface,
            onDismissRequest = onDismiss,
            endAction = {
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(MiuixIcons.Basic.Close, "关闭${page.title}", Modifier.size(22.dp))
                }
            },
        ) {
            Column(
                modifier = Modifier.navigationBarsPadding().verticalScroll(rememberScrollState())
                    .fillMaxWidth().padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (page) {
                    Panel.GUIDE -> Guide(state.options, onOpenSound)
                    Panel.STATUS -> StatusDetails(state)
                    Panel.DOUBLE_TAP -> DoubleTapPicker(state.options, onDoubleTap)
                    Panel.ABOUT -> About(state)
                }
            }
        }
    }
}

@Composable
private fun Guide(options: KeyOptions, onOpenSound: () -> Unit) {
    Explanation("长按切歌", "播放音乐时，按住音量键 ${options.threshold} 毫秒即可切歌。当前设置：${options.direction}。每次长按只切一首，短按仍调节音量。")
    Explanation("什么时候只调音量？", "暂停播放、通话中，或播放器不支持切换曲目时，音量键保留系统原有行为。")
    Explanation("切歌触感", "切到上一曲或下一曲时轻震一次。若没有震动，请检查系统的触感设置。")
    Explanation("指纹双击", "解锁后连续轻触两次侧边指纹区，不要按下电源键。选择“不接管”时保留系统操作。若无法识别，可先在系统设置中指定一项指纹双击操作。")
    PrimaryAction("打开声音与振动设置", onOpenSound)
}

@Composable
private fun StatusDetails(state: DashboardState) {
    val report = state.report
    val loaded = report.framework == FrameworkState.LOADED
    fun entry(available: Boolean) = when {
        !loaded -> "等待加载"
        available -> "已加载"
        else -> "不可用"
    }
    Card {
        BasicComponent(
            title = "系统框架", summary = report.api?.let { "libxposed API $it" } ?: "LSPosed",
            endActions = { ValueLabel(report.framework.label) },
        )
        BasicComponent(
            title = "音量键", summary = if (state.options.tracks) "长按 ${state.options.threshold} 毫秒切歌" else "长按切歌已关闭",
            endActions = { ValueLabel(entry(report.volume)) },
        )
        BasicComponent(
            title = "指纹双击", summary = when {
                !loaded || !report.doubleTap -> "等待系统双击入口"
                report.seenTap -> report.lastAction ?: "已收到双击"
                !report.nativeTap -> "系统双击未开启"
                else -> "等待双击"
            },
            endActions = { ValueLabel(entry(report.doubleTap)) },
        )
    }
    Explanation(state.status.title, when (state.status) {
        ModuleState.READY -> "系统框架已加载当前版本，修改设置后自动生效。指纹双击记录仅反映本次加载后的操作。"
        ModuleState.DISABLED -> "总开关已关闭，所有按键交由系统处理。重新开启后会沿用之前的设置。"
        ModuleState.IDLE -> "请在首页开启长按切歌，或为侧边指纹双击选择一个动作。"
        ModuleState.CHECKING -> state.summary
        ModuleState.WAITING -> "${state.summary}。请检查 LSPosed 中的模块启用状态和系统框架作用域，然后返回首页刷新。"
        ModuleState.PARTIAL, ModuleState.FAILED -> "${state.summary}。当前系统版本可能不兼容，可在“关于模块”里复制诊断信息。"
    })
}

@Composable
private fun DoubleTapPicker(options: KeyOptions, onSelect: (DoubleTapAction) -> Unit) {
    Text("选择一项动作替代系统双击操作。选择“不接管”可恢复系统操作。",
        style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    Card {
        DoubleTapAction.entries.forEach { action ->
            RadioButtonPreference(
                title = action.label,
                selected = action == options.doubleTap,
                modifier = Modifier.heightIn(min = 48.dp),
                onClick = { onSelect(action) },
            )
        }
    }
}

@Composable
private fun About(state: DashboardState) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    val name = stringResource(R.string.app_name)
    val version = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    val device = "${Build.MANUFACTURER} ${Build.MODEL}"
    val android = "Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}"
    val report = state.report
    val diagnostics = buildString {
        appendLine("$name $version")
        appendLine("$device · $android")
        appendLine(Build.DISPLAY)
        appendLine("模块：${state.status.title}")
        appendLine("系统框架：${report.framework.label} · libxposed API ${report.api ?: "未知"}")
        appendLine("音量键入口：${report.volume} · 指纹双击入口：${report.doubleTap}")
    }
    Card {
        BasicComponent(title = name, summary = "$version · RedSTARO")
        BasicComponent(title = device, summary = "$android\n${Build.DISPLAY}")
        BasicComponent(title = "系统框架", summary = report.api?.let { "libxposed API $it" } ?: "LSPosed",
            endActions = { ValueLabel(report.framework.label) })
    }
    Text("诊断信息仅包含机型、系统版本、模块版本和加载状态，不包含按键或指纹记录。",
        style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    PrimaryAction(if (copied) "已复制诊断信息" else "复制诊断信息") {
        scope.launch {
            clipboard.setClipEntry(ClipData.newPlainText("诊断信息", diagnostics).toClipEntry())
            copied = true
        }
    }
}

@Composable
private fun Explanation(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, modifier = Modifier.semantics { heading() }, fontWeight = FontWeight.Medium)
        Text(body, style = MiuixTheme.textStyles.body2, lineHeight = 22.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
private fun PrimaryAction(title: String, onClick: () -> Unit) {
    TextButton(
        text = title, modifier = Modifier.fillMaxWidth(), minHeight = 48.dp,
        colors = ButtonDefaults.textButtonColorsPrimary(color = Color(0xFF1260DB)), onClick = onClick,
    )
}
