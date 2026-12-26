package com.redstar.hyperos.vkenh.hook

import android.view.KeyEvent
import com.redstar.hyperos.vkenh.DoubleTapAction

/** A single Xiaomi BTN_C press is an already recognized double touch. */
internal class DoubleTapInput {
    data class Result(val consume: Boolean, val action: DoubleTapAction? = null)
    private data class Press(val time: Long, val action: DoubleTapAction)
    private val held = mutableMapOf<Int, Press>()

    @Synchronized
    fun remove(device: Int) { held.remove(device) }

    @Synchronized
    fun key(device: Int, downTime: Long, down: Boolean, repeat: Boolean, canceled: Boolean,
            useHandler: Boolean, selected: DoubleTapAction): Result {
        if (down && !repeat) {
            held.remove(device)
            if (useHandler || canceled || selected == DoubleTapAction.NONE) return PASS
            held[device] = Press(downTime, selected)
        }
        val press = held[device]?.takeIf { it.time == downTime } ?: return PASS
        if (down) return CONSUME
        held.remove(device)
        if (canceled || useHandler || selected != press.action) return CONSUME
        return Result(true, press.action)
    }

    companion object {
        private val PASS = Result(false)
        private val CONSUME = Result(true)

        fun matchesDevice(name: String, vendor: Int, product: Int) =
            name == "uinput-xiaomi" && vendor == 0x666 && product == 0x888

        fun matchesKey(code: Int, scan: Int) = code == KeyEvent.KEYCODE_BUTTON_C && scan == 306
    }
}
