package com.redstar.hyperos.vkenh.ui

import com.redstar.hyperos.vkenh.DoubleTapAction
import com.redstar.hyperos.vkenh.FrameworkState
import com.redstar.hyperos.vkenh.HookReport

internal enum class Appearance(val label: String) { SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色") }

internal enum class ModuleState(val title: String) {
    CHECKING("正在检测"), DISABLED("增强已关闭"), IDLE("未开启功能"), WAITING("等待模块加载"),
    PARTIAL("部分加载"), FAILED("加载失败"), READY("模块已激活"),
}

internal data class KeyOptions(
    val enabled: Boolean = true,
    val tracks: Boolean = true,
    val threshold: Int = 500,
    val inverted: Boolean = false,
    val haptics: Boolean = true,
    val doubleTap: DoubleTapAction = DoubleTapAction.NONE,
) {
    val direction: String get() = if (inverted) "音量＋上一曲，音量－下一曲" else "音量＋下一曲，音量－上一曲"
}

internal data class DashboardState(val options: KeyOptions, val report: HookReport = HookReport()) {
    val status: ModuleState
        get() = when {
            !options.enabled -> ModuleState.DISABLED
            !options.tracks && options.doubleTap == DoubleTapAction.NONE -> ModuleState.IDLE
            report.framework == FrameworkState.CHECKING -> ModuleState.CHECKING
            report.framework == FrameworkState.FAILED -> ModuleState.FAILED
            report.framework != FrameworkState.LOADED -> ModuleState.WAITING
            report.volume && report.doubleTap -> ModuleState.READY
            report.volume || report.doubleTap -> ModuleState.PARTIAL
            else -> ModuleState.FAILED
        }

    val summary: String
        get() = when (status) {
            ModuleState.CHECKING -> "正在检查系统框架"
            ModuleState.DISABLED -> "已保留各项设置"
            ModuleState.IDLE -> "请选择长按切歌或指纹双击动作"
            ModuleState.WAITING -> when (report.framework) {
                FrameworkState.DISCONNECTED -> "未连接 LSPosed"
                FrameworkState.STALE -> "系统框架仍在使用旧版本"
                else -> "系统框架尚未响应"
            }
            ModuleState.PARTIAL -> if (report.volume) "指纹双击入口不可用" else "音量键入口不可用"
            ModuleState.FAILED -> "请检查系统框架的加载情况"
            ModuleState.READY -> "音量键和指纹双击均已加载"
        }
}
