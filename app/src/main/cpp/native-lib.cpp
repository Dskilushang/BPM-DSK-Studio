#include <jni.h>

#include "AudioEngine.h"

#include <mutex>
#include <string>

namespace {
std::mutex juceInitialisationMutex;
bool juceSubsystemInitialised = false;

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
    JNIEnv* env, jobject, jobject androidContext) {
    {
        std::lock_guard<std::mutex> lock(juceInitialisationMutex);
        if (!juceSubsystemInitialised) {
            // JUCE must be initialised before constructing or using any JUCE object.
            juce::Thread::initialiseJUCE(env, androidContext);
            juceSubsystemInitialised = true;
        }
    }

    // Construct the singleton only after JUCE's Android/JNI subsystem is ready.
    getAudioEngine().initialise();
    return toJavaString(env, "JUCE 9.0.6 initialisé · moteur double Deck.");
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
    getAudioEngine().shutdown();
}
