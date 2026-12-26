package com.redstar.hyperos.vkenh

import android.app.Application

/**
 * Registers the libxposed service listener for the whole app process so the
 * provider/UI can reach the framework service even when no activity is up.
 */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        XposedBridge.install()
    }
}