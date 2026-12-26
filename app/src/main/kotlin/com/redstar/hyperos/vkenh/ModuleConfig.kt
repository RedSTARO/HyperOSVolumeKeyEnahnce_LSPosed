package com.redstar.hyperos.vkenh

import android.content.Context
import android.net.Uri
import android.os.Bundle

/** Stable preference IDs; invalid or disabled selections stay with HyperOS. */
enum class DoubleTapAction(val id: String, val label: String) {
    NONE("none", "不接管"),
    CAMERA("camera", "相机"),
    FLASHLIGHT("flashlight", "手电筒"),
    PLAY_PAUSE("play_pause", "播放 / 暂停"),
    NEXT("next", "下一曲"),
    PREVIOUS("previous", "上一曲"),
    MUTE("mute", "静音切换"),
    CLEAR_NOTIFICATIONS("clear_notifications", "清除通知"),
    NOTIFICATION_PANEL("notification_panel", "通知面板");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: NONE
    }
}

/**
 * Shared state between the module UI and the hooked system_server process.
 *
 * State travels through [ModuleContentProvider] (our own app, restricted by UID)
 * because the platform Settings provider rejects the calling identity from system_server.
 */
object ModuleConfig {
    const val KEY_ENABLED = "enabled"
    const val KEY_VOL_SWITCH = "vol_switch"
    const val KEY_VOL_LONG_MS = "vol_long_ms"
    const val KEY_VOL_INVERT = "vol_invert"
    const val KEY_TRACK_HAPTICS = "track_haptics"
    const val KEY_FP_DTAP = "fp_dtap"
    const val KEY_FP_DTAP_ACTION = "fp_dtap_action"

    /** Keep the existing double-touch selection and its enable flag atomic. */
    fun setDoubleTap(context: Context, action: DoubleTapAction) {
        context.getSharedPreferences(ModuleContentProvider.PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_FP_DTAP, if (action == DoubleTapAction.NONE) 0 else 1)
            .putString(KEY_FP_DTAP_ACTION, action.id)
            .apply()
        notifyRefresh(context)
    }

    fun doubleTap(values: Bundle?): DoubleTapAction =
        if (values?.getInt(KEY_FP_DTAP) == 1) DoubleTapAction.fromId(values.getString(KEY_FP_DTAP_ACTION))
        else DoubleTapAction.NONE

    val providerUri: Uri = Uri.parse("content://${ModuleContentProvider.AUTHORITY}")
    val statusUri: Uri = providerUri.buildUpon().appendPath("runtime").build()

    private fun call(context: Context, method: String, arg: String? = null, extras: Bundle? = null): Bundle? =
        runCatching {
            context.contentResolver.call(providerUri, method, arg, extras)
        }.getOrNull()

    fun getInt(context: Context, key: String, def: Int): Int =
        call(context, "get_int", key)
            ?.takeIf { it.getBoolean("found") }
            ?.getInt("value")
            ?: def

    fun setInt(context: Context, key: String, value: Int) {
        call(context, "set_int", null, Bundle().apply {
            putString("key", key)
            putInt("value", value)
        })
    }

    fun isEnabled(context: Context): Boolean = getInt(context, KEY_ENABLED, 1) == 1

    /** One coherent read on the module worker, never on the input dispatcher. */
    fun snapshot(context: Context): Bundle? = call(context, "snapshot")

    fun report(context: Context, flags: Bundle): Boolean =
        call(context, "report", extras = flags)?.getBoolean("accepted") == true

    fun hookStatus(context: Context): Bundle? = call(context, "get_hook_active")

    fun notifyRefresh(context: Context) {
        context.contentResolver.notifyChange(providerUri, null, 0)
    }
}
