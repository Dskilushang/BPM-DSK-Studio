#include "AudioEngine.h"

#include <algorithm>
#include <cmath>
#include <stdexcept>
#include <android/log.h>

namespace {
constexpr float kMinGainDb = -12.0F;
constexpr float kMaxGainDb = 12.0F;
constexpr float kMinEqDb = -18.0F;
constexpr float kMaxEqDb = 12.0F;
constexpr double kLowShelfHz = 250.0;
constexpr double kMidPeakHz = 1000.0;
constexpr double kHighShelfHz = 4000.0;
constexpr double kShelfQ = 0.7071;
constexpr double kMidQ = 0.8;
constexpr double kEndOfTrackToleranceSeconds = 0.05;

float dbToLinear(float db) noexcept {
    return std::pow(10.0F, db / 20.0F);
}

void updateMeterLevel(std::atomic<float>& target, float blockPeak) noexcept {
    const auto clamped = std::clamp(blockPeak, 0.0F, 1.0F);
    const auto previous = target.load(std::memory_order_relaxed);
    const auto smoothed = clamped > previous ? clamped : previous * 0.84F;
    target.store(smoothed < 0.001F ? 0.0F : smoothed, std::memory_order_relaxed);
}
} // namespace

AudioEngine::~AudioEngine() {
    shutdown();
    {
        std::lock_guard<std::mutex> lock(lifecycleMutex);
        deckA.transport.setSource(nullptr);
        deckB.transport.setSource(nullptr);
        deckA.readerSource.reset();
        deckB.readerSource.reset();
    }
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

    __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "JUCE formats registered; opening Android output.");
    ensureAudioOutput();
    __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "Audio engine initialized.");
}

AudioEngine::DeckChannel& AudioEngine::deckFor(int deckIndex) noexcept {
    return deckIndex == 0 ? deckA : deckB;
}

const AudioEngine::DeckChannel& AudioEngine::deckFor(int deckIndex) const noexcept {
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
    currentSampleRate.store(outputRate > 0.0 ? outputRate : 44100.0, std::memory_order_release);
    __android_log_print(
        ANDROID_LOG_INFO,
        "BPMDSK-Audio",
        "Android output opened: %s, %.0f Hz.",
        outputDevice != nullptr ? outputDevice->getName().toRawUTF8() : "unknown",
        outputRate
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
    auto newReaderSource = std::make_unique<juce::AudioFormatReaderSource>(reader.release(), true);
    auto& deck = deckFor(deckIndex);

    deck.transport.stop();
    deck.transport.setSource(nullptr);
    deck.readerSource = std::move(newReaderSource);
    deck.transport.setSource(deck.readerSource.get(), 32768, &readAheadThread, sourceRate);
    deck.transport.setPosition(0.0);
    deck.cuePositionSeconds.store(0.0, std::memory_order_release);
    deck.filterResetNeeded.store(true, std::memory_order_release);
    deck.level.store(0.0F, std::memory_order_relaxed);
    deck.loaded.store(true, std::memory_order_release);

    return {};
}

bool AudioEngine::isAtEndOfTrack(const juce::AudioTransportSource& transport) noexcept {
    const auto duration = std::max(0.0, transport.getLengthInSeconds());
    const auto position = std::max(0.0, transport.getCurrentPosition());
    return transport.hasStreamFinished() ||
        (duration > 0.0 && position >= std::max(0.0, duration - kEndOfTrackToleranceSeconds));
}

double AudioEngine::clampCuePosition(double candidateSeconds, double durationSeconds) noexcept {
    if (durationSeconds <= 0.0) {
        return 0.0;
    }
    const auto maxCue = durationSeconds > kEndOfTrackToleranceSeconds
        ? durationSeconds - kEndOfTrackToleranceSeconds
        : 0.0;
    return std::clamp(candidateSeconds, 0.0, maxCue);
}

std::string AudioEngine::playDeck(int deckIndex) {
    if (deckIndex != 0 && deckIndex != 1) {
        return "Index de Deck invalide.";
    }

    std::lock_guard<std::mutex> lock(lifecycleMutex);
    auto& deck = deckFor(deckIndex);
    if (!deck.loaded.load(std::memory_order_acquire)) {
        return "Chargez un fichier audio dans ce Deck avant la lecture.";
    }

    try {
        ensureAudioOutput();
    } catch (const std::exception& error) {
        return error.what();
    }

    if (isAtEndOfTrack(deck.transport)) {
        deck.transport.setPosition(0.0);
    }

    deck.transport.start();
    return {};
}

void AudioEngine::pauseDeck(int deckIndex) {
    if (deckIndex != 0 && deckIndex != 1) {
        return;
    }
    std::lock_guard<std::mutex> lock(lifecycleMutex);
    deckFor(deckIndex).transport.stop();
}

void AudioEngine::stopDeck(int deckIndex) {
    if (deckIndex != 0 && deckIndex != 1) {
        return;
    }
    std::lock_guard<std::mutex> lock(lifecycleMutex);
    auto& deck = deckFor(deckIndex);
    deck.transport.stop();
    deck.transport.setPosition(0.0);
    deck.level.store(0.0F, std::memory_order_relaxed);
}

double AudioEngine::cueDeck(int deckIndex) {
    if (deckIndex != 0 && deckIndex != 1) {
        return 0.0;
    }
    std::lock_guard<std::mutex> lock(lifecycleMutex);
    auto& deck = deckFor(deckIndex);
    if (!deck.loaded.load(std::memory_order_acquire)) {
        return 0.0;
    }

    const auto duration = std::max(0.0, deck.transport.getLengthInSeconds());
    if (deck.transport.isPlaying()) {
        deck.transport.stop();
        const auto cuePos = clampCuePosition(deck.cuePositionSeconds.load(std::memory_order_acquire), duration);
        deck.cuePositionSeconds.store(cuePos, std::memory_order_release);
        deck.transport.setPosition(cuePos);
        deck.level.store(0.0F, std::memory_order_relaxed);
        return cuePos;
    }

    // If the deck stopped at end-of-track, do not overwrite CUE with EOF:
    // return cleanly to the existing safe CUE point (or 0.0).
    if (isAtEndOfTrack(deck.transport)) {
        const auto cuePos = clampCuePosition(deck.cuePositionSeconds.load(std::memory_order_acquire), duration);
        deck.cuePositionSeconds.store(cuePos, std::memory_order_release);
        deck.transport.setPosition(cuePos);
        deck.level.store(0.0F, std::memory_order_relaxed);
        return cuePos;
    }

    const auto currentPos = clampCuePosition(deck.transport.getCurrentPosition(), duration);
    deck.cuePositionSeconds.store(currentPos, std::memory_order_release);
    return currentPos;
}

std::string AudioEngine::cupDeck(int deckIndex) {
    if (deckIndex != 0 && deckIndex != 1) {
        return "Index de Deck invalide.";
    }
    std::lock_guard<std::mutex> lock(lifecycleMutex);
    auto& deck = deckFor(deckIndex);
    if (!deck.loaded.load(std::memory_order_acquire)) {
        return "Chargez un fichier audio dans ce Deck avant CUP.";
    }

    try {
        ensureAudioOutput();
    } catch (const std::exception& error) {
        return error.what();
    }

    const auto duration = std::max(0.0, deck.transport.getLengthInSeconds());
    const auto cuePos = clampCuePosition(deck.cuePositionSeconds.load(std::memory_order_acquire), duration);
    deck.cuePositionSeconds.store(cuePos, std::memory_order_release);
    deck.transport.setPosition(cuePos);
    deck.transport.start();
    return {};
}

double AudioEngine::getDeckCueSeconds(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) {
        return 0.0;
    }
    return deckFor(deckIndex).cuePositionSeconds.load(std::memory_order_acquire);
}

void AudioEngine::setCrossfader(float value) noexcept {
    autoFadeActive.store(false, std::memory_order_release);
    crossfader.store(std::clamp(value, 0.0F, 1.0F), std::memory_order_relaxed);
}

float AudioEngine::getCrossfader() const noexcept {
    return crossfader.load(std::memory_order_relaxed);
}

void AudioEngine::triggerAutoFade(float targetValue, float durationSeconds) noexcept {
    const auto clampedTarget = std::clamp(targetValue, 0.0F, 1.0F);
    const auto clampedDuration = std::clamp(durationSeconds, 0.2F, 15.0F);
    const auto current = crossfader.load(std::memory_order_relaxed);
    const auto distance = std::fabs(clampedTarget - current);
    if (distance < 0.002F) {
        autoFadeActive.store(false, std::memory_order_release);
        crossfader.store(clampedTarget, std::memory_order_relaxed);
        return;
    }
    autoFadeTarget.store(clampedTarget, std::memory_order_relaxed);
    autoFadeRatePerSecond.store(std::max(distance / clampedDuration, 0.05F), std::memory_order_relaxed);
    autoFadeActive.store(true, std::memory_order_release);
}

bool AudioEngine::isAutoFadeActive() const noexcept {
    return autoFadeActive.load(std::memory_order_acquire);
}

void AudioEngine::setDeckVolume(int deckIndex, float volume) noexcept {
    if (deckIndex != 0 && deckIndex != 1) {
        return;
    }
    deckFor(deckIndex).volume.store(std::clamp(volume, 0.0F, 1.0F), std::memory_order_relaxed);
}

void AudioEngine::setDeckGainDb(int deckIndex, float gainDb) noexcept {
    if (deckIndex != 0 && deckIndex != 1) {
        return;
    }
    deckFor(deckIndex).gainDb.store(std::clamp(gainDb, kMinGainDb, kMaxGainDb), std::memory_order_relaxed);
}

void AudioEngine::setMasterVolume(float volume) noexcept {
    masterVolume.store(std::clamp(volume, 0.0F, 1.0F), std::memory_order_relaxed);
}

void AudioEngine::setDeckEq(int deckIndex, int band, float gainDb) noexcept {
    if (deckIndex != 0 && deckIndex != 1) {
        return;
    }
    const auto clamped = std::clamp(gainDb, kMinEqDb, kMaxEqDb);
    auto& deck = deckFor(deckIndex);
    switch (band) {
        case 0:
            deck.eqLowDb.store(clamped, std::memory_order_relaxed);
            break;
        case 1:
            deck.eqMidDb.store(clamped, std::memory_order_relaxed);
            break;
        case 2:
            deck.eqHighDb.store(clamped, std::memory_order_relaxed);
            break;
        default:
            return;
    }
    deck.eqDirty.store(true, std::memory_order_release);
}

float AudioEngine::getDeckLevel(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) {
        return 0.0F;
    }
    return deckFor(deckIndex).level.load(std::memory_order_relaxed);
}

float AudioEngine::getMasterLevel() const noexcept {
    return masterLevel.load(std::memory_order_relaxed);
}

bool AudioEngine::isDeckLoaded(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) {
        return false;
    }
    return deckFor(deckIndex).loaded.load(std::memory_order_acquire);
}

double AudioEngine::getDeckPositionSeconds(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) {
        return 0.0;
    }
    return std::max(0.0, deckFor(deckIndex).transport.getCurrentPosition());
}

double AudioEngine::getDeckDurationSeconds(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) {
        return 0.0;
    }
    return std::max(0.0, deckFor(deckIndex).transport.getLengthInSeconds());
}

void AudioEngine::seekDeck(int deckIndex, double positionSeconds) {
    if (deckIndex != 0 && deckIndex != 1) {
        return;
    }
    std::lock_guard<std::mutex> lock(lifecycleMutex);
    auto& deck = deckFor(deckIndex);
    const auto duration = std::max(0.0, deck.transport.getLengthInSeconds());
    deck.transport.setPosition(std::clamp(positionSeconds, 0.0, duration));
}

bool AudioEngine::isDeckPlaying(int deckIndex) const noexcept {
    return (deckIndex == 0 || deckIndex == 1) && deckFor(deckIndex).transport.isPlaying();
}

bool AudioEngine::isAudioRunning() const noexcept {
    return audioRunning.load(std::memory_order_acquire);
}

void AudioEngine::shutdown() {
    std::lock_guard<std::mutex> lock(lifecycleMutex);

    autoFadeActive.store(false, std::memory_order_release);
    deckA.transport.stop();
    deckB.transport.stop();
    deckA.level.store(0.0F, std::memory_order_relaxed);
    deckB.level.store(0.0F, std::memory_order_relaxed);
    masterLevel.store(0.0F, std::memory_order_relaxed);

    if (deviceManager) {
        deviceManager->removeAudioCallback(&sourcePlayer);
        sourcePlayer.setSource(nullptr);
        deviceManager->closeAudioDevice();
    }

    deckA.transport.setSource(nullptr);
    deckB.transport.setSource(nullptr);
    deckA.readerSource.reset();
    deckB.readerSource.reset();
    deckA.loaded.store(false, std::memory_order_release);
    deckB.loaded.store(false, std::memory_order_release);
    deckA.cuePositionSeconds.store(0.0, std::memory_order_release);
    deckB.cuePositionSeconds.store(0.0, std::memory_order_release);

    audioRunning.store(false, std::memory_order_release);
    __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "Audio engine shutdown complete.");
}

void AudioEngine::updateDeckEqIfNeeded(DeckChannel& deck, double sampleRate) noexcept {
    if (!deck.eqDirty.exchange(false, std::memory_order_acq_rel)) {
        return;
    }

    const auto safeRate = std::max(8000.0, sampleRate);
    const auto maxFreq = safeRate * 0.45;
    const auto lowGain = dbToLinear(deck.eqLowDb.load(std::memory_order_relaxed));
    const auto midGain = dbToLinear(deck.eqMidDb.load(std::memory_order_relaxed));
    const auto highGain = dbToLinear(deck.eqHighDb.load(std::memory_order_relaxed));

    const auto lowCoeff = juce::IIRCoefficients::makeLowShelf(safeRate, std::min(kLowShelfHz, maxFreq), kShelfQ, lowGain);
    const auto midCoeff = juce::IIRCoefficients::makePeakFilter(safeRate, std::min(kMidPeakHz, maxFreq), kMidQ, midGain);
    const auto highCoeff = juce::IIRCoefficients::makeHighShelf(safeRate, std::min(kHighShelfHz, maxFreq), kShelfQ, highGain);

    for (int ch = 0; ch < 2; ++ch) {
        deck.lowFilter[ch].setCoefficients(lowCoeff);
        deck.midFilter[ch].setCoefficients(midCoeff);
        deck.highFilter[ch].setCoefficients(highCoeff);
    }
}

void AudioEngine::processDeckChunk(DeckChannel& deck, int numSamples, double sampleRate, float& peakOut) noexcept {
    deck.buffer.clear(0, numSamples);
    juce::AudioSourceChannelInfo deckInfo(&deck.buffer, 0, numSamples);
    deck.transport.getNextAudioBlock(deckInfo);

    if (deck.filterResetNeeded.exchange(false, std::memory_order_acq_rel)) {
        for (int ch = 0; ch < 2; ++ch) {
            deck.lowFilter[ch].reset();
            deck.midFilter[ch].reset();
            deck.highFilter[ch].reset();
        }
    }
    updateDeckEqIfNeeded(deck, sampleRate);

    const auto channelGain = deck.volume.load(std::memory_order_relaxed) *
        dbToLinear(deck.gainDb.load(std::memory_order_relaxed));

    float peak = 0.0F;
    for (int ch = 0; ch < 2; ++ch) {
        auto* samples = deck.buffer.getWritePointer(ch);
        deck.lowFilter[ch].processSamples(samples, numSamples);
        deck.midFilter[ch].processSamples(samples, numSamples);
        deck.highFilter[ch].processSamples(samples, numSamples);

        for (int i = 0; i < numSamples; ++i) {
            const auto value = samples[i] * channelGain;
            samples[i] = value;
            const auto absVal = std::fabs(value);
            if (absVal > peak) {
                peak = absVal;
            }
        }
    }
    peakOut = peak;
}

void AudioEngine::prepareToPlay(int samplesPerBlockExpected, double sampleRate) {
    const auto actualSampleRate = sampleRate > 0.0 ? sampleRate : 44100.0;
    const auto capacity = std::max(samplesPerBlockExpected, 1024);
    currentSampleRate.store(actualSampleRate, std::memory_order_release);

    deckA.buffer.setSize(2, capacity, false, false, true);
    deckB.buffer.setSize(2, capacity, false, false, true);
    for (int ch = 0; ch < 2; ++ch) {
        deckA.lowFilter[ch].reset();
        deckA.midFilter[ch].reset();
        deckA.highFilter[ch].reset();
        deckB.lowFilter[ch].reset();
        deckB.midFilter[ch].reset();
        deckB.highFilter[ch].reset();
    }
    deckA.eqDirty.store(true, std::memory_order_release);
    deckB.eqDirty.store(true, std::memory_order_release);

    deckA.transport.prepareToPlay(capacity, actualSampleRate);
    deckB.transport.prepareToPlay(capacity, actualSampleRate);
}

void AudioEngine::releaseResources() {
    deckA.transport.releaseResources();
    deckB.transport.releaseResources();
    deckA.buffer.setSize(0, 0);
    deckB.buffer.setSize(0, 0);
}

void AudioEngine::getNextAudioBlock(const juce::AudioSourceChannelInfo& info) {
    if (info.buffer == nullptr || info.numSamples <= 0) {
        return;
    }

    auto* output = info.buffer;
    output->clear(info.startSample, info.numSamples);

    const auto bufferCapacity = std::min(deckA.buffer.getNumSamples(), deckB.buffer.getNumSamples());
    if (bufferCapacity <= 0) {
        return;
    }

    const auto sampleRate = currentSampleRate.load(std::memory_order_relaxed);
    const auto safeRate = sampleRate > 0.0 ? sampleRate : 44100.0;
    const auto outputChannels = output->getNumChannels();
    const auto masterGain = masterVolume.load(std::memory_order_relaxed);

    float deckABlockPeak = 0.0F;
    float deckBBlockPeak = 0.0F;
    float masterBlockPeak = 0.0F;

    int processed = 0;
    while (processed < info.numSamples) {
        const auto chunkSize = std::min(info.numSamples - processed, bufferCapacity);

        float chunkPeakA = 0.0F;
        float chunkPeakB = 0.0F;
        processDeckChunk(deckA, chunkSize, safeRate, chunkPeakA);
        processDeckChunk(deckB, chunkSize, safeRate, chunkPeakB);
        deckABlockPeak = std::max(deckABlockPeak, chunkPeakA);
        deckBBlockPeak = std::max(deckBBlockPeak, chunkPeakB);

        const auto fading = autoFadeActive.load(std::memory_order_acquire);
        auto x = crossfader.load(std::memory_order_relaxed);
        const auto targetX = autoFadeTarget.load(std::memory_order_relaxed);
        const auto stepPerSample = fading
            ? static_cast<float>(autoFadeRatePerSecond.load(std::memory_order_relaxed) / safeRate)
            : 0.0F;

        if (!fading) {
            const auto gainA = std::cos(x * juce::MathConstants<float>::halfPi);
            const auto gainB = std::sin(x * juce::MathConstants<float>::halfPi);
            for (int channel = 0; channel < outputChannels; ++channel) {
                const auto sourceChannel = channel < 2 ? channel : 0;
                auto* destination = output->getWritePointer(channel, info.startSample + processed);
                const auto* a = deckA.buffer.getReadPointer(sourceChannel);
                const auto* b = deckB.buffer.getReadPointer(sourceChannel);

                for (int sample = 0; sample < chunkSize; ++sample) {
                    const auto mixed = std::clamp((a[sample] * gainA + b[sample] * gainB) * masterGain, -1.0F, 1.0F);
                    destination[sample] = mixed;
                    masterBlockPeak = std::max(masterBlockPeak, std::fabs(mixed));
                }
            }
        } else {
            const auto* aL = deckA.buffer.getReadPointer(0);
            const auto* aR = deckA.buffer.getReadPointer(1);
            const auto* bL = deckB.buffer.getReadPointer(0);
            const auto* bR = deckB.buffer.getReadPointer(1);
            auto* outL = outputChannels > 0 ? output->getWritePointer(0, info.startSample + processed) : nullptr;
            auto* outR = outputChannels > 1 ? output->getWritePointer(1, info.startSample + processed) : nullptr;

            bool finished = false;
            for (int sample = 0; sample < chunkSize; ++sample) {
                if (x < targetX) {
                    x = std::min(targetX, x + stepPerSample);
                    if (x >= targetX) finished = true;
                } else if (x > targetX) {
                    x = std::max(targetX, x - stepPerSample);
                    if (x <= targetX) finished = true;
                } else {
                    finished = true;
                }

                const auto gainA = std::cos(x * juce::MathConstants<float>::halfPi);
                const auto gainB = std::sin(x * juce::MathConstants<float>::halfPi);

                if (outL != nullptr) {
                    const auto mixedL = std::clamp((aL[sample] * gainA + bL[sample] * gainB) * masterGain, -1.0F, 1.0F);
                    outL[sample] = mixedL;
                    masterBlockPeak = std::max(masterBlockPeak, std::fabs(mixedL));
                }
                if (outR != nullptr) {
                    const auto mixedR = std::clamp((aR[sample] * gainA + bR[sample] * gainB) * masterGain, -1.0F, 1.0F);
                    outR[sample] = mixedR;
                    masterBlockPeak = std::max(masterBlockPeak, std::fabs(mixedR));
                }
            }

            crossfader.store(x, std::memory_order_relaxed);
            if (finished) {
                autoFadeActive.store(false, std::memory_order_release);
            }
        }

        processed += chunkSize;
    }

    updateMeterLevel(deckA.level, deckABlockPeak);
    updateMeterLevel(deckB.level, deckBBlockPeak);
    updateMeterLevel(masterLevel, masterBlockPeak);
}

AudioEngine& getAudioEngine() {
    static AudioEngine engine;
    return engine;
}
