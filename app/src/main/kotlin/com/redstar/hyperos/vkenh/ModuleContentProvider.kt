package com.redstar.hyperos.vkenh

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import android.util.Log
import io.github.libxposed.service.HookedTarget

/**
 * Small in-app key/value provider used to exchange state between the module UI and the
 * hooked system_server process. Only the module app edits settings; ADB diagnostics
 * are read-only. No exported calls control LSPosed or execute actions.
 */
class ModuleContentProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        // Retire obsolete module preferences without changing the user's double tap.
        val prefs = context?.getSharedPreferences(PREFS, 0) ?: return false
        val obsolete = prefs.all.keys.filter {
            it.startsWith("fp_") && it != ModuleConfig.KEY_FP_DTAP && it != ModuleConfig.KEY_FP_DTAP_ACTION
        }
        if (obsolete.isNotEmpty()) {
            val edit = prefs.edit()
            obsolete.forEach(edit::remove)
            edit.apply()
        }
        return true
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?,
    ): Int = 0

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val context = context ?: return null
        val caller = Binder.getCallingUid()
        val own = caller == Process.myUid()
        val system = caller == Process.SYSTEM_UID
        if (!own && !system && caller != 0 && caller != Process.SHELL_UID) throw SecurityException("Not a module client")
        if (method == "set_int" && !own) throw SecurityException("Read only")
        if (method == "report" && !system) throw SecurityException("System only")
        val prefs = context.getSharedPreferences(PREFS, 0)
        return when (method) {
            "snapshot" -> Bundle().apply {
                for ((key, value) in prefs.all) {
                    when (value) {
                        is Int -> putInt(key, value)
                        is String -> putString(key, value)
                    }
                }
            }
            "get_string" -> Bundle().apply {
                val key = arg ?: ""
                putBoolean("found", prefs.contains(key))
                putString("value", prefs.getString(key, ""))
            }
            "get_int" -> Bundle().apply {
                val key = arg ?: ""
                putBoolean("found", prefs.contains(key))
                putInt("value", prefs.getInt(key, 0))
            }
            "set_int" -> {
                val key = extras?.getString("key") ?: return null
                val value = extras.getInt("value")
                prefs.edit().putInt(key, value).apply()
                Bundle().apply { putInt("value", value) }
            }
            "report" -> {
                val report = extras ?: return null
                val state = context.getSharedPreferences(STATUS, 0).edit().clear()
                state.putInt("pid", Binder.getCallingPid())
                for (key in FEATURES) state.putBoolean(key, report.getBoolean(key))
                for (key in DETAILS) state.putString(key, report.getString(key))
                state.putLong("eventAt", report.getLong("eventAt"))
                state.apply()
                context.contentResolver.notifyChange(ModuleConfig.statusUri, null, 0)
                Bundle().apply { putBoolean("accepted", true) }
            }
            "get_hook_active" -> Bundle().apply {
                val state = context.getSharedPreferences(STATUS, 0)
                val pid = state.getInt("pid", -1)
                val current = XposedBridge.systemTarget()?.let {
                    it.pid == pid && it.state == HookedTarget.State.UP_TO_DATE
                } == true
                putInt("pid", pid)
                for (key in FEATURES) putBoolean(key, current && state.getBoolean(key, false))
                if (current) {
                    for (key in DETAILS) putString(key, state.getString(key, null))
                    putLong("eventAt", state.getLong("eventAt", 0L))
                }
                putInt("value", if (getBoolean("volume")) 1 else 0)
            }
            "list_targets" -> Bundle().apply {
                putString("value", XposedBridge.describe())
                for (t in XposedBridge.dumpTargets()) {
                    Log.i("VkenhProvider", "target pid=${t.pid} uid=${t.uid} name=${t.processName} state=${t.state}")
                }
            }
            else -> null
        }
    }

    companion object {
        const val AUTHORITY = "com.redstar.hyperos.vkenh.provider"
        const val PREFS = "module_config"
        private const val STATUS = "runtime_status"
        private val FEATURES = listOf("volume", "doubleTap", "seenTap", "nativeTap")
        private val DETAILS = listOf("event", "outcome", "action")
    }
}
