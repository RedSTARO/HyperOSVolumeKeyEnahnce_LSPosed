package com.redstar.hyperos.vkenh

import android.content.Context
import com.redstar.settings.ModuleProvider
import com.redstar.settings.SettingsPage

class SettingsProvider : ModuleProvider() {
    override fun settings(context: Context): SettingsPage {
        val snapshot = checkNotNull(ModuleConfig.snapshot(context))
        val enabled = snapshot.getInt(ModuleConfig.KEY_ENABLED, 1) == 1
        val tracks = snapshot.getInt(ModuleConfig.KEY_VOL_SWITCH, 1) == 1
        val inverted = snapshot.getInt(ModuleConfig.KEY_VOL_INVERT) == 1
        val haptics = snapshot.getInt(ModuleConfig.KEY_TRACK_HAPTICS, 1) == 1
        val duration = snapshot.getInt(ModuleConfig.KEY_VOL_LONG_MS, 500).coerceIn(300, 1200)
        val doubleTap = ModuleConfig.doubleTap(snapshot)
        fun save(key: String, value: Int) {
            ModuleConfig.setInt(context, key, value)
            ModuleConfig.notifyRefresh(context)
        }
        fun flag(key: String, value: Boolean) = save(key, if (value) 1 else 0)
        return SettingsPage(
            status = if (enabled) "按键增强已开启" else "增强已关闭",
            summary = "作用域：系统框架",
            guide = "在 LSPosed 中选择系统框架（system）。播放器需支持对应的切歌命令。解锁后轻触两次侧边指纹区，无需按下电源键；选择「不接管」可保留系统操作。",
        ) {
            toggle("enabled", "功能", "启用按键增强", enabled) { flag(ModuleConfig.KEY_ENABLED, it) }
            toggle("tracks", "音量键", "长按切歌", tracks, "播放时长按切歌，短按调节音量", enabled) {
                flag(ModuleConfig.KEY_VOL_SWITCH, it)
            }
            toggle("inverted", "音量键", "反转方向", inverted,
                if (inverted) "音量＋上一曲，音量－下一曲" else "音量＋下一曲，音量－上一曲", enabled && tracks) {
                flag(ModuleConfig.KEY_VOL_INVERT, it)
            }
            toggle("haptics", "音量键", "切歌触感", haptics, "切歌时轻震一次，跟随系统触感设置", enabled) {
                flag(ModuleConfig.KEY_TRACK_HAPTICS, it)
            }
            choice("duration", "音量键", "长按时长", duration.toString(),
                ((300..1200 step 100).toList() + duration).distinct().sorted().associate { "$it" to "$it 毫秒" },
                enabled = enabled && tracks) { save(ModuleConfig.KEY_VOL_LONG_MS, it.toInt()) }
            choice("doubleTap", "侧边指纹", "双击触摸", doubleTap.id, DoubleTapAction.entries.associate { it.id to it.label },
                "解锁后轻触两次指纹区", enabled) { ModuleConfig.setDoubleTap(context, DoubleTapAction.fromId(it)) }
        }
    }
}
