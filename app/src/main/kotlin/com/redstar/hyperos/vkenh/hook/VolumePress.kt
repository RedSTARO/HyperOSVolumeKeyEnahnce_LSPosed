package com.redstar.hyperos.vkenh.hook

/** One hardware press, shared by the input thread and the timeout handler. */
internal class VolumePress {
    data class Key(val code: Int, val device: Int, val downTime: Long)
    enum class Result { PASS, CONSUME, ADJUST, NEXT, PREVIOUS }

    private class Hold(val key: Key, val deadline: Long, val skip: Result) {
        var finished = false
    }

    private var held: Hold? = null

    @Synchronized
    fun begin(key: Key, delay: Int, next: Boolean, eligible: Boolean): Result {
        val current = held
        if (current?.key == key) return Result.CONSUME
        if (current != null && current.key.code != key.code) {
            // The other volume button starts a chord. Do not skip a track.
            current.finished = true
            return Result.PASS
        }
        held = null
        if (!eligible) return Result.PASS
        held = Hold(key, key.downTime + delay, if (next) Result.NEXT else Result.PREVIOUS)
        return Result.CONSUME
    }

    @Synchronized
    fun repeat(key: Key) = if (held?.key == key) Result.CONSUME else Result.PASS

    @Synchronized
    fun cancel() { held?.finished = true }

    @Synchronized
    fun timeout(key: Key, now: Long): Result {
        val hold = held ?: return Result.PASS
        if (hold.key != key || hold.finished || now < hold.deadline) return Result.PASS
        hold.finished = true
        return hold.skip
    }

    @Synchronized
    fun release(key: Key, now: Long, canceled: Boolean): Result {
        val hold = held ?: return Result.PASS
        if (hold.key != key) return Result.PASS
        held = null
        return when {
            hold.finished || canceled -> Result.CONSUME
            // The input event can beat the scheduled task when the worker is busy.
            now >= hold.deadline -> hold.skip
            else -> Result.ADJUST
        }
    }
}
