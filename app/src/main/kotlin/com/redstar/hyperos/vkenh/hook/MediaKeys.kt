package com.redstar.hyperos.vkenh.hook

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import java.util.concurrent.Executor

/** Watch the system's actual media-button recipient off the input thread. */
internal class MediaKeys(private val context: Context, private val handler: Handler) {
    private val audio = context.getSystemService(AudioManager::class.java)!!
    private val sessions = context.getSystemService(MediaSessionManager::class.java)!!
    private val executor = Executor { handler.post(it) }
    private var controller: MediaController? = null
    private var callback: MediaController.Callback? = null
    @Volatile private var actions = 0L
    @Volatile private var normalMode = false
    @Volatile private var closed = false

    private val modeChanged = AudioManager.OnModeChangedListener {
        normalMode = it == AudioManager.MODE_NORMAL
    }
    private val sessionChanged = MediaSessionManager.OnMediaKeyEventSessionChangedListener { _, _ ->
        if (!closed) updateSession()
    }

    fun start() {
        audio.addOnModeChangedListener(executor, modeChanged)
        normalMode = audio.mode == AudioManager.MODE_NORMAL
        sessions.addOnMediaKeyEventSessionChangedListener(executor, sessionChanged)
        updateSession()
    }

    @Synchronized
    private fun updateSession() {
        if (closed) return
        runCatching {
            // HyperOS can deliver a stale (including null) callback after the
            // initial query. Resolve the current target, not the callback payload.
            val token = sessions.mediaKeyEventSession
            if (token == null || controller?.sessionToken != token) watch(token)
        }.onFailure { Log.w(TAG, "Cannot refresh media recipient", it) }
    }

    private fun watch(token: MediaSession.Token?) {
        actions = 0L
        detach()
        if (token == null) return
        runCatching {
            val current = MediaController(context, token)
            val events = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    if (controller !== current || closed) return
                    actions = if (state?.state == PlaybackState.STATE_PLAYING) state.actions else 0L
                }

                override fun onSessionDestroyed() {
                    if (controller === current) actions = 0L
                }
            }
            controller = current
            callback = events
            current.registerCallback(events, handler)
            events.onPlaybackStateChanged(current.playbackState)
        }.onFailure { Log.w(TAG, "Cannot monitor media recipient", it) }
    }

    private fun detach() {
        val old = controller
        controller = null
        callback?.let { runCatching { old?.unregisterCallback(it) } }
        callback = null
    }

    @Synchronized
    fun close() {
        closed = true
        actions = 0L
        detach()
        runCatching { sessions.removeOnMediaKeyEventSessionChangedListener(sessionChanged) }
        runCatching { audio.removeOnModeChangedListener(modeChanged) }
    }

    fun canSkip(next: Boolean): Boolean {
        val action = if (next) PlaybackState.ACTION_SKIP_TO_NEXT else PlaybackState.ACTION_SKIP_TO_PREVIOUS
        return !closed && normalMode && (actions and action) != 0L
    }

    /** Send the complete click. Some players don't act on a lone DOWN. */
    fun dispatch(code: Int, trackHaptics: Boolean) {
        if (closed) return
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0)
        audio.dispatchMediaKeyEvent(down)
        audio.dispatchMediaKeyEvent(KeyEvent.changeAction(down, KeyEvent.ACTION_UP))
        Log.i(TAG, "media click code=$code (down + up)")
        if (trackHaptics && (code == KeyEvent.KEYCODE_MEDIA_NEXT || code == KeyEvent.KEYCODE_MEDIA_PREVIOUS)) {
            runCatching { tick() }.onFailure { Log.w(TAG, "Track feedback unavailable", it) }
        }
    }

    private fun tick() {
        if (Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return
        val motor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        } ?: return
        if (!motor.hasVibrator()) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            // Android supplies a fallback if the device has no tuned TICK.
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            @Suppress("DEPRECATION")
            motor.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK), attributes)
            return
        }
        // lhasa supports the HAL's tuned TICK, but not composition primitives.
        val effect = when {
            motor.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK) ->
                VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.45f).compose()
            motor.areAllEffectsSupported(VibrationEffect.EFFECT_TICK) == Vibrator.VIBRATION_EFFECT_SUPPORT_YES ->
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            motor.hasAmplitudeControl() -> VibrationEffect.createOneShot(9, 60)
            else -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        }
        motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK))
    }

    // Don't re-inject into InputManager: that would recursively start another hold.
    // Use the same MediaSessionLegacyHelper as PhoneWindowManager on screen-off.
    private val volumeDispatcher by lazy {
        runCatching {
            val helper = Class.forName("android.media.session.MediaSessionLegacyHelper")
            val instance = helper.getMethod("getHelper", Context::class.java).invoke(null, context)
            val method = helper.getMethod(
                "sendVolumeKeyEvent", KeyEvent::class.java, Integer.TYPE, java.lang.Boolean.TYPE,
            )
            instance to method
        }.getOrNull()
    }

    fun adjust(code: Int) {
        val dispatcher = volumeDispatcher
        if (dispatcher != null) {
            val musicOnly = context.getSystemService(PowerManager::class.java)?.isInteractive == false
            val down = KeyEvent(KeyEvent.ACTION_DOWN, code)
            for (event in listOf(down, KeyEvent.changeAction(down, KeyEvent.ACTION_UP))) {
                dispatcher.second.invoke(dispatcher.first, event, AudioManager.USE_DEFAULT_STREAM_TYPE, musicOnly)
            }
        } else {
            val direction = if (code == KeyEvent.KEYCODE_VOLUME_UP) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            audio.adjustVolume(direction, AudioManager.FLAG_SHOW_UI)
        }
    }

    private companion object { const val TAG = "HyperKeys" }
}
