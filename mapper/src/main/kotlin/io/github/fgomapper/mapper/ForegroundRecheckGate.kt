package io.github.fgomapper.mapper

/**
 * Coalesces and rate-limits background foreground-window rechecks triggered when a key press
 * arrives while FGO appears off-screen, so `onKeyEvent` can schedule a recheck off its call
 * stack without blocking on Binder IPC during normal typing in other apps. Main thread only.
 */
class ForegroundRecheckGate(private val cooldownMs: Long = 250L) {
    private var pending = false
    private var lastCompletedMs = Long.MIN_VALUE

    /** True if a new async recheck should be posted now; stays false until [completed] runs. */
    fun request(nowMs: Long): Boolean {
        if (pending) return false
        if (lastCompletedMs != Long.MIN_VALUE && nowMs - lastCompletedMs < cooldownMs) return false
        pending = true
        return true
    }

    /** Marks the posted recheck finished at [nowMs] so subsequent checks observe the cooldown. */
    fun completed(nowMs: Long) {
        pending = false
        lastCompletedMs = nowMs
    }

    /** Clears pending state when the service detaches or pending callbacks are cancelled. */
    fun reset() {
        pending = false
    }
}
