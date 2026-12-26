package com.redstar.hyperos.vkenh.hook

import android.app.KeyguardManager
import android.content.Context
import android.database.ContentObserver
import android.hardware.input.InputManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import com.redstar.hyperos.vkenh.DoubleTapAction
import com.redstar.hyperos.vkenh.ModuleConfig

/** Handle only double touches recognized by HyperOS, independently of volume keys. */
internal class SideDoubleTap(
    private val context: Context,
    private val worker: Handler,
    private val media: MediaKeys,
    private val config: () -> Bundle?,
    private val report: () -> Unit,
    private val hasHandler: Boolean,
) : InputManager.InputDeviceListener {
    private val input = context.getSystemService(InputManager::class.java)
    private val fallback = DoubleTapInput()
    @Volatile private var devices = emptySet<Int>()
    @Volatile private var nativeTap = true
    @Volatile private var closed = false
    private var lastTime = 0L
    private var lastAction = DoubleTapAction.NONE
    private var outcome: String? = null
    private val observer = object : ContentObserver(worker) {
        override fun onChange(selfChange: Boolean) = readSystemSetting()
    }

    fun start() {
        runCatching {
            context.contentResolver.registerContentObserver(Settings.System.getUriFor(SETTING), false, observer)
        }.onFailure { Log.w(TAG, "Cannot observe fingerprint double tap", it) }
        readSystemSetting()
        runCatching {
            input?.registerInputDeviceListener(this, worker)
            updateDevices()
        }.onFailure { Log.w(TAG, "Cannot watch Xiaomi shortcut input", it) }
    }

    fun close() {
        closed = true
        runCatching { input?.unregisterInputDeviceListener(this) }
        runCatching { context.contentResolver.unregisterContentObserver(observer) }
    }

    private fun readSystemSetting() {
        if (closed) return
        val value = runCatching { Settings.System.getString(context.contentResolver, SETTING) }.getOrElse { return }
        nativeTap = !value.isNullOrBlank() && value != "none"
        report()
    }

    override fun onInputDeviceAdded(deviceId: Int) = updateDevices()
    override fun onInputDeviceChanged(deviceId: Int) = updateDevices()
    override fun onInputDeviceRemoved(deviceId: Int) {
        fallback.remove(deviceId)
        updateDevices()
    }

    private fun updateDevices() {
        val manager = input ?: return
        if (closed) return
        runCatching {
            val current = manager.inputDeviceIds.filter { id ->
                val d = manager.getInputDevice(id) ?: return@filter false
                DoubleTapInput.matchesDevice(d.name, d.vendorId, d.productId)
            }.toSet()
            if (current != devices) {
                devices = current
                report()
            }
        }.onFailure { Log.w(TAG, "Cannot identify Xiaomi shortcut input", it) }
    }

    fun status(out: Bundle) {
        out.putBoolean("nativeTap", nativeTap)
        out.putBoolean("doubleTap", hasHandler || devices.isNotEmpty())
        out.putBoolean("seenTap", outcome != null)
        if (outcome != null) out.putString("event", "DOUBLE_TAP")
        out.putLong("eventAt", lastTime)
        out.putString("outcome", outcome)
        out.putString("action", lastAction.takeUnless { it == DoubleTapAction.NONE }?.id)
    }

    private fun selection(): DoubleTapAction {
        val settings = config() ?: return DoubleTapAction.NONE
        if (closed || settings.getInt(ModuleConfig.KEY_ENABLED, 1) != 1) return DoubleTapAction.NONE
        return ModuleConfig.doubleTap(settings)
    }

    /** Prefer MIUI's own shortcut after its keyguard and touch-conflict checks. */
    fun onShortcut(): Boolean {
        if (closed) return false
        val action = selection()
        return post(action) && action != DoubleTapAction.NONE
    }

    /** Some builds still emit the dedicated double touch with no native shortcut set. */
    fun onXiaomiKey(event: KeyEvent): Boolean {
        if (closed || event.deviceId !in devices || !DoubleTapInput.matchesKey(event.keyCode, event.scanCode)) return false
        val down = event.action == KeyEvent.ACTION_DOWN
        if (!down && event.action != KeyEvent.ACTION_UP) return false
        val result = fallback.key(event.deviceId, event.downTime, down, event.repeatCount > 0,
            event.isCanceled, hasHandler && nativeTap, selection())
        result.action?.let { post(it) }
        return result.consume
    }

    private fun post(action: DoubleTapAction) = worker.post {
        if (closed) return@post
        runCatching {
            if (context.getSystemService(PowerManager::class.java)?.isInteractive != true ||
                context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false) return@post
            if (Class.forName("android.app.ActivityManager").getMethod("getCurrentUser").invoke(null) != 0) return@post
            if (Settings.Secure.getInt(context.contentResolver, "user_setup_complete", 0) != 1) return@post
            val now = SystemClock.elapsedRealtime()
            if (outcome != null && now - lastTime < 220) return@post
            if (closed || selection() != action) return@post
            lastTime = now
            lastAction = action
            outcome = if (action == DoubleTapAction.NONE) "stock" else runCatching {
                perform(action)
                "sent"
            }.getOrElse { Log.e(TAG, "Double tap action failed: $action", it); "failed" }
            Log.i(TAG, "fingerprint double tap: action=${action.id} outcome=$outcome")
            report()
        }.onFailure { Log.e(TAG, "Cannot handle fingerprint double tap", it) }
    }

    private fun perform(action: DoubleTapAction) {
        val haptics = config()?.getInt(ModuleConfig.KEY_TRACK_HAPTICS, 1) == 1
        when (action) {
            DoubleTapAction.NONE -> return
            DoubleTapAction.PLAY_PAUSE -> media.dispatch(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, false)
            DoubleTapAction.NEXT -> media.dispatch(KeyEvent.KEYCODE_MEDIA_NEXT, haptics)
            DoubleTapAction.PREVIOUS -> media.dispatch(KeyEvent.KEYCODE_MEDIA_PREVIOUS, haptics)
            DoubleTapAction.CAMERA -> shortcut("launch_camera")
            DoubleTapAction.FLASHLIGHT -> shortcut("turn_on_torch")
            DoubleTapAction.MUTE -> shortcut("mute")
            DoubleTapAction.NOTIFICATION_PANEL -> shortcut("launch_notification_center")
            DoubleTapAction.CLEAR_NOTIFICATIONS -> clearNotifications()
        }
    }

    private fun shortcut(name: String) {
        val type = context.classLoader.loadClass("com.miui.server.input.util.ShortCutActionsUtils")
        val instance = type.getMethod("getInstance", Context::class.java).invoke(null, context)
        val method = type.getMethod("triggerFunction", String::class.java, String::class.java, Bundle::class.java, java.lang.Boolean.TYPE)
        check(method.invoke(instance, name, SETTING, null, false) == true) { "HyperOS declined $name" }
    }

    private fun clearNotifications() {
        val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
            .invoke(null, "statusbar") as IBinder
        val type = Class.forName("com.android.internal.statusbar.IStatusBarService")
        val service = Class.forName("${type.name}\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        type.getMethod("onClearAllNotifications", Integer.TYPE).invoke(service, 0)
    }

    private companion object {
        const val TAG = "HyperKeys"
        const val SETTING = "fingerprint_double_tap"
    }
}
