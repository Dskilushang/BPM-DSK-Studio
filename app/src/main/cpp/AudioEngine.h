#pragma once

#include <juce_audio_devices/juce_audio_devices.h>
#include <atomic>
#include <memory>
#include <mutex>
#include <string>

class AudioEngine final : private juce::AudioSource {
public:
    AudioEngine() = default;
    ~AudioEngine() override;

    AudioEngine(const AudioEngine&) = delete;
    AudioEngine& operator=(const AudioEngine&) = delete;

    void initialise(void* jniEnv, void* androidContext);
    std::string startTestTone();
    void stop();
    bool isRunning() const noexcept;

private:
    void prepareToPlay(int samplesPerBlockExpected, double sampleRate) override;
    void releaseResources() override;
    void getNextAudioBlock(const juce::AudioSourceChannelInfo& bufferToFill) override;

    std::mutex lifecycleMutex;
    std::unique_ptr<juce::AudioDeviceManager> deviceManager;
    juce::AudioSourcePlayer sourcePlayer;
    std::atomic<bool> juceInitialised{false};
    std::atomic<bool> running{false};
    std::atomic<double> frequencyHz{440.0};
    double phase = 0.0;
    double currentSampleRate = 44100.0;
};

AudioEngine& getAudioEngine();
