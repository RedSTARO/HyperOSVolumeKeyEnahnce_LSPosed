package com.redstar.hyperos.vkenh

import android.content.Context
import android.util.Log
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper

internal enum class FrameworkState(val label: String) {
    CHECKING("正在检测"), DISCONNECTED("未连接 LSPosed"), NOT_LOADED("未加载"),
    STARTING("加载中"), STALE("版本未更新"), FAILED("加载失败"), LOADED("已加载"),
}

internal data class HookReport(
    val framework: FrameworkState = FrameworkState.CHECKING,
    val api: Int? = null,
    val volume: Boolean = false,
    val doubleTap: Boolean = false,
    val nativeTap: Boolean = false,
    val seenTap: Boolean = false,
    val lastAction: String? = null,
)

/** The framework reports only targets of this module; never fabricate a handle. */
object XposedBridge {

    const val TAG = "VkenhBridge"

    @Volatile
    var service: XposedService? = null
        private set

    fun install() {
        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(svc: XposedService) {
                service = svc
                Log.i(TAG, "service bound; api=${svc.apiVersion}")
                dumpTargets()
            }

            override fun onServiceDied(svc: XposedService) {
                if (service === svc) service = null
                Log.w(TAG, "service died")
            }
        })
    }

    /** Waits briefly for the service binder, then returns it. */
    fun awaitService(timeoutMs: Long = 3000L): XposedService? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            service?.let { return it }
            Thread.sleep(100)
        }
        return service
    }

    fun dumpTargets(): List<HookedTarget> {
        val svc = service ?: return emptyList()
        val targets: List<HookedTarget> = runCatching { svc.runningTargets }.getOrDefault(emptyList())
        for (t in targets) {
            Log.i(TAG, "target pid=${t.pid} uid=${t.uid} name=${t.processName} state=${t.state} v=${t.loadedVersionCode}")
        }
        return targets
    }

    fun describe(): String {
        val svc = service ?: return "XposedService: unbound"
        val n = runCatching { svc.runningTargets.size }.getOrDefault(-1)
        return "XposedService: bound, running targets=$n"
    }

    fun systemTarget(): HookedTarget? = runCatching {
        service?.runningTargets?.firstOrNull {
            it.uid == 1000 && (it.processName == "system" || it.processName == "system_server")
        }
    }.getOrNull()

    /** Called on a worker. A marker left by a previous boot is not proof of injection. */
    internal fun status(context: Context): HookReport {
        val svc = awaitService(1500) ?: return HookReport(FrameworkState.DISCONNECTED)
        return runCatching {
            val api = svc.apiVersion
            val target = systemTarget() ?: return HookReport(FrameworkState.NOT_LOADED, api)
            val framework = when (target.state) {
                HookedTarget.State.UP_TO_DATE -> FrameworkState.LOADED
                HookedTarget.State.STALE -> FrameworkState.STALE
                HookedTarget.State.FAILED -> FrameworkState.FAILED
                else -> FrameworkState.STARTING
            }
            if (framework != FrameworkState.LOADED) return HookReport(framework, api)
            val info = ModuleConfig.hookStatus(context)
            if (info == null || info.getInt("pid", -1) != target.pid) return HookReport(FrameworkState.STARTING, api)
            HookReport(
                framework, api,
                volume = info.getBoolean("volume"),
                doubleTap = info.getBoolean("doubleTap"),
                nativeTap = info.getBoolean("nativeTap"),
                seenTap = info.getBoolean("seenTap"),
                lastAction = when (info.getString("outcome")) {
                    "sent" -> "已发送：${DoubleTapAction.fromId(info.getString("action")).label}"
                    "stock" -> "交由系统处理"
                    "failed" -> "动作执行失败"
                    else -> null
                },
            )
        }.getOrDefault(HookReport(FrameworkState.DISCONNECTED))
    }
}
