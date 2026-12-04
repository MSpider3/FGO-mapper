package io.github.fgomapper.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.enums.GameServers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class LabelSize(val key: String) {
    S("S"),
    M("M"),
    L("L");

    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key } ?: M
    }
}

enum class RecordResolution(val key: String, val heightPx: Int?) {
    P720("720p", 720),
    P1080("1080p", 1080),
    NATIVE("native", null);

    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key } ?: P1080
    }
}

enum class RecordFps(val fps: Int) {
    FPS30(30),
    FPS60(60);

    companion object {
        fun fromInt(value: Int) = if (value == 60) FPS60 else FPS30
    }
}

/**
 * Overlay, detection and recording preferences backed by Android SharedPreferences and FGA's
 * [PrefsCore] (`minSimilarity`, `debugMode`). StateFlows notify live overlay and detector instances
 * without restarting the accessibility service.
 */
@Singleton
class MapperPrefs @Inject constructor(
    @ApplicationContext context: Context,
    val core: PrefsCore,
) {
    private val prefs: SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private val _bubbleSizeDp = MutableStateFlow(prefs.getInt(KEY_BUBBLE_SIZE, DEFAULT_BUBBLE_SIZE_DP).coerceIn(MIN_BUBBLE_SIZE_DP, MAX_BUBBLE_SIZE_DP))
    val bubbleSizeDp: StateFlow<Int> = _bubbleSizeDp.asStateFlow()

    private val _bubbleOpacity = MutableStateFlow(prefs.getFloat(KEY_BUBBLE_OPACITY, DEFAULT_BUBBLE_OPACITY).coerceIn(MIN_BUBBLE_OPACITY, 1f))
    val bubbleOpacity: StateFlow<Float> = _bubbleOpacity.asStateFlow()

    private val _labelSize = MutableStateFlow(LabelSize.fromKey(prefs.getString(KEY_LABEL_SIZE, null)))
    val labelSize: StateFlow<LabelSize> = _labelSize.asStateFlow()

    private val _showScreenPill = MutableStateFlow(prefs.getBoolean(KEY_SCREEN_PILL, true))
    val showScreenPill: StateFlow<Boolean> = _showScreenPill.asStateFlow()

    private val _minSimilarity = MutableStateFlow(core.minSimilarity.get().coerceIn(MIN_SIMILARITY_PCT, MAX_SIMILARITY_PCT))
    val minSimilarityPct: StateFlow<Int> = _minSimilarity.asStateFlow()

    private val _debugHighlights = MutableStateFlow(core.debugMode.get())
    val debugHighlights: StateFlow<Boolean> = _debugHighlights.asStateFlow()

    private val _recordResolution = MutableStateFlow(RecordResolution.fromKey(prefs.getString(KEY_RESOLUTION, null)))
    val recordResolution: StateFlow<RecordResolution> = _recordResolution.asStateFlow()

    private val _recordFps = MutableStateFlow(RecordFps.fromInt(prefs.getInt(KEY_FPS, 30)))
    val recordFps: StateFlow<RecordFps> = _recordFps.asStateFlow()

    private val _recordBitrateMbps = MutableStateFlow(prefs.getInt(KEY_BITRATE_MBPS, DEFAULT_BITRATE_MBPS).coerceIn(MIN_BITRATE_MBPS, MAX_BITRATE_MBPS))
    val recordBitrateMbps: StateFlow<Int> = _recordBitrateMbps.asStateFlow()

    private val _recordAudio = MutableStateFlow(prefs.getBoolean(KEY_AUDIO, true))
    val recordAudio: StateFlow<Boolean> = _recordAudio.asStateFlow()

    private val _serverOverride = MutableStateFlow(prefs.getString(KEY_SERVER, null)?.let(GameServers::deserialize))
    val serverOverride: StateFlow<GameServer?> = _serverOverride.asStateFlow()

    fun setBubbleSizeDp(dp: Int) {
        val clamped = dp.coerceIn(MIN_BUBBLE_SIZE_DP, MAX_BUBBLE_SIZE_DP)
        prefs.edit { putInt(KEY_BUBBLE_SIZE, clamped) }
        _bubbleSizeDp.value = clamped
    }

    fun setBubbleOpacity(alpha: Float) {
        val clamped = alpha.coerceIn(MIN_BUBBLE_OPACITY, 1f)
        prefs.edit { putFloat(KEY_BUBBLE_OPACITY, clamped) }
        _bubbleOpacity.value = clamped
    }

    fun setLabelSize(size: LabelSize) {
        prefs.edit { putString(KEY_LABEL_SIZE, size.key) }
        _labelSize.value = size
    }

    fun setShowScreenPill(show: Boolean) {
        prefs.edit { putBoolean(KEY_SCREEN_PILL, show) }
        _showScreenPill.value = show
    }

    fun setMinSimilarityPct(pct: Int) {
        val clamped = pct.coerceIn(MIN_SIMILARITY_PCT, MAX_SIMILARITY_PCT)
        core.minSimilarity.set(clamped)
        _minSimilarity.value = clamped
    }

    fun setDebugHighlights(enabled: Boolean) {
        core.debugMode.set(enabled)
        _debugHighlights.value = enabled
    }

    fun setRecordResolution(res: RecordResolution) {
        prefs.edit { putString(KEY_RESOLUTION, res.key) }
        _recordResolution.value = res
    }

    fun setRecordFps(fps: RecordFps) {
        prefs.edit { putInt(KEY_FPS, fps.fps) }
        _recordFps.value = fps
    }

    fun setRecordBitrateMbps(mbps: Int) {
        val clamped = mbps.coerceIn(MIN_BITRATE_MBPS, MAX_BITRATE_MBPS)
        prefs.edit { putInt(KEY_BITRATE_MBPS, clamped) }
        _recordBitrateMbps.value = clamped
    }

    fun setRecordAudio(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_AUDIO, enabled) }
        _recordAudio.value = enabled
    }

    fun setServerOverride(server: GameServer?) {
        prefs.edit { putString(KEY_SERVER, server?.serialize()) }
        _serverOverride.value = server
    }

    /** Current recording parameters snapshot for [io.github.fgomapper.record.Recording]. */
    fun recordingConfig() = RecordingSettings(
        heightPx = _recordResolution.value.heightPx,
        fps = _recordFps.value.fps,
        bitrateBps = _recordBitrateMbps.value * 1_000_000,
        audioEnabled = _recordAudio.value,
    )

    companion object {
        private const val FILE = "fgomapper_settings"
        private const val KEY_BUBBLE_SIZE = "bubble_size_dp"
        private const val KEY_BUBBLE_OPACITY = "bubble_opacity"
        private const val KEY_LABEL_SIZE = "label_size"
        private const val KEY_SCREEN_PILL = "show_screen_pill"
        private const val KEY_RESOLUTION = "record_resolution"
        private const val KEY_FPS = "record_fps"
        private const val KEY_BITRATE_MBPS = "record_bitrate_mbps"
        private const val KEY_AUDIO = "record_audio"
        private const val KEY_SERVER = "server_override"

        const val MIN_BUBBLE_SIZE_DP = 40
        const val MAX_BUBBLE_SIZE_DP = 72
        const val DEFAULT_BUBBLE_SIZE_DP = 48
        const val MIN_BUBBLE_OPACITY = 0.25f
        const val DEFAULT_BUBBLE_OPACITY = 0.55f
        const val MIN_SIMILARITY_PCT = 70
        const val MAX_SIMILARITY_PCT = 95
        const val MIN_BITRATE_MBPS = 4
        const val MAX_BITRATE_MBPS = 20
        const val DEFAULT_BITRATE_MBPS = 8
    }
}

data class RecordingSettings(
    val heightPx: Int?,
    val fps: Int,
    val bitrateBps: Int,
    val audioEnabled: Boolean,
)
