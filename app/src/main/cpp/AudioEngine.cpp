#include "AudioEngine.h"

#include <cmath>

namespace {
constexpr double twoPi = 6.28318530717958647692;
constexpr float toneAmplitude = 0.16F;
}

AudioEngine::~AudioEngine() {
    stop();
}

void AudioEngine::initialise(void* jniEnv, void* androidContext) {
    std::lock_guard<std::mutex> lock(lifecycleMutex);
    if (juceInitialised.load(std::memory_order_acquire)) {
        return;
    }

    juce::Thread::initialiseJUCE(jniEnv, androidContext);
    juceInitialised.store(true, std::memory_order_release);
}

std::string AudioEngine::startTestTone() {
    std::lock_guard<std::mutex> lock(lifecycleMutex);

    if (!juceInitialised.load(std::memory_order_acquire)) {
        return "JUCE n'a pas été initialisé.";
    }

    if (running.load(std::memory_order_acquire)) {
        return {};
    }

    if (!deviceManager) {
        deviceManager = std::make_unique<juce::AudioDeviceManager>();
    }

    const auto error = deviceManager->initialise(0, 2, nullptr, true);
    if (error.isNotEmpty()) {
        return error.toStdString();
    }

    phase = 0.0;
    sourcePlayer.setSource(this);
    deviceManager->addAudioCallback(&sourcePlayer);
    running.store(true, std::memory_order_release);
    return {};
}

void AudioEngine::stop() {
    std::lock_guard<std::mutex> lock(lifecycleMutex);

    if (deviceManager) {
        deviceManager->removeAudioCallback(&sourcePlayer);
        sourcePlayer.setSource(nullptr);
        deviceManager->closeAudioDevice();
    }

    running.store(false, std::memory_order_release);
}

bool AudioEngine::isRunning() const noexcept {
    return running.load(std::memory_order_acquire);
}

void AudioEngine::prepareToPlay(int, double sampleRate) {
    currentSampleRate = sampleRate > 0.0 ? sampleRate : 44100.0;
    phase = 0.0;
}

void AudioEngine::releaseResources() {
    phase = 0.0;
}

void AudioEngine::getNextAudioBlock(const juce::AudioSourceChannelInfo& info) {
    if (info.buffer == nullptr) {
        return;
    }

    auto* buffer = info.buffer;
    const auto channelCount = buffer->getNumChannels();
    const auto frequency = frequencyHz.load(std::memory_order_relaxed);
    const auto phaseIncrement = twoPi * frequency / currentSampleRate;

    for (int sample = 0; sample < info.numSamples; ++sample) {
        const auto value = toneAmplitude * static_cast<float>(std::sin(phase));
        phase += phaseIncrement;
        if (phase >= twoPi) {
            phase -= twoPi;
        }

        for (int channel = 0; channel < channelCount; ++channel) {
            buffer->setSample(channel, info.startSample + sample, value);
        }
    }
}

AudioEngine& getAudioEngine() {
    static AudioEngine engine;
    return engine;
}
