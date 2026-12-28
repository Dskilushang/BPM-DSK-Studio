package com.dskilushang.bpmdskstudio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class AutoFadeCurve(
    val nativeId: Int,
    val label: String,
    val shortLabel: String
) {
    LINEAR(0, "Linear", "LIN"),
    SMOOTH(1, "Smooth", "SMOOTH"),
    SHARP_CUT(2, "Sharp / Cut", "CUT"),
    CONSTANT_POWER(3, "Constant Power", "PWR"),
    S_CURVE(4, "S-Curve", "S-CRV");

    companion object {
        fun fromNativeId(id: Int): AutoFadeCurve =
            values().firstOrNull { it.nativeId == id } ?: CONSTANT_POWER
    }
}

internal enum class AutoFadeDirection(
    val nativeId: Int,
    val label: String,
    val shortLabel: String,
    val targetCrossfader: Float
) {
    A_TO_B(0, "A ▶ B", "A→B", 1f),
    B_TO_A(1, "B ▶ A", "B→A", 0f)
}

internal object DjConsoleMath {
    const val END_OF_TRACK_TOLERANCE_SECONDS = 0.05
    const val MIN_AUTO_FADE_SECONDS = 1f
    const val MAX_AUTO_FADE_SECONDS = 30f
    const val DEFAULT_AUTO_FADE_SECONDS = 8f

    fun isAtEndOfTrack(positionSeconds: Double, durationSeconds: Double, streamFinished: Boolean = false): Boolean {
        if (streamFinished) return true
        if (!durationSeconds.isFinite() || durationSeconds <= 0.0) return false
        val pos = if (positionSeconds.isFinite()) positionSeconds.coerceAtLeast(0.0) else 0.0
        val threshold = (durationSeconds - END_OF_TRACK_TOLERANCE_SECONDS).coerceAtLeast(0.0)
        return pos >= threshold
    }

    fun clampCuePosition(candidateSeconds: Double, durationSeconds: Double): Double {
        if (!durationSeconds.isFinite() || durationSeconds <= 0.0) return 0.0
        val maxCue = if (durationSeconds > END_OF_TRACK_TOLERANCE_SECONDS) {
            durationSeconds - END_OF_TRACK_TOLERANCE_SECONDS
        } else {
            0.0
        }
        val safeCandidate = if (candidateSeconds.isFinite()) candidateSeconds else 0.0
        return safeCandidate.coerceIn(0.0, maxCue)
    }

    fun clampAutoFadeDuration(seconds: Float): Float =
        if (seconds.isFinite()) seconds.coerceIn(MIN_AUTO_FADE_SECONDS, MAX_AUTO_FADE_SECONDS)
        else DEFAULT_AUTO_FADE_SECONDS

    fun evaluateFadeCurve(curve: AutoFadeCurve, crossfader: Float): Pair<Float, Float> {
        val x = if (crossfader.isFinite()) crossfader.coerceIn(0f, 1f) else 0.5f
        return when (curve) {
            AutoFadeCurve.LINEAR -> (1f - x) to x
            AutoFadeCurve.SMOOTH -> {
                val f = (0.5 * (1.0 - cos(PI * x))).toFloat()
                (1f - f) to f
            }
            AutoFadeCurve.SHARP_CUT -> {
                val k = 20.0
                val sigMin = 1.0 / (1.0 + exp(0.5 * k))
                val sigMax = 1.0 / (1.0 + exp(-0.5 * k))
                val sig = 1.0 / (1.0 + exp(-k * (x - 0.5)))
                val f = ((sig - sigMin) / (sigMax - sigMin)).toFloat().coerceIn(0f, 1f)
                (1f - f) to f
            }
            AutoFadeCurve.CONSTANT_POWER -> {
                val angle = x * (PI / 2.0)
                cos(angle).toFloat() to sin(angle).toFloat()
            }
            AutoFadeCurve.S_CURVE -> {
                val f = x * x * x * (x * (6f * x - 15f) + 10f)
                (1f - f) to f
            }
        }
    }

    fun equalPowerGains(crossfader: Float): Pair<Float, Float> =
        evaluateFadeCurve(AutoFadeCurve.CONSTANT_POWER, crossfader)

    fun formatDeckTime(seconds: Float): String {
        if (!seconds.isFinite() || seconds <= 0f) return "00:00"
        val total = seconds.toInt()
        return "%02d:%02d".format(total / 60, total % 60)
    }

    fun formatOptionalDuration(seconds: Double?): String {
        if (seconds == null || !seconds.isFinite() || seconds <= 0.0) return "--:--"
        val total = seconds.toInt()
        return "%02d:%02d".format(total / 60, total % 60)
    }

    fun formatOptionalBpm(bpm: Double?): String {
        if (bpm == null || !bpm.isFinite() || bpm <= 0.0) return "--"
        return "${bpm.roundToInt()} BPM"
    }

    fun formatDb(db: Float): String {
        val rounded = db.roundToInt()
        return when {
            rounded > 0 -> "+${rounded}dB"
            rounded < 0 -> "${rounded}dB"
            else -> "0dB"
        }
    }

    fun <T> moveItem(items: List<T>, index: Int, direction: Int): List<T> {
        if (index !in items.indices || items.size <= 1) return items
        val target = (index + direction.coerceIn(-1, 1)).coerceIn(0, items.lastIndex)
        if (target == index) return items
        val mutable = items.toMutableList()
        val moved = mutable.removeAt(index)
        mutable.add(target, moved)
        return mutable
    }
}
