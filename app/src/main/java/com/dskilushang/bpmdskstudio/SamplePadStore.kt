package com.dskilushang.bpmdskstudio

import android.content.Context

/**
 * Persists the configuration of all 9 Sample Player pads (SAF URIs, sample names,
 * individual volumes and trigger modes) without duplicating audio files on disk.
 */
class SamplePadStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun loadPads(): List<SamplePadConfig> {
        val raw = preferences.getString(KEY_PADS_V1, null)
        if (raw.isNullOrBlank()) return SamplePadEngineMath.createDefaultPads()
        return runCatching { SamplePadJsonCodec.decode(raw) }
            .getOrElse { SamplePadEngineMath.createDefaultPads() }
    }

    @Synchronized
    fun savePads(pads: List<SamplePadConfig>): List<SamplePadConfig> {
        val normalized = SamplePadJsonCodec.normalize(pads)
        preferences.edit().putString(KEY_PADS_V1, SamplePadJsonCodec.encode(normalized)).apply()
        return normalized
    }

    @Synchronized
    fun updatePad(padIndex: Int, transform: (SamplePadConfig) -> SamplePadConfig): List<SamplePadConfig> {
        val current = loadPads()
        if (padIndex !in current.indices) return current
        val updated = current.mapIndexed { idx, pad ->
            if (idx == padIndex) transform(pad).copy(padIndex = idx) else pad
        }
        return savePads(updated)
    }

    companion object {
        private const val PREFS_NAME = "bpm_dsk_sample_pads"
        private const val KEY_PADS_V1 = "sample_pads_v1"
    }
}
