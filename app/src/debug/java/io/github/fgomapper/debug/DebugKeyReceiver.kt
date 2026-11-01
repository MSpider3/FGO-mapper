package io.github.fgomapper.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import io.github.fgomapper.input.KeyRouter
import io.github.fgomapper.mapper.KeyChord
import timber.log.Timber

/**
 * Debug builds only. `adb shell input keyevent` never reaches accessibility key filters, so this
 * feeds a synthetic DOWN + UP into [KeyRouter.onKeyEvent], the same entry `onKeyEvent` uses:
 * gate (FGO foreground, IME, pause), keymap, worker, classify, gesture.
 *
 * `--es key SHIFT+1` (keymap chord spelling) or `--ei code <KeyEvent keycode>`.
 * `--ei repeat N` holds the key: after the DOWN come N repeat DOWNs (repeatCount 1..N, same
 * downTime) every `--ei interval_ms M` (default 50), then the UP, like a held physical key.
 * `--es keys "1 2 3"` presses each chord in turn, `--ei gap_ms G` apart (default 80): fast typing,
 * which separate broadcasts (~0.7 s each) can't reproduce.
 */
class DebugKeyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val keys = intent.getStringExtra("keys")
        if (keys != null) {
            val gap = intent.getIntExtra("gap_ms", 80).coerceAtLeast(1).toLong()
            val main = Handler(Looper.getMainLooper())
            keys.split(' ').filter { it.isNotBlank() }.forEachIndexed { i, key ->
                main.postDelayed({ onReceive(context, Intent(intent).apply { removeExtra("keys"); putExtra("key", key) }) }, i * gap)
            }
            return
        }
        val chord = intent.getStringExtra("key")?.let { KeyChord.parse(it) }
        val code = when {
            chord != null -> KeyEvent.keyCodeFromString("KEYCODE_${chord.key}")
            else -> intent.getIntExtra("code", KeyEvent.KEYCODE_UNKNOWN)
        }
        val router = KeyRouter.active
        if (code == KeyEvent.KEYCODE_UNKNOWN || router == null) {
            Timber.tag("FgoMapper/DebugKey").w("ignored: code=%d router=%s", code, router != null)
            return
        }
        var meta = 0
        if (chord?.ctrl == true) meta = meta or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        if (chord?.shift == true) meta = meta or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        if (chord?.alt == true) meta = meta or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        if (chord?.meta == true) meta = meta or KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON
        val repeats = intent.getIntExtra("repeat", 0).coerceAtLeast(0)
        val interval = intent.getIntExtra("interval_ms", 50).coerceAtLeast(1).toLong()
        val downTime = SystemClock.uptimeMillis()
        fun event(action: Int, repeat: Int) = KeyEvent(
            downTime, SystemClock.uptimeMillis(), action, code, repeat, meta,
            KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD,
        )
        // onReceive runs on the main thread, where KeyRouter expects its key events; the held
        // events are posted there too, never slept on.
        val consumed = router.onKeyEvent(event(KeyEvent.ACTION_DOWN, 0))
        Timber.tag("FgoMapper/DebugKey").i("%s consumed=%s repeat=%d", KeyEvent.keyCodeToString(code), consumed, repeats)
        val main = Handler(Looper.getMainLooper())
        for (i in 1..repeats) main.postDelayed({ router.onKeyEvent(event(KeyEvent.ACTION_DOWN, i)) }, i * interval)
        main.postDelayed({ router.onKeyEvent(event(KeyEvent.ACTION_UP, 0)) }, repeats * interval)
    }
}
