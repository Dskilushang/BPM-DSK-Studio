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

    const val PITCH_RANGE_PERCENT = 16f
    const val EXTENDED_MIN_PITCH_PERCENT = -50f
    const val EXTENDED_MAX_PITCH_PERCENT = 100f
    const val PITCH_BEND_PERCENT = 4f
    const val MIN_BEAT_SYNC_CONFIDENCE = 0.35

    enum class SyncSafetyLimit(
        val label: String,
        val shortLabel: String,
        val minRatio: Float,
        val maxRatio: Float
    ) {
        STANDARD_16("±16%", "±16", 0.84f, 1.16f),
        EXTENDED_50("±50%", "±50", 0.50f, 1.50f),
        WIDE_100("WIDE", "2×", 0.50f, 2.00f);

        fun next(): SyncSafetyLimit = when (this) {
            STANDARD_16 -> EXTENDED_50
            EXTENDED_50 -> WIDE_100
            WIDE_100 -> STANDARD_16
        }
    }

    enum class SyncTempoRelation(val multiplier: Double, val badge: String) {
        DIRECT(1.0, "1:1"),
        HALF_TIME(0.5, "1:2"),
        DOUBLE_TIME(2.0, "2:1")
    }

    data class ProSyncPlan(
        val slaveBaseBpm: Double,
        val masterEffectiveBpm: Double,
        val relation: SyncTempoRelation,
        val targetRatio: Double,
        val pitchPercent: Float,
        val resultingDeckBpm: Double,
        val clampedBySafetyLimit: Boolean
    )

    fun clampPitchPercent(percent: Float, rangePercent: Float = PITCH_RANGE_PERCENT): Float =
        if (percent.isFinite()) percent.coerceIn(-rangePercent, rangePercent) else 0f

    fun clampExtendedPitchPercent(
        percent: Float,
        safetyLimit: SyncSafetyLimit = SyncSafetyLimit.WIDE_100
    ): Float {
        if (!percent.isFinite()) return 0f
        val minPct = (safetyLimit.minRatio - 1f) * 100f
        val maxPct = (safetyLimit.maxRatio - 1f) * 100f
        return percent.coerceIn(minPct, maxPct)
    }

    fun pitchPercentToFader(percent: Float, rangePercent: Float = PITCH_RANGE_PERCENT): Float =
        ((clampPitchPercent(percent, rangePercent) / rangePercent) * 0.5f + 0.5f).coerceIn(0f, 1f)

    fun faderToPitchPercent(normalized: Float, rangePercent: Float = PITCH_RANGE_PERCENT): Float {
        if (!normalized.isFinite()) return 0f
        val raw = (normalized.coerceIn(0f, 1f) - 0.5f) * 2f * rangePercent
        return if (kotlin.math.abs(raw) < 0.15f) 0f else raw.coerceIn(-rangePercent, rangePercent)
    }

    fun computeEffectiveBpm(baseBpm: Double?, pitchEnabled: Boolean, pitchPercent: Float): Double? {
        if (baseBpm == null || !baseBpm.isFinite() || baseBpm <= 0.0) return null
        if (!pitchEnabled) return baseBpm
        val safePct = if (pitchPercent.isFinite()) {
            pitchPercent.coerceIn(EXTENDED_MIN_PITCH_PERCENT, EXTENDED_MAX_PITCH_PERCENT)
        } else {
            0f
        }
        val ratio = 1.0 + safePct / 100.0
        return baseBpm * ratio
    }

    fun computeSyncPitchPercent(
        sourceBaseBpm: Double?,
        targetEffectiveBpm: Double?,
        rangePercent: Float = PITCH_RANGE_PERCENT
    ): Float? {
        if (sourceBaseBpm == null || !sourceBaseBpm.isFinite() || sourceBaseBpm <= 20.0) return null
        if (targetEffectiveBpm == null || !targetEffectiveBpm.isFinite() || targetEffectiveBpm <= 20.0) return null
        // Smart octave folding (e.g. 70 BPM <-> 140 BPM)
        val candidates = listOf(targetEffectiveBpm, targetEffectiveBpm * 2.0, targetEffectiveBpm * 0.5)
        val bestTarget = candidates.minByOrNull { kotlin.math.abs(it / sourceBaseBpm - 1.0) } ?: targetEffectiveBpm
        val pct = ((bestTarget / sourceBaseBpm) - 1.0) * 100.0
        return pct.toFloat().coerceIn(-rangePercent, rangePercent)
    }

    /**
     * Pro VirtualDJ-grade BPM + Half/Double-Time sync planner matching C++ AudioEngine::computeSyncMultiplier:
     * - Direct 1:1 for all practical DJ tempo spans including 90->120 (+33.3%), 120->90 (-25%),
     *   100->128 (+28%), 128->100 (-21.9%) — NEVER wrongly folded or capped at ±16%.
     * - Clean Half-Time (1:2) / Double-Time (2:1) when direct ratio > 1.45 or < 0.62 and
     *   octave-folded ratio is decisively closer to 1.0 (e.g. 70<->140 BPM).
     */
    fun computeProSyncPlan(
        slaveBaseBpm: Double?,
        masterEffectiveBpm: Double?,
        safetyLimit: SyncSafetyLimit = SyncSafetyLimit.EXTENDED_50,
        allowHalfDouble: Boolean = true
    ): ProSyncPlan? {
        if (slaveBaseBpm == null || !slaveBaseBpm.isFinite() || slaveBaseBpm <= 20.0) return null
        if (masterEffectiveBpm == null || !masterEffectiveBpm.isFinite() || masterEffectiveBpm <= 20.0) return null

        val directRatio = masterEffectiveBpm / slaveBaseBpm
        var relation = SyncTempoRelation.DIRECT
        if (allowHalfDouble && (directRatio > 1.45 || directRatio < 0.62)) {
            val halfRatio = (masterEffectiveBpm * 0.5) / slaveBaseBpm
            val doubleRatio = (masterEffectiveBpm * 2.0) / slaveBaseBpm
            val directDist = kotlin.math.abs(directRatio - 1.0)
            val halfDist = kotlin.math.abs(halfRatio - 1.0)
            val doubleDist = kotlin.math.abs(doubleRatio - 1.0)
            if (halfDist <= doubleDist && halfDist + 0.15 < directDist) {
                relation = SyncTempoRelation.HALF_TIME
            } else if (doubleDist < halfDist && doubleDist + 0.15 < directDist) {
                relation = SyncTempoRelation.DOUBLE_TIME
            }
        }

        val rawRatio = (masterEffectiveBpm * relation.multiplier) / slaveBaseBpm
        val clampedRatio = rawRatio.coerceIn(safetyLimit.minRatio.toDouble(), safetyLimit.maxRatio.toDouble())
        val wasClamped = kotlin.math.abs(clampedRatio - rawRatio) > 1e-4
        val pitchPct = ((clampedRatio - 1.0) * 100.0).toFloat()
        return ProSyncPlan(
            slaveBaseBpm = slaveBaseBpm,
            masterEffectiveBpm = masterEffectiveBpm,
            relation = relation,
            targetRatio = clampedRatio,
            pitchPercent = pitchPct,
            resultingDeckBpm = slaveBaseBpm * clampedRatio,
            clampedBySafetyLimit = wasClamped
        )
    }

    fun wrapPhaseHalf(diff: Double): Double {
        if (!diff.isFinite()) return 0.0
        var w = diff % 1.0
        if (w > 0.5) w -= 1.0
        if (w < -0.5) w += 1.0
        return w
    }

    fun computeBeatPhase(positionSeconds: Double, baseBpm: Double, firstBeatSeconds: Double): Double {
        if (!positionSeconds.isFinite() || !baseBpm.isFinite() || baseBpm <= 20.0) return 0.0
        val period = 60.0 / baseBpm
        val beatPos = (positionSeconds - firstBeatSeconds) / period
        var frac = beatPos - kotlin.math.floor(beatPos)
        if (frac < 0.0) frac += 1.0
        if (frac >= 1.0) frac = 0.0
        return frac
    }

    fun computeSignedPhaseErrorBeats(
        slavePosSec: Double,
        slaveBaseBpm: Double,
        slaveFirstBeatSec: Double,
        masterPosSec: Double,
        masterBaseBpm: Double,
        masterFirstBeatSec: Double,
        multiplier: Double = 1.0
    ): Double {
        if (slaveBaseBpm <= 20.0 || masterBaseBpm <= 20.0) return 0.0
        val masterBeatPos = (masterPosSec - masterFirstBeatSec) / (60.0 / masterBaseBpm)
        val slaveBeatPos = (slavePosSec - slaveFirstBeatSec) / (60.0 / slaveBaseBpm)
        val targetSlavePhase = (multiplier * masterBeatPos) - kotlin.math.floor(multiplier * masterBeatPos)
        val actualSlavePhase = slaveBeatPos - kotlin.math.floor(slaveBeatPos)
        return wrapPhaseHalf(actualSlavePhase - targetSlavePhase)
    }

    fun computeAlignedPositionSeconds(
        slavePosSec: Double,
        slaveDurationSec: Double,
        slaveBaseBpm: Double,
        errSlaveBeats: Double
    ): Double {
        if (slaveBaseBpm <= 20.0 || slaveDurationSec <= 0.0) return slavePosSec.coerceAtLeast(0.0)
        val slavePeriod = 60.0 / slaveBaseBpm
        var aligned = slavePosSec - errSlaveBeats * slavePeriod
        if (aligned < 0.0) aligned += slavePeriod
        return clampCuePosition(aligned, slaveDurationSec)
    }

    fun formatPhaseOffsetMs(errorMs: Float): String {
        if (!errorMs.isFinite()) return "0ms"
        val r = errorMs.roundToInt()
        return when {
            r > 0 -> "+${r}ms"
            r < 0 -> "${r}ms"
            else -> "0ms"
        }
    }

    fun computeAutoLoopSeconds(effectiveBpm: Double?, beats: Int = 4): Double {
        if (effectiveBpm == null || !effectiveBpm.isFinite() || effectiveBpm !in 40.0..240.0) {
            return 2.0
        }
        return ((60.0 / effectiveBpm) * beats.coerceIn(1, 16)).coerceIn(0.25, 16.0)
    }

    fun formatPitchPercent(percent: Float, enabled: Boolean): String {
        val v = if (enabled && percent.isFinite()) {
            percent.coerceIn(EXTENDED_MIN_PITCH_PERCENT, EXTENDED_MAX_PITCH_PERCENT)
        } else {
            0f
        }
        return when {
            v > 0.05f -> String.format(java.util.Locale.US, "+%.1f%%", v)
            v < -0.05f -> String.format(java.util.Locale.US, "%.1f%%", v)
            else -> "0.0%"
        }
    }
}
