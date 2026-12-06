#include "AudioEngine.h"

#include <algorithm>
#include <cmath>
#include <stdexcept>
#include <android/log.h>

// Android output startup is validated in CI before a device-side audio test.

AudioEngine::~AudioEngine() {
    shutdown();
    readAheadThread.stopThread(2000);
}

void AudioEngine::initialise() {
    std::lock_guard<std::mutex> lock(lifecycleMutex);

    if (!juceInitialised.load(std::memory_order_acquire)) {
        formatManager.registerBasicFormats();
        if (!readAheadThread.isThreadRunning()) {
            readAheadThread.startThread();
        }
        juceInitialised.store(true, std::memory_order_release);
    }

    // Initialization is not complete until Android's actual output device is open.
    // This also reopens the device after an Activity stop/shutdown cycle.
    __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "JUCE formats registered; opening Android output.");
    ensureAudioOutput();
    __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "Audio engine initialized.");
}

juce::AudioTransportSource& AudioEngine::transportFor(int deckIndex) {
    return deckIndex == 0 ? deckA : deckB;
}

const juce::AudioTransportSource& AudioEngine::transportFor(int deckIndex) const {
    return deckIndex == 0 ? deckA : deckB;
}

void AudioEngine::ensureAudioOutput() {
    if (audioRunning.load(std::memory_order_acquire)) {
        return;
    }

    if (!deviceManager) {
        deviceManager = std::make_unique<juce::AudioDeviceManager>();
    }

    const auto error = deviceManager->initialise(0, 2, nullptr, true);
    if (error.isNotEmpty()) {
        throw std::runtime_error(error.toStdString());
    }

    auto* outputDevice = deviceManager->getCurrentAudioDevice();
    const auto outputRate = outputDevice != nullptr
        ? outputDevice->getCurrentSampleRate()
        : 44100.0;
    activeSampleRate = outputRate > 0.0 ? outputRate : 44100.0;
    __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "Android output opened: %s, %.0f Hz.", outputDevice != nullptr ? outputDevice->getName().toRawUTF8() : "unknown", activeSampleRate);
    testTonePhase = 0.0;
    testToneSamplesRemaining.store(
        static_cast<int>(activeSampleRate * 0.75),
        std::memory_order_release
    );

    sourcePlayer.setSource(this);
    deviceManager->addAudioCallback(&sourcePlayer);
    audioRunning.store(true, std::memory_order_release);
}

std::string AudioEngine::loadDeck(int deckIndex, const std::string& filePath) {
    if (deckIndex != 0 && deckIndex != 1) {
        return "Index de Deck invalide.";
    }

    std::lock_guard<std::mutex> lock(lifecycleMutex);
    if (!juceInitialised.load(std::memory_order_acquire)) {
        return "JUCE n'a pas été initialisé.";
    }

    auto reader = std::unique_ptr<juce::AudioFormatReader>(
        formatManager.createReaderFor(juce::File(juce::String(filePath)))
    );

    if (!reader) {
        return "Format audio non pris en charge ou fichier illisible.";
    }

    const auto sourceRate = reader->sampleRate;
    auto readerSource = std::make_unique<juce::AudioFormatReaderSource>(reader.release(), true);
    auto& transport = transportFor(deckIndex);
    transport.stop();
    transport.setSource(readerSource.release(), 32768, &readAheadThread, sourceRate);

    if (deckIndex == 0) {
        deckALoaded.store(true, std::memory_order_release);
    } else {
        deckBLoaded.store(true, std::memory_order_release);
    }

    return {};
}

std::string AudioEngine::playDeck(int deckIndex) {
    if (deckIndex != 0 && deckIndex != 1) {
        return "Index de Deck invalide.";
    }

    std::lock_guard<std::mutex> lock(lifecycleMutex);
    const auto loaded = deckIndex == 0
        ? deckALoaded.load(std::memory_order_acquire)
        : deckBLoaded.load(std::memory_order_acquire);

    if (!loaded) {
        return "Chargez un fichier audio dans ce Deck avant la lecture.";
    }

    try {
        ensureAudioOutput();
    } catch (const std::exception& error) {
        return error.what();
    }

    transportFor(deckIndex).start();
    return {};
}

void AudioEngine::pauseDeck(int deckIndex) {
    if (deckIndex == 0 || deckIndex == 1) {
        transportFor(deckIndex).stop();
    }
}

void AudioEngine::stopDeck(int deckIndex) {
    if (deckIndex == 0 || deckIndex == 1) {
        auto& transport = transportFor(deckIndex);
        transport.stop();
        transport.setPosition(0.0);
    }
}

void AudioEngine::setCrossfader(float value) noexcept {
    crossfader.store(std::clamp(value, 0.0F, 1.0F), std::memory_order_relaxed);
}

bool AudioEngine::isDeckLoaded(int deckIndex) const noexcept {
    if (deckIndex == 0) return deckALoaded.load(std::memory_order_acquire);
    if (deckIndex == 1) return deckBLoaded.load(std::memory_order_acquire);
    return false;
}

double AudioEngine::getDeckPositionSeconds(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 0.0;
    return std::max(0.0, transportFor(deckIndex).getCurrentPosition());
}

double AudioEngine::getDeckDurationSeconds(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 0.0;
    return std::max(0.0, transportFor(deckIndex).getLengthInSeconds());
}

void AudioEngine::seekDeck(int deckIndex, double positionSeconds) {
    if (deckIndex != 0 && deckIndex != 1) return;
    const auto duration = getDeckDurationSeconds(deckIndex);
    transportFor(deckIndex).setPosition(std::clamp(positionSeconds, 0.0, duration));
}

bool AudioEngine::isDeckPlaying(int deckIndex) const noexcept {
    return (deckIndex == 0 || deckIndex == 1) && transportFor(deckIndex).isPlaying();
}

bool AudioEngine::isAudioRunning() const noexcept {
    return audioRunning.load(std::memory_order_acquire);
}

void AudioEngine::shutdown() {
    std::lock_guard<std::mutex> lock(lifecycleMutex);

    deckA.stop();
    deckB.stop();
    if (deviceManager) {
        deviceManager->removeAudioCallback(&sourcePlayer);
        sourcePlayer.setSource(nullptr);
        deviceManager->closeAudioDevice();
    }
    audioRunning.store(false, std::memory_order_release);
    __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "Audio engine shutdown complete.");
}

void AudioEngine::prepareToPlay(int samplesPerBlockExpected, double sampleRate) {
    activeSampleRate = sampleRate > 0.0 ? sampleRate : 44100.0;
    deckABuffer.setSize(2, samplesPerBlockExpected, false, false, true);
    deckBBuffer.setSize(2, samplesPerBlockExpected, false, false, true);
    deckA.prepareToPlay(samplesPerBlockExpected, activeSampleRate);
    deckB.prepareToPlay(samplesPerBlockExpected, activeSampleRate);
}

void AudioEngine::releaseResources() {
    deckA.releaseResources();
    deckB.releaseResources();
    deckABuffer.setSize(0, 0);
    deckBBuffer.setSize(0, 0);
}

void AudioEngine::getNextAudioBlock(const juce::AudioSourceChannelInfo& info) {
    if (info.buffer == nullptr) {
        return;
    }

    auto* output = info.buffer;
    output->clear(info.startSample, info.numSamples);

    if (deckABuffer.getNumSamples() < info.numSamples ||
        deckBBuffer.getNumSamples() < info.numSamples) {
        return;
    }

    deckABuffer.clear(0, info.numSamples);
    deckBBuffer.clear(0, info.numSamples);

    juce::AudioSourceChannelInfo aInfo(&deckABuffer, 0, info.numSamples);
    juce::AudioSourceChannelInfo bInfo(&deckBBuffer, 0, info.numSamples);
    deckA.getNextAudioBlock(aInfo);
    deckB.getNextAudioBlock(bInfo);

    const auto x = crossfader.load(std::memory_order_relaxed);
    const auto gainA = std::cos(x * juce::MathConstants<float>::halfPi);
    const auto gainB = std::sin(x * juce::MathConstants<float>::halfPi);
    const auto outputChannels = output->getNumChannels();

    for (int channel = 0; channel < outputChannels; ++channel) {
        const auto sourceChannel = channel < 2 ? channel : 0;
        auto* destination = output->getWritePointer(channel, info.startSample);
        const auto* a = deckABuffer.getReadPointer(sourceChannel);
        const auto* b = deckBBuffer.getReadPointer(sourceChannel);

        for (int sample = 0; sample < info.numSamples; ++sample) {
            destination[sample] = a[sample] * gainA + b[sample] * gainB;
        }
    }

    // Emit a short, low-level 440 Hz confirmation tone after startup.
    auto remaining = testToneSamplesRemaining.load(std::memory_order_relaxed);
    const auto toneSamples = std::min(remaining, info.numSamples);
    constexpr double twoPi = juce::MathConstants<double>::twoPi;
    constexpr float toneGain = 0.125F; // approximately -18 dBFS
    for (int sample = 0; sample < toneSamples; ++sample) {
        const auto value = static_cast<float>(std::sin(testTonePhase) * toneGain);
        for (int channel = 0; channel < outputChannels; ++channel) {
            output->addSample(channel, info.startSample + sample, value);
        }
        testTonePhase += twoPi * 440.0 / activeSampleRate;
        if (testTonePhase >= twoPi) {
            testTonePhase -= twoPi;
        }
    }
    if (toneSamples > 0) {
        testToneSamplesRemaining.store(remaining - toneSamples, std::memory_order_relaxed);
    }
}

AudioEngine& getAudioEngine() {
    static AudioEngine engine;
    return engine;
}
