#include <jni.h>

#include "AudioEngine.h"

#include <exception>
#include <android/log.h>
#include <string>

namespace {
jstring toJavaString(JNIEnv* env, const std::string& value) {
    return env->NewStringUTF(value.c_str());
}

std::string fromJavaString(JNIEnv* env, jstring value) {
    if (value == nullptr) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}
} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeInitialize(
    JNIEnv* env, jobject) {
    __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "JNI nativeInitialize entered.");
    try {
        getAudioEngine().initialise();
        __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "JNI nativeInitialize succeeded.");
        return toJavaString(env, "Moteur audio prêt · sortie Android ouverte.");
    } catch (const std::exception& error) {
        __android_log_print(ANDROID_LOG_ERROR, "BPMDSK-Audio", "Audio initialization failed: %s", error.what());
        return toJavaString(env, std::string("Sortie audio indisponible : ") + error.what());
    } catch (...) {
        __android_log_print(ANDROID_LOG_ERROR, "BPMDSK-Audio", "Audio initialization failed with unknown native exception.");
        return toJavaString(env, "Sortie audio indisponible : erreur native inconnue.");
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetEngineVersion(
    JNIEnv* env, jobject) {
    return toJavaString(env, "BPM-DSK JUCE 9.0.6 · Dual Deck + Mixer EQ");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeLoadDeck(
    JNIEnv* env, jobject, jint deckIndex, jstring filePath) {
    return toJavaString(env, getAudioEngine().loadDeck(deckIndex, fromJavaString(env, filePath)));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativePlayDeck(
    JNIEnv* env, jobject, jint deckIndex) {
    return toJavaString(env, getAudioEngine().playDeck(deckIndex));
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativePauseDeck(
    JNIEnv*, jobject, jint deckIndex) {
    getAudioEngine().pauseDeck(deckIndex);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeStopDeck(
    JNIEnv*, jobject, jint deckIndex) {
    getAudioEngine().stopDeck(deckIndex);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeCueDeck(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().cueDeck(deckIndex);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeCupDeck(
    JNIEnv* env, jobject, jint deckIndex) {
    return toJavaString(env, getAudioEngine().cupDeck(deckIndex));
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckCueSeconds(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckCueSeconds(deckIndex);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetCrossfader(
    JNIEnv*, jobject, jfloat value) {
    getAudioEngine().setCrossfader(value);
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetCrossfader(
    JNIEnv*, jobject) {
    return getAudioEngine().getCrossfader();
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetCrossfaderCurve(
    JNIEnv*, jobject, jint curveMode) {
    getAudioEngine().setCrossfaderCurve(curveMode);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetCrossfaderCurve(
    JNIEnv*, jobject) {
    return getAudioEngine().getCrossfaderCurve();
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeStartAutoFade(
    JNIEnv*, jobject, jint direction, jfloat durationSeconds, jint curveMode) {
    getAudioEngine().startAutoFade(direction, durationSeconds, curveMode);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeCancelAutoFade(
    JNIEnv*, jobject) {
    getAudioEngine().cancelAutoFade();
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeTriggerAutoFade(
    JNIEnv*, jobject, jfloat targetValue, jfloat durationSeconds) {
    getAudioEngine().triggerAutoFade(targetValue, durationSeconds);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeIsAutoFadeActive(
    JNIEnv*, jobject) {
    return getAudioEngine().isAutoFadeActive() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetAutoFadeProgress(
    JNIEnv*, jobject) {
    return getAudioEngine().getAutoFadeProgress();
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckFadeGain(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckFadeGain(deckIndex);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetDeckVolume(
    JNIEnv*, jobject, jint deckIndex, jfloat volume) {
    getAudioEngine().setDeckVolume(deckIndex, volume);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetDeckGainDb(
    JNIEnv*, jobject, jint deckIndex, jfloat gainDb) {
    getAudioEngine().setDeckGainDb(deckIndex, gainDb);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetMasterVolume(
    JNIEnv*, jobject, jfloat volume) {
    getAudioEngine().setMasterVolume(volume);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetDeckEq(
    JNIEnv*, jobject, jint deckIndex, jint band, jfloat gainDb) {
    getAudioEngine().setDeckEq(deckIndex, band, gainDb);
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckLevel(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckLevel(deckIndex);
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetMasterLevel(
    JNIEnv*, jobject) {
    return getAudioEngine().getMasterLevel();
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckPreEqPeak(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckPreEqPeak(deckIndex);
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckPreFaderPeak(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckPreFaderPeak(deckIndex);
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetSampleMixLevel(
    JNIEnv*, jobject) {
    return getAudioEngine().getSampleMixLevel();
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetMasterPreLimiterPeak(
    JNIEnv*, jobject) {
    return getAudioEngine().getMasterPreLimiterPeak();
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetMasterLimiterGainReductionDb(
    JNIEnv*, jobject) {
    return getAudioEngine().getMasterLimiterGainReductionDb();
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckGainDb(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckGainDb(deckIndex);
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckEqDb(
    JNIEnv*, jobject, jint deckIndex, jint band) {
    return getAudioEngine().getDeckEqDb(deckIndex, band);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDspNonFiniteCount(
    JNIEnv*, jobject) {
    return static_cast<jlong>(getAudioEngine().getDspNonFiniteCount());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDspClipCount(
    JNIEnv*, jobject) {
    return static_cast<jlong>(getAudioEngine().getDspClipCount());
}

// --- Real DJ Extensions: Pitch, Bend, Master Tempo, Detected BPM, Hot Cues, Loops, AGC, PFL, REC ---

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetDeckPitchEnabled(
    JNIEnv*, jobject, jint deckIndex, jboolean enabled) {
    getAudioEngine().setDeckPitchEnabled(deckIndex, enabled == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetDeckPitchPercent(
    JNIEnv*, jobject, jint deckIndex, jfloat percent) {
    getAudioEngine().setDeckPitchPercent(deckIndex, percent);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetDeckPitchBendPercent(
    JNIEnv*, jobject, jint deckIndex, jfloat bendPercent) {
    getAudioEngine().setDeckPitchBendPercent(deckIndex, bendPercent);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetDeckMasterTempoEnabled(
    JNIEnv*, jobject, jint deckIndex, jboolean enabled) {
    getAudioEngine().setDeckMasterTempoEnabled(deckIndex, enabled == JNI_TRUE);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckDetectedBpm(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckDetectedBpm(deckIndex);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetDeckBpmOverride(
    JNIEnv*, jobject, jint deckIndex, jdouble bpm) {
    getAudioEngine().setDeckBpmOverride(deckIndex, bpm);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckEffectiveBpm(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckEffectiveBpm(deckIndex);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckEffectiveSpeedRatio(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckEffectiveSpeedRatio(deckIndex);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckFirstBeatSeconds(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckFirstBeatSeconds(deckIndex);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckBpmConfidence(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckBpmConfidence(deckIndex);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckBeatPhase(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckBeatPhase(deckIndex);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckPhaseErrorBeats(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckPhaseErrorBeats(deckIndex);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckPhaseErrorMs(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckPhaseErrorMs(deckIndex);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetMasterDeck(
    JNIEnv*, jobject, jint deckIndex) {
    getAudioEngine().setMasterDeck(deckIndex);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetMasterDeck(
    JNIEnv*, jobject) {
    return getAudioEngine().getMasterDeck();
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetSyncSafetyLimits(
    JNIEnv*, jobject, jfloat minRatio, jfloat maxRatio) {
    getAudioEngine().setSyncSafetyLimits(minRatio, maxRatio);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeEnableDeckSync(
    JNIEnv*, jobject, jint slaveDeckIndex, jboolean beatAlign, jboolean allowHalfDouble) {
    return getAudioEngine().enableDeckSync(
        slaveDeckIndex,
        beatAlign == JNI_TRUE,
        allowHalfDouble == JNI_TRUE
    ) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeDisableDeckSync(
    JNIEnv*, jobject, jint deckIndex) {
    getAudioEngine().disableDeckSync(deckIndex);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeIsDeckSyncLocked(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().isDeckSyncLocked(deckIndex) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckSyncMultiplier(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckSyncMultiplier(deckIndex);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeTriggerDeckHotCue(
    JNIEnv*, jobject, jint deckIndex, jint slot) {
    return getAudioEngine().triggerDeckHotCue(deckIndex, slot);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeClearDeckHotCue(
    JNIEnv*, jobject, jint deckIndex, jint slot) {
    getAudioEngine().clearDeckHotCue(deckIndex, slot);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckHotCueSeconds(
    JNIEnv*, jobject, jint deckIndex, jint slot) {
    return getAudioEngine().getDeckHotCueSeconds(deckIndex, slot);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetDeckLoopIn(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().setDeckLoopIn(deckIndex);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetDeckLoopOut(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().setDeckLoopOut(deckIndex);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeToggleDeckLoop(
    JNIEnv*, jobject, jint deckIndex, jdouble autoLoopSeconds) {
    return getAudioEngine().toggleDeckLoop(deckIndex, autoLoopSeconds) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeClearDeckLoop(
    JNIEnv*, jobject, jint deckIndex) {
    getAudioEngine().clearDeckLoop(deckIndex);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeIsDeckLoopActive(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().isDeckLoopActive(deckIndex) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckLoopInSeconds(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckLoopInSeconds(deckIndex);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckLoopOutSeconds(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckLoopOutSeconds(deckIndex);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetMasterAgcEnabled(
    JNIEnv*, jobject, jboolean enabled) {
    getAudioEngine().setMasterAgcEnabled(enabled == JNI_TRUE);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeIsMasterAgcEnabled(
    JNIEnv*, jobject) {
    return getAudioEngine().isMasterAgcEnabled() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetDeckPflEnabled(
    JNIEnv*, jobject, jint deckIndex, jboolean enabled) {
    getAudioEngine().setDeckPflEnabled(deckIndex, enabled == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetSamplePflEnabled(
    JNIEnv*, jobject, jboolean enabled) {
    getAudioEngine().setSamplePflEnabled(enabled == JNI_TRUE);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeStartRecording(
    JNIEnv* env, jobject, jstring filePath) {
    if (filePath == nullptr) {
        return env->NewStringUTF("Chemin d'enregistrement invalide.");
    }
    const char* rawPath = env->GetStringUTFChars(filePath, nullptr);
    const std::string path(rawPath != nullptr ? rawPath : "");
    if (rawPath != nullptr) {
        env->ReleaseStringUTFChars(filePath, rawPath);
    }
    const auto err = getAudioEngine().startRecording(path);
    return env->NewStringUTF(err.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeStopRecording(
    JNIEnv*, jobject) {
    getAudioEngine().stopRecording();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeIsRecording(
    JNIEnv*, jobject) {
    return getAudioEngine().isRecording() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetRecordingDurationSeconds(
    JNIEnv*, jobject) {
    return getAudioEngine().getRecordingDurationSeconds();
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckPositionSeconds(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckPositionSeconds(deckIndex);
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetDeckDurationSeconds(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().getDeckDurationSeconds(deckIndex);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSeekDeck(
    JNIEnv*, jobject, jint deckIndex, jdouble positionSeconds) {
    getAudioEngine().seekDeck(deckIndex, positionSeconds);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeIsDeckLoaded(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().isDeckLoaded(deckIndex) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeIsDeckPlaying(
    JNIEnv*, jobject, jint deckIndex) {
    return getAudioEngine().isDeckPlaying(deckIndex) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeLoadSamplePadBytes(
    JNIEnv* env, jobject, jint padIndex, jbyteArray encodedBytes) {
    if (encodedBytes == nullptr) {
        return toJavaString(env, "Fichier audio vide.");
    }
    const jsize length = env->GetArrayLength(encodedBytes);
    if (length <= 0) {
        return toJavaString(env, "Fichier audio vide.");
    }
    jbyte* raw = env->GetByteArrayElements(encodedBytes, nullptr);
    if (raw == nullptr) {
        return toJavaString(env, "Impossible de lire les données audio en mémoire.");
    }
    const std::string err = getAudioEngine().loadSamplePadFromBytes(
        padIndex,
        raw,
        static_cast<std::size_t>(length)
    );
    env->ReleaseByteArrayElements(encodedBytes, raw, JNI_ABORT);
    return toJavaString(env, err);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeUnloadSamplePad(
    JNIEnv*, jobject, jint padIndex) {
    getAudioEngine().unloadSamplePad(padIndex);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeTriggerSamplePad(
    JNIEnv* env, jobject, jint padIndex) {
    return toJavaString(env, getAudioEngine().triggerSamplePad(padIndex));
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeReleaseSamplePad(
    JNIEnv*, jobject, jint padIndex) {
    getAudioEngine().releaseSamplePad(padIndex);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeStopSamplePad(
    JNIEnv*, jobject, jint padIndex) {
    getAudioEngine().stopSamplePad(padIndex);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeStopAllSamplePads(
    JNIEnv*, jobject) {
    getAudioEngine().stopAllSamplePads();
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetSamplePadVolume(
    JNIEnv*, jobject, jint padIndex, jfloat volume) {
    getAudioEngine().setSamplePadVolume(padIndex, volume);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetSamplePadMode(
    JNIEnv*, jobject, jint padIndex, jint mode) {
    getAudioEngine().setSamplePadMode(padIndex, mode);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeIsSamplePadLoaded(
    JNIEnv*, jobject, jint padIndex) {
    return getAudioEngine().isSamplePadLoaded(padIndex) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeIsSamplePadPlaying(
    JNIEnv*, jobject, jint padIndex) {
    return getAudioEngine().isSamplePadPlaying(padIndex) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetSamplePadsPlayingMask(
    JNIEnv*, jobject) {
    return getAudioEngine().getSamplePadsPlayingMask();
}

extern "C" JNIEXPORT jdouble JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetSamplePadDurationSeconds(
    JNIEnv*, jobject, jint padIndex) {
    return getAudioEngine().getSamplePadDurationSeconds(padIndex);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeIsAudioRunning(
    JNIEnv*, jobject) {
    return getAudioEngine().isAudioRunning() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeShutdown(
    JNIEnv*, jobject) {
    __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "JNI shutdown requested.");
    getAudioEngine().shutdown();
}
