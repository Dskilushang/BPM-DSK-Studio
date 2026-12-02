#include <jni.h>
#include <atomic>

namespace {
std::atomic<float> masterGain{0.85F};
constexpr const char* kEngineVersion = "BPM-DSK Native Foundation 0.2.0";
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetEngineVersion(
    JNIEnv* env, jobject /* instance */) {
    return env->NewStringUTF(kEngineVersion);
}

extern "C" JNIEXPORT void JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeSetMasterGain(
    JNIEnv* /* env */, jobject /* instance */, jfloat gain) {
    const float bounded = gain < 0.0F ? 0.0F : (gain > 1.0F ? 1.0F : gain);
    masterGain.store(bounded, std::memory_order_relaxed);
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_dskilushang_bpmdskstudio_audio_AudioBridge_nativeGetMasterGain(
    JNIEnv* /* env */, jobject /* instance */) {
    return masterGain.load(std::memory_order_relaxed);
}
