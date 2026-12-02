#include <jni.h>

#include "AudioEngine.h"

#include <string>

namespace {
jstring toJavaString(JNIEnv* env, const std::string& value) {
    return env->NewStringUTF(value.c_str());
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeInitialize(
    JNIEnv* env, jobject, jobject androidContext) {
    getAudioEngine().initialise(env, androidContext);
    return toJavaString(env, "JUCE 9.0.6 initialisé.");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetEngineVersion(
    JNIEnv* env, jobject) {
    return toJavaString(env, "BPM-DSK JUCE Android Engine 9.0.6");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeStartTestTone(
    JNIEnv* env, jobject) {
    return toJavaString(env, getAudioEngine().startTestTone());
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeStopTestTone(
    JNIEnv*, jobject) {
    getAudioEngine().stop();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeIsAudioRunning(
    JNIEnv*, jobject) {
    return getAudioEngine().isRunning() ? JNI_TRUE : JNI_FALSE;
}
