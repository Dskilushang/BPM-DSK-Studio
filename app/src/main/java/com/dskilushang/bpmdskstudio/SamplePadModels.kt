package com.dskilushang.bpmdskstudio

import java.util.Locale
import kotlin.math.abs
import kotlin.math.tanh

enum class SampleTriggerMode(
    val nativeId: Int,
    val label: String,
    val shortLabel: String
) {
    ONE_SHOT(0, "One Shot", "1-SH"),
    HOLD(1, "Hold", "HOLD"),
    LOOP(2, "Loop", "LOOP");

    fun next(): SampleTriggerMode {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromNativeId(id: Int): SampleTriggerMode =
            values().firstOrNull { it.nativeId == id } ?: ONE_SHOT
    }
}

enum class SamplePadVisualState {
    EMPTY,
    LOADING,
    UNAVAILABLE,
    READY,
    PLAYING
}

data class SamplePadConfig(
    val padIndex: Int,
    val uri: String? = null,
    val title: String = "",
    val fileName: String = "",
    val volume: Float = 0.85f,
    val triggerMode: SampleTriggerMode = SampleTriggerMode.ONE_SHOT,
    val durationSeconds: Double? = null,
    val available: Boolean = true,
    val loadedInEngine: Boolean = false,
    val loading: Boolean = false,
    val playing: Boolean = false
) {
    val hasAssignedSample: Boolean
        get() = !uri.isNullOrBlank()

    fun displayName(): String = when {
        title.isNotBlank() -> title
        fileName.isNotBlank() -> fileName.substringBeforeLast('.').ifBlank { fileName }
        else -> "Vide"
    }

    fun visualState(): SamplePadVisualState = when {
        loading -> SamplePadVisualState.LOADING
        !hasAssignedSample -> SamplePadVisualState.EMPTY
        !available -> SamplePadVisualState.UNAVAILABLE
        playing -> SamplePadVisualState.PLAYING
        else -> SamplePadVisualState.READY
    }
}

internal object SamplePadEngineMath {
    const val PAD_COUNT = 9
    const val DEFAULT_PAD_VOLUME = 0.85f
    const val SOFT_CLIP_THRESHOLD = 0.85f
    const val SOFT_CLIP_HEADROOM = 0.15f

    fun createDefaultPads(): List<SamplePadConfig> =
        List(PAD_COUNT) { idx -> SamplePadConfig(padIndex = idx) }

    fun clampVolume(volume: Float): Float =
        if (volume.isFinite()) volume.coerceIn(0f, 1f) else DEFAULT_PAD_VOLUME

    fun decodePlayingMask(mask: Int): List<Boolean> =
        List(PAD_COUNT) { idx -> (mask and (1 shl idx)) != 0 }

    fun softClipMasterSample(x: Float): Float {
        if (!x.isFinite()) return 0f
        val absX = abs(x)
        if (absX <= SOFT_CLIP_THRESHOLD) return x
        val excess = ((absX - SOFT_CLIP_THRESHOLD) / SOFT_CLIP_HEADROOM).toDouble()
        val limited = SOFT_CLIP_THRESHOLD + SOFT_CLIP_HEADROOM * tanh(excess).toFloat()
        return if (x < 0f) -limited else limited
    }
}

internal object SamplePadJsonCodec {
    fun encode(pads: List<SamplePadConfig>): String {
        val normalized = normalize(pads)
        val sb = StringBuilder(512)
        sb.append("[\n")
        normalized.forEachIndexed { idx, pad ->
            sb.append("  {\n")
            sb.append("    \"padIndex\": ").append(pad.padIndex).append(",\n")
            sb.append("    \"uri\": ").append(if (pad.uri.isNullOrBlank()) "null" else PlaylistJsonCodec.quote(pad.uri)).append(",\n")
            sb.append("    \"title\": ").append(PlaylistJsonCodec.quote(pad.title)).append(",\n")
            sb.append("    \"fileName\": ").append(PlaylistJsonCodec.quote(pad.fileName)).append(",\n")
            sb.append("    \"volume\": ").append(String.format(Locale.US, "%.4f", SamplePadEngineMath.clampVolume(pad.volume))).append(",\n")
            sb.append("    \"triggerMode\": ").append(pad.triggerMode.nativeId).append(",\n")
            val durStr = if (pad.durationSeconds != null && pad.durationSeconds.isFinite() && pad.durationSeconds > 0.0) {
                String.format(Locale.US, "%.3f", pad.durationSeconds)
            } else {
                "null"
            }
            sb.append("    \"durationSeconds\": ").append(durStr).append('\n')
            sb.append("  }")
            if (idx < normalized.lastIndex) sb.append(',')
            sb.append('\n')
        }
        sb.append("]\n")
        return sb.toString()
    }

    fun decode(json: String): List<SamplePadConfig> {
        val defaults = SamplePadEngineMath.createDefaultPads().toMutableList()
        if (json.isBlank()) return defaults
        val parsed = MiniJsonParser(json).parseValue() as? List<*> ?: return defaults
        for (item in parsed) {
            val obj = item as? Map<*, *> ?: continue
            val idx = (obj["padIndex"] as? Number)?.toInt() ?: continue
            if (idx !in 0 until SamplePadEngineMath.PAD_COUNT) continue
            val uri = (obj["uri"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            val title = (obj["title"] as? String)?.trim().orEmpty()
            val fileName = (obj["fileName"] as? String)?.trim().orEmpty()
            val vol = (obj["volume"] as? Number)?.toFloat()?.let { SamplePadEngineMath.clampVolume(it) }
                ?: SamplePadEngineMath.DEFAULT_PAD_VOLUME
            val mode = SampleTriggerMode.fromNativeId((obj["triggerMode"] as? Number)?.toInt() ?: 0)
            val dur = (obj["durationSeconds"] as? Number)?.toDouble()?.takeIf { it.isFinite() && it > 0.0 }
            defaults[idx] = SamplePadConfig(
                padIndex = idx,
                uri = uri,
                title = title,
                fileName = fileName,
                volume = vol,
                triggerMode = mode,
                durationSeconds = dur,
                available = true,
                loadedInEngine = false,
                loading = false,
                playing = false
            )
        }
        return defaults
    }

    fun normalize(pads: List<SamplePadConfig>): List<SamplePadConfig> {
        val byIndex = pads.associateBy { it.padIndex }
        return List(SamplePadEngineMath.PAD_COUNT) { idx ->
            byIndex[idx]?.copy(padIndex = idx, volume = SamplePadEngineMath.clampVolume(byIndex[idx]!!.volume))
                ?: SamplePadConfig(padIndex = idx)
        }
    }
}
