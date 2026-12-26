package com.redstar.hyperos.vkenh.hook

import android.content.Context
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Message
import android.os.SystemClock
import android.os.UserManager
import android.util.Log
import android.view.KeyEvent
import com.redstar.hyperos.vkenh.ModuleConfig
import com.redstar.hyperos.vkenh.hook.VolumePress.Result
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

/** libxposed 102. No UI, IPC, media or provider work on the policy input thread. */
class HyperKeysModule : XposedModule() {
    private val press = VolumePress()
    private var thread: HandlerThread? = null
    private lateinit var worker: Handler
    private var observer: ContentObserver? = null
    private var context: Context? = null
    @Volatile private var retired = false
    @Volatile private var settings: Bundle? = null
    @Volatile private var media: MediaKeys? = null
    @Volatile private var doubleTap: SideDoubleTap? = null
    @Volatile private var powerDown = false
    private var volumeInstalled = false
    private var doubleTapInstalled = false
    private var reported = false

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        install(param.classLoader)
    }

    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        super.onHotReloaded(param)
        if (!param.isSystemServer) return
        // The module loader does not see services.jar. Only a host loader may be
        // used, and onSystemServerStarting isn't replayed on a live update.
        val ctx = systemContext() ?: run {
            Log.e(TAG, "Missing system context")
            return
        }
        install(ctx.classLoader)
    }

    @Synchronized
    private fun install(loader: ClassLoader) {
        if (retired || thread != null) return
        val looperThread = HandlerThread("HyperKeys").apply { start() }
        thread = looperThread
        worker = Handler(looperThread.looper)
        volumeInstalled = runCatching {
            fun policyMethod(name: String) = Class.forName("com.android.server.policy.$name", false, loader)
                .getDeclaredMethod("interceptKeyBeforeQueueing", KeyEvent::class.java, Integer.TYPE)
            val method = runCatching { policyMethod("MiuiPhoneWindowManager") }
                .getOrElse { policyMethod("PhoneWindowManager") }
            Log.i(TAG, "installing ${method.declaringClass.simpleName}#${method.name}")
            hook(method).intercept { chain ->
                val event = chain.getArg(0) as? KeyEvent
                val consumed = !retired && event != null && when (event.keyCode) {
                    KeyEvent.KEYCODE_BUTTON_C -> doubleTap?.onXiaomiKey(event) == true
                    else -> handleVolumeKey(event)
                }
                // proceedWith changes the method receiver. Return the policy flags
                // directly instead of invoking PhoneWindowManager on an Integer.
                if (consumed) 0 else chain.proceed()
            }
            true
        }.getOrElse { Log.e(TAG, "Cannot hook volume policy", it); false }
        doubleTapInstalled = runCatching {
            // On lhasa the HAL has already recognized the double touch. Hook the
            // MIUI handler after its keyguard, setup and screen-touch checks, not
            // onPowerPressed or the under-display sensor's authentication paths.
            val handler = loader.loadClass("com.miui.server.input.MiuiFingerPrintTapListener\$H")
            val handle = handler.getDeclaredMethod("handleMessage", Message::class.java)
            hook(handle).intercept { chain ->
                val message = chain.getArg(0) as? Message
                val custom = !retired && message?.what == 1 && message.obj == "fingerprint_double_tap" &&
                    doubleTap?.onShortcut() == true
                if (custom) null else chain.proceed()
            }
            true
        }.getOrElse { Log.w(TAG, "MIUI side tap handler unavailable: $it"); false }
        Log.i(TAG, "installed: volume=$volumeInstalled doubleTap=$doubleTapInstalled")
        worker.post { setup() }
    }

    /** Release external registrations before libxposed retires this class loader. */
    @Synchronized
    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        retired = true
        press.cancel()
        val old = thread ?: return true
        worker.removeCallbacksAndMessages(null)
        observer?.let { runCatching { context?.contentResolver?.unregisterContentObserver(it) } }
        doubleTap?.close()
        media?.close()
        old.quitSafely()
        return true
    }

    private fun systemContext(): Context? = runCatching {
        val type = Class.forName("android.app.ActivityThread")
        val activityThread = type.getMethod("currentActivityThread").invoke(null)
        type.getMethod("getSystemContext").invoke(activityThread) as Context
    }.getOrNull()

    // On cold boot the framework isn't ready for provider or audio calls yet.
    // Keep keys entirely stock until a valid settings snapshot is available.
    private fun setup() {
        if (retired) return
        val ready = runCatching {
            val ctx = systemContext() ?: return@runCatching false
            if (ctx.getSystemService(UserManager::class.java)?.isUserUnlocked != true) return@runCatching false
            synchronized(this) {
                if (retired) return
                context = ctx
                if (observer == null) {
                    val listener = object : ContentObserver(worker) {
                        override fun onChange(selfChange: Boolean) { refresh() }
                    }
                    ctx.contentResolver.registerContentObserver(ModuleConfig.providerUri, false, listener)
                    observer = listener
                }
                if (media == null) {
                    val keys = MediaKeys(ctx, worker)
                    try {
                        keys.start()
                        media = keys
                    } catch (ex: Throwable) {
                        keys.close()
                        throw ex
                    }
                }
                if (doubleTap == null) {
                    val tap = SideDoubleTap(ctx, worker, checkNotNull(media), { settings }, ::reportStatus, doubleTapInstalled)
                    doubleTap = tap
                    tap.start()
                }
            }
            refresh()
        }.getOrElse { Log.w(TAG, "Waiting for system services: $it"); false }
        if (!retired && !ready) worker.postDelayed({ setup() }, 5000)
    }

    private fun refresh(): Boolean {
        val ctx = context ?: return false
        if (retired) return false
        val config = ModuleConfig.snapshot(ctx) ?: return false
        if (!config.switchTracks()) press.cancel()
        settings = config
        Log.i(TAG, "config: tracks=${config.switchTracks()} threshold=${config.delayMs()} inverted=${config.inverted()}")
        if (!reported) reportStatus()
        return reported
    }

    private fun reportStatus() {
        val ctx = context ?: return
        if (retired || settings == null) return
        reported = ModuleConfig.report(ctx, Bundle().apply {
            putBoolean("volume", volumeInstalled && media != null)
            doubleTap?.status(this)
        })
    }

    private fun Bundle.switchTracks() = getInt(ModuleConfig.KEY_ENABLED, 1) == 1 && getInt(ModuleConfig.KEY_VOL_SWITCH, 1) == 1
    private fun Bundle.delayMs() = getInt(ModuleConfig.KEY_VOL_LONG_MS, 500).coerceIn(300, 1200)
    private fun Bundle.inverted() = getInt(ModuleConfig.KEY_VOL_INVERT, 0) == 1
    private fun Bundle.trackHaptics() = getInt(ModuleConfig.KEY_TRACK_HAPTICS, 1) == 1

    private fun handleVolumeKey(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_POWER -> {
                powerDown = event.action == KeyEvent.ACTION_DOWN
                if (powerDown) press.cancel()
                return false
            }
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> Unit
            else -> return false
        }
        val config = settings ?: return false
        val keys = media ?: return false
        val key = VolumePress.Key(event.keyCode, event.deviceId, event.downTime)
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount > 0) return press.repeat(key) != Result.PASS
                val next = (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) xor config.inverted()
                val delay = config.delayMs()
                val eligible = !powerDown && !event.isCanceled && config.switchTracks() && keys.canSkip(next)
                if (press.begin(key, delay, next, eligible) == Result.PASS) return false
                worker.postAtTime({
                    execute(press.timeout(key, SystemClock.uptimeMillis()), key.code)
                }, key.downTime + delay)
                return true
            }
            KeyEvent.ACTION_UP -> {
                val result = press.release(key, event.eventTime, event.isCanceled)
                if (result == Result.PASS) return false
                if (result != Result.CONSUME) worker.post { execute(result, key.code) }
                return true
            }
            else -> return false
        }
    }

    private fun execute(result: Result, code: Int) {
        if (retired || result == Result.PASS || result == Result.CONSUME) return
        val keys = media ?: return
        runCatching {
            when (result) {
                Result.ADJUST -> keys.adjust(code)
                Result.NEXT, Result.PREVIOUS -> {
                    val next = result == Result.NEXT
                    if (settings?.switchTracks() == true && keys.canSkip(next)) {
                        val keyCode = if (next) KeyEvent.KEYCODE_MEDIA_NEXT else KeyEvent.KEYCODE_MEDIA_PREVIOUS
                        keys.dispatch(keyCode, settings?.trackHaptics() == true)
                    }
                }
                else -> Unit
            }
        }.onFailure { Log.e(TAG, "Volume action failed: $result", it) }
    }

    private companion object { const val TAG = "HyperKeys" }
}
