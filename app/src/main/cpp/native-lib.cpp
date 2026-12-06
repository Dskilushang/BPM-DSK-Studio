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
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeInitialize(
    JNIEnv* env, jobject) {
    // Android JUCE/JNI setup is completed by com.rmsl.juce.Java.initialiseJUCE
    // before this method is called. Only now may JUCE objects be constructed.
    __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "JNI nativeInitialize entered.");
    try {
        getAudioEngine().initialise();
        __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "JNI nativeInitialize succeeded.");
        return toJavaString(env, "Moteur audio prêt · sortie Android ouverte · test 440 Hz émis.");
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
    return toJavaString(env, "BPM-DSK JUCE 9.0.6 · Dual Deck Engine");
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

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetCrossfader(
    JNIEnv*, jobject, jfloat value) {
    getAudioEngine().setCrossfader(value);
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
