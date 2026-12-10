package com.dskilushang.bpmdskstudio

import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal object DjConsoleMath {
    fun formatDeckTime(seconds: Float): String {
        if (!seconds.isFinite() || seconds <= 0f) return "00:00"
        val total = seconds.toInt()
        return "%02d:%02d".format(total / 60, total % 60)
    }

    fun formatDb(db: Float): String {
        val rounded = db.roundToInt()
        return when {
            rounded > 0 -> "+${rounded}dB"
            rounded < 0 -> "${rounded}dB"
            else -> "0dB"
        }
    }

    fun equalPowerGains(crossfader: Float): Pair<Float, Float> {
        val x = crossfader.coerceIn(0f, 1f)
        val angle = x * (Math.PI / 2.0)
        return cos(angle).toFloat() to sin(angle).toFloat()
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
