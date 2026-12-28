#include "AudioEngine.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <stdexcept>
#include <thread>
#include <android/log.h>

namespace {
constexpr float kMinGainDb = -12.0F;
constexpr float kMaxGainDb = 12.0F;
constexpr float kMinEqDb = -18.0F;
constexpr float kMaxEqDb = 12.0F;
constexpr float kMinFadeDurationSec = 1.0F;
constexpr float kMaxFadeDurationSec = 30.0F;

// Authentic DJ 3-band EQ frequencies + subsonic DC/rumble protection
constexpr double kPi64 = 3.14159265358979323846;
constexpr double kSubsonicHpfHz = 28.0;
constexpr double kLowShelfHz = 110.0;
constexpr double kMidPeakHz = 1000.0;
constexpr double kHighShelfHz = 5000.0;
constexpr double kButterworthQ = 0.70710678118654752440;
constexpr double kMidQ = 0.85;
constexpr double kEqUnityDeadbandDb = 0.05;
constexpr float kEqMaxStepDbPerSubBlock = 0.45F;
constexpr int kEqSubBlockSamples = 32;

constexpr double kEndOfTrackToleranceSeconds = 0.05;
constexpr double kGainSmoothingTimeSeconds = 0.008;
constexpr double kMaxSamplePadSeconds = 60.0;
constexpr float kSoftClipThreshold = 0.92F;
constexpr float kSoftClipHeadroom = 0.075F;

float dbToLinear(float db) noexcept {
    return std::pow(10.0F, db / 20.0F);
}

float linearToDb(float linear) noexcept {
    if (linear <= 1e-6F) {
        return -120.0F;
    }
    return 20.0F * std::log10(linear);
}

void updateMeterLevel(std::atomic<float>& target, float blockPeak) noexcept {
    const auto clamped = std::clamp(blockPeak, 0.0F, 1.0F);
    const auto previous = target.load(std::memory_order_relaxed);
    const auto smoothed = clamped > previous ? clamped : previous * 0.84F;
    target.store(smoothed < 0.001F ? 0.0F : smoothed, std::memory_order_relaxed);
}
} // namespace

void AudioEngine::StereoPeakLimiter::prepare(
    double sampleRate,
    float thresh,
    float ceil,
    double attackMs,
    double holdMs,
    double releaseMs
) noexcept {
    const double sr = std::max(8000.0, sampleRate);
    threshold = thresh;
    ceiling = ceil;
    attackCoeff = static_cast<float>(1.0 - std::exp(-1.0 / std::max(1.0, (attackMs * 0.001) * sr)));
    releaseCoeff = static_cast<float>(1.0 - std::exp(-1.0 / std::max(1.0, (releaseMs * 0.001) * sr)));
    holdSamples = std::max(0, static_cast<int>(std::llround((holdMs * 0.001) * sr)));
    reset();
}

void AudioEngine::StereoPeakLimiter::reset() noexcept {
    envelope = 0.0F;
    currentGain = 1.0F;
    holdSamplesRemaining = 0;
}

float AudioEngine::StereoPeakLimiter::processSample(float& l, float& r) noexcept {
    const float peak = std::max(std::fabs(l), std::fabs(r));
    if (peak > envelope) {
        envelope += attackCoeff * (peak - envelope);
        holdSamplesRemaining = holdSamples;
    } else if (holdSamplesRemaining > 0) {
        --holdSamplesRemaining;
    } else {
        envelope += releaseCoeff * (peak - envelope);
    }

    float targetGain = 1.0F;
    if (envelope > threshold) {
        targetGain = ceiling / std::max(envelope, ceiling);
    }
    const float instantRequired = (peak > ceiling) ? (ceiling / peak) : 1.0F;
    const float desiredGain = std::min(targetGain, instantRequired);

    if (desiredGain < currentGain) {
        currentGain = desiredGain;
    } else {
        currentGain += releaseCoeff * (desiredGain - currentGain);
    }

    l = std::clamp(l * currentGain, -0.995F, 0.995F);
    r = std::clamp(r * currentGain, -0.995F, 0.995F);
    return currentGain;
}

AudioEngine::~AudioEngine() {
    shutdown();
    readAheadThread.stopThread(2000);
}

float AudioEngine::softClipMasterSample(float x) noexcept {
    const float absX = std::fabs(x);
    if (absX <= kSoftClipThreshold) {
        return x;
    }
    const float excess = (absX - kSoftClipThreshold) / kSoftClipHeadroom;
    const float limited = kSoftClipThreshold + kSoftClipHeadroom * std::tanh(excess);
    return x < 0.0F ? -limited : limited;
}

void AudioEngine::evaluateFadeCurve(int curveMode, float rawX, float& outGainA, float& outGainB) noexcept {
    const auto x = std::clamp(rawX, 0.0F, 1.0F);
    switch (curveMode) {
        case static_cast<int>(FadeCurve::Linear): {
            outGainA = 1.0F - x;
            outGainB = x;
            break;
        }
        case static_cast<int>(FadeCurve::Smooth): {
            const auto f = 0.5F * (1.0F - std::cos(juce::MathConstants<float>::pi * x));
            outGainA = 1.0F - f;
            outGainB = f;
            break;
        }
        case static_cast<int>(FadeCurve::SharpCut): {
            constexpr float k = 20.0F;
            const auto sigMin = 1.0F / (1.0F + std::exp(0.5F * k));
            const auto sigMax = 1.0F / (1.0F + std::exp(-0.5F * k));
            const auto sig = 1.0F / (1.0F + std::exp(-k * (x - 0.5F)));
            const auto f = std::clamp((sig - sigMin) / (sigMax - sigMin), 0.0F, 1.0F);
            outGainA = 1.0F - f;
            outGainB = f;
            break;
        }
        case static_cast<int>(FadeCurve::SCurve): {
            const auto f = x * x * x * (x * (6.0F * x - 15.0F) + 10.0F);
            outGainA = 1.0F - f;
            outGainB = f;
            break;
        }
        case static_cast<int>(FadeCurve::ConstantPower):
        default: {
            outGainA = std::cos(x * juce::MathConstants<float>::halfPi);
            outGainB = std::sin(x * juce::MathConstants<float>::halfPi);
            break;
        }
    }
}

void AudioEngine::configureHighPass64(Biquad64& filter, double sampleRate, double cutoffHz, double q) noexcept {
    const double sr = std::max(8000.0, sampleRate);
    const double fc = std::clamp(cutoffHz, 10.0, sr * 0.45);
    const double w0 = 2.0 * kPi64 * fc / sr;
    const double cosw = std::cos(w0);
    const double sinw = std::sin(w0);
    const double alpha = sinw / (2.0 * std::max(0.1, q));
    const double a0 = 1.0 + alpha;

    filter.b0 = ((1.0 + cosw) * 0.5) / a0;
    filter.b1 = (-(1.0 + cosw)) / a0;
    filter.b2 = filter.b0;
    filter.a1 = (-2.0 * cosw) / a0;
    filter.a2 = (1.0 - alpha) / a0;
    filter.bypass = false;
}

void AudioEngine::configureLowShelf64(Biquad64& filter, double sampleRate, double cutoffHz, double q, double gainDb) noexcept {
    if (std::fabs(gainDb) < kEqUnityDeadbandDb) {
        filter.setUnity();
        return;
    }
    const double sr = std::max(8000.0, sampleRate);
    const double fc = std::clamp(cutoffHz, 20.0, sr * 0.45);
    const double A = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * kPi64 * fc / sr;
    const double cosw = std::cos(w0);
    const double sinw = std::sin(w0);
    const double alpha = sinw / (2.0 * std::max(0.1, q));
    const double twoSqrtAAlpha = 2.0 * std::sqrt(A) * alpha;

    const double a0 = (A + 1.0) + (A - 1.0) * cosw + twoSqrtAAlpha;
    filter.b0 = (A * ((A + 1.0) - (A - 1.0) * cosw + twoSqrtAAlpha)) / a0;
    filter.b1 = (2.0 * A * ((A - 1.0) - (A + 1.0) * cosw)) / a0;
    filter.b2 = (A * ((A + 1.0) - (A - 1.0) * cosw - twoSqrtAAlpha)) / a0;
    filter.a1 = (-2.0 * ((A - 1.0) + (A + 1.0) * cosw)) / a0;
    filter.a2 = ((A + 1.0) + (A - 1.0) * cosw - twoSqrtAAlpha) / a0;
    filter.bypass = false;
}

void AudioEngine::configurePeak64(Biquad64& filter, double sampleRate, double centerHz, double q, double gainDb) noexcept {
    if (std::fabs(gainDb) < kEqUnityDeadbandDb) {
        filter.setUnity();
        return;
    }
    const double sr = std::max(8000.0, sampleRate);
    const double fc = std::clamp(centerHz, 40.0, sr * 0.45);
    const double A = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * kPi64 * fc / sr;
    const double cosw = std::cos(w0);
    const double sinw = std::sin(w0);
    const double alpha = sinw / (2.0 * std::max(0.1, q));

    const double a0 = 1.0 + alpha / A;
    filter.b0 = (1.0 + alpha * A) / a0;
    filter.b1 = (-2.0 * cosw) / a0;
    filter.b2 = (1.0 - alpha * A) / a0;
    filter.a1 = (-2.0 * cosw) / a0;
    filter.a2 = (1.0 - alpha / A) / a0;
    filter.bypass = false;
}

void AudioEngine::configureHighShelf64(Biquad64& filter, double sampleRate, double cutoffHz, double q, double gainDb) noexcept {
    if (std::fabs(gainDb) < kEqUnityDeadbandDb) {
        filter.setUnity();
        return;
    }
    const double sr = std::max(8000.0, sampleRate);
    const double fc = std::clamp(cutoffHz, 200.0, sr * 0.45);
    const double A = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * kPi64 * fc / sr;
    const double cosw = std::cos(w0);
    const double sinw = std::sin(w0);
    const double alpha = sinw / (2.0 * std::max(0.1, q));
    const double twoSqrtAAlpha = 2.0 * std::sqrt(A) * alpha;

    const double a0 = (A + 1.0) - (A - 1.0) * cosw + twoSqrtAAlpha;
    filter.b0 = (A * ((A + 1.0) + (A - 1.0) * cosw + twoSqrtAAlpha)) / a0;
    filter.b1 = (-2.0 * A * ((A - 1.0) + (A + 1.0) * cosw)) / a0;
    filter.b2 = (A * ((A + 1.0) + (A - 1.0) * cosw - twoSqrtAAlpha)) / a0;
    filter.a1 = (2.0 * ((A - 1.0) - (A + 1.0) * cosw)) / a0;
    filter.a2 = ((A + 1.0) - (A - 1.0) * cosw - twoSqrtAAlpha) / a0;
    filter.bypass = false;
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

bool AudioEngine::isValidPadIndex(int padIndex) noexcept {
    return padIndex >= 0 && padIndex < kNumSamplePads;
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
    deck.preFaderPeak.store(0.0F, std::memory_order_relaxed);
    deck.loaded.store(true, std::memory_order_release);

    return {};
}

std::string AudioEngine::loadSamplePadFromBytes(int padIndex, const void* data, std::size_t sizeBytes) {
    if (!isValidPadIndex(padIndex)) {
        return "Index de Pad invalide (1-9).";
    }
    if (data == nullptr || sizeBytes == 0) {
        return "Données audio vides pour ce Pad.";
    }

    std::lock_guard<std::mutex> lock(lifecycleMutex);
    if (!juceInitialised.load(std::memory_order_acquire)) {
        formatManager.registerBasicFormats();
        if (!readAheadThread.isThreadRunning()) {
            readAheadThread.startThread();
        }
        juceInitialised.store(true, std::memory_order_release);
    }

    auto stream = std::make_unique<juce::MemoryInputStream>(data, sizeBytes, true);
    auto reader = std::unique_ptr<juce::AudioFormatReader>(
        formatManager.createReaderFor(std::move(stream))
    );
    if (!reader) {
        return "Format audio non pris en charge ou fichier illisible.";
    }

    const double sourceRate = reader->sampleRate > 0.0 ? reader->sampleRate : 44100.0;
    const auto maxFrames = static_cast<juce::int64>(std::llround(sourceRate * kMaxSamplePadSeconds));
    const auto framesToRead = static_cast<int>(std::min<juce::int64>(reader->lengthInSamples, maxFrames));
    if (framesToRead <= 0) {
        return "Échantillon audio vide (0 échantillon).";
    }

    auto& pad = samplePads[static_cast<std::size_t>(padIndex)];
    const int currentSlot = pad.activeSlot.load(std::memory_order_acquire);
    const int nextSlot = (currentSlot == 0) ? 1 : 0;

    for (int attempt = 0; attempt < 50 && pad.audioReadingSlot.load(std::memory_order_acquire) == nextSlot; ++attempt) {
        std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }

    auto& targetSlot = pad.slots[nextSlot];
    targetSlot.buffer.setSize(2, framesToRead, false, true, false);
    if (!reader->read(&targetSlot.buffer, 0, framesToRead, 0, true, true)) {
        targetSlot.buffer.setSize(0, 0);
        targetSlot.numSamples = 0;
        return "Échec du décodage audio de l'échantillon.";
    }
    if (reader->numChannels == 1) {
        targetSlot.buffer.copyFrom(1, 0, targetSlot.buffer, 0, 0, framesToRead);
    }
    targetSlot.numSamples = framesToRead;
    targetSlot.sampleRate = sourceRate;

    pad.pendingCommand.store(2, std::memory_order_release);
    pad.commandSeq.fetch_add(1, std::memory_order_release);
    pad.durationSeconds.store(static_cast<double>(framesToRead) / sourceRate, std::memory_order_release);
    pad.activeSlot.store(nextSlot, std::memory_order_release);
    pad.playingState.store(false, std::memory_order_release);

    __android_log_print(
        ANDROID_LOG_INFO,
        "BPMDSK-Audio",
        "Sample Pad %d loaded: %d frames @ %.0f Hz (%.2fs).",
        padIndex + 1,
        framesToRead,
        sourceRate,
        static_cast<double>(framesToRead) / sourceRate
    );
    return {};
}

void AudioEngine::unloadSamplePad(int padIndex) {
    if (!isValidPadIndex(padIndex)) {
        return;
    }
    std::lock_guard<std::mutex> lock(lifecycleMutex);
    auto& pad = samplePads[static_cast<std::size_t>(padIndex)];
    pad.pendingCommand.store(2, std::memory_order_release);
    pad.commandSeq.fetch_add(1, std::memory_order_release);
    pad.activeSlot.store(-1, std::memory_order_release);
    pad.playingState.store(false, std::memory_order_release);
    pad.durationSeconds.store(0.0, std::memory_order_release);

    for (int attempt = 0; attempt < 50 && pad.audioReadingSlot.load(std::memory_order_acquire) >= 0; ++attempt) {
        std::this_thread::sleep_for(std::chrono::milliseconds(1));
    }
    for (auto& slot : pad.slots) {
        slot.buffer.setSize(0, 0);
        slot.numSamples = 0;
    }
}

std::string AudioEngine::triggerSamplePad(int padIndex) {
    if (!isValidPadIndex(padIndex)) {
        return "Index de Pad invalide.";
    }
    auto& pad = samplePads[static_cast<std::size_t>(padIndex)];
    if (pad.activeSlot.load(std::memory_order_acquire) < 0) {
        return "Chargez un échantillon dans ce Pad avant la lecture.";
    }

    if (!audioRunning.load(std::memory_order_acquire)) {
        std::lock_guard<std::mutex> lock(lifecycleMutex);
        try {
            ensureAudioOutput();
        } catch (const std::exception& error) {
            return error.what();
        }
    }

    pad.pendingCommand.store(1, std::memory_order_release);
    pad.commandSeq.fetch_add(1, std::memory_order_release);
    return {};
}

void AudioEngine::releaseSamplePad(int padIndex) noexcept {
    if (!isValidPadIndex(padIndex)) {
        return;
    }
    auto& pad = samplePads[static_cast<std::size_t>(padIndex)];
    if (pad.triggerMode.load(std::memory_order_relaxed) == static_cast<int>(SampleTriggerMode::Hold)) {
        pad.pendingCommand.store(2, std::memory_order_release);
        pad.commandSeq.fetch_add(1, std::memory_order_release);
    }
}

void AudioEngine::stopSamplePad(int padIndex) noexcept {
    if (!isValidPadIndex(padIndex)) {
        return;
    }
    auto& pad = samplePads[static_cast<std::size_t>(padIndex)];
    pad.pendingCommand.store(2, std::memory_order_release);
    pad.commandSeq.fetch_add(1, std::memory_order_release);
}

void AudioEngine::stopAllSamplePads() noexcept {
    for (auto& pad : samplePads) {
        pad.pendingCommand.store(2, std::memory_order_release);
        pad.commandSeq.fetch_add(1, std::memory_order_release);
    }
}

void AudioEngine::setSamplePadVolume(int padIndex, float volume) noexcept {
    if (!isValidPadIndex(padIndex)) {
        return;
    }
    samplePads[static_cast<std::size_t>(padIndex)].volume.store(
        std::clamp(volume, 0.0F, 1.0F),
        std::memory_order_relaxed
    );
}

void AudioEngine::setSamplePadMode(int padIndex, int mode) noexcept {
    if (!isValidPadIndex(padIndex)) {
        return;
    }
    samplePads[static_cast<std::size_t>(padIndex)].triggerMode.store(
        std::clamp(mode, 0, 2),
        std::memory_order_relaxed
    );
}

bool AudioEngine::isSamplePadLoaded(int padIndex) const noexcept {
    if (!isValidPadIndex(padIndex)) {
        return false;
    }
    return samplePads[static_cast<std::size_t>(padIndex)].activeSlot.load(std::memory_order_acquire) >= 0;
}

bool AudioEngine::isSamplePadPlaying(int padIndex) const noexcept {
    if (!isValidPadIndex(padIndex)) {
        return false;
    }
    return samplePads[static_cast<std::size_t>(padIndex)].playingState.load(std::memory_order_relaxed);
}

int AudioEngine::getSamplePadsPlayingMask() const noexcept {
    int mask = 0;
    for (int i = 0; i < kNumSamplePads; ++i) {
        if (samplePads[static_cast<std::size_t>(i)].playingState.load(std::memory_order_relaxed)) {
            mask |= (1 << i);
        }
    }
    return mask;
}

double AudioEngine::getSamplePadDurationSeconds(int padIndex) const noexcept {
    if (!isValidPadIndex(padIndex)) {
        return 0.0;
    }
    return samplePads[static_cast<std::size_t>(padIndex)].durationSeconds.load(std::memory_order_relaxed);
}

bool AudioEngine::isAnySamplePadPlaying() const noexcept {
    return getSamplePadsPlayingMask() != 0;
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
    deck.preFaderPeak.store(0.0F, std::memory_order_relaxed);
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
    if (deck.transport.isPlaying() || isAtEndOfTrack(deck.transport)) {
        deck.transport.stop();
        const auto cuePos = clampCuePosition(deck.cuePositionSeconds.load(std::memory_order_acquire), duration);
        deck.cuePositionSeconds.store(cuePos, std::memory_order_release);
        deck.transport.setPosition(cuePos);
        deck.level.store(0.0F, std::memory_order_relaxed);
        deck.preFaderPeak.store(0.0F, std::memory_order_relaxed);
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
    const auto clamped = std::clamp(value, 0.0F, 1.0F);
    manualCrossfaderSeq.fetch_add(1, std::memory_order_release);
    autoFadeActive.store(false, std::memory_order_release);
    autoFadeProgress.store(0.0F, std::memory_order_relaxed);
    crossfader.store(clamped, std::memory_order_release);

    float gA = 0.0F;
    float gB = 0.0F;
    evaluateFadeCurve(crossfaderCurve.load(std::memory_order_relaxed), clamped, gA, gB);
    lastFadeGainA.store(gA, std::memory_order_relaxed);
    lastFadeGainB.store(gB, std::memory_order_relaxed);
}

float AudioEngine::getCrossfader() const noexcept {
    return crossfader.load(std::memory_order_acquire);
}

void AudioEngine::setCrossfaderCurve(int curveMode) noexcept {
    const auto clampedCurve = std::clamp(curveMode, 0, 4);
    crossfaderCurve.store(clampedCurve, std::memory_order_relaxed);
    float gA = 0.0F;
    float gB = 0.0F;
    evaluateFadeCurve(clampedCurve, crossfader.load(std::memory_order_acquire), gA, gB);
    lastFadeGainA.store(gA, std::memory_order_relaxed);
    lastFadeGainB.store(gB, std::memory_order_relaxed);
}

int AudioEngine::getCrossfaderCurve() const noexcept {
    return crossfaderCurve.load(std::memory_order_relaxed);
}

void AudioEngine::startAutoFade(int direction, float durationSeconds, int curveMode) noexcept {
    const auto clampedCurve = std::clamp(curveMode, 0, 4);
    const auto clampedDuration = std::clamp(durationSeconds, kMinFadeDurationSec, kMaxFadeDurationSec);
    const auto targetX = (direction == 0) ? 1.0F : 0.0F;
    const auto startX = crossfader.load(std::memory_order_acquire);

    crossfaderCurve.store(clampedCurve, std::memory_order_relaxed);
    autoFadeDurationSeconds.store(clampedDuration, std::memory_order_relaxed);

    if (std::fabs(targetX - startX) < 0.005F) {
        autoFadeActive.store(false, std::memory_order_release);
        crossfader.store(targetX, std::memory_order_release);
        autoFadeProgress.store(1.0F, std::memory_order_relaxed);
        float gA = 0.0F;
        float gB = 0.0F;
        evaluateFadeCurve(clampedCurve, targetX, gA, gB);
        lastFadeGainA.store(gA, std::memory_order_relaxed);
        lastFadeGainB.store(gB, std::memory_order_relaxed);
        return;
    }

    autoFadeStartX.store(startX, std::memory_order_relaxed);
    autoFadeTargetX.store(targetX, std::memory_order_relaxed);
    autoFadeProgress.store(0.0F, std::memory_order_relaxed);
    autoFadeStartSeq.fetch_add(1, std::memory_order_release);
    autoFadeActive.store(true, std::memory_order_release);
}

void AudioEngine::cancelAutoFade() noexcept {
    manualCrossfaderSeq.fetch_add(1, std::memory_order_release);
    autoFadeActive.store(false, std::memory_order_release);
    autoFadeProgress.store(0.0F, std::memory_order_relaxed);
}

void AudioEngine::triggerAutoFade(float targetValue, float durationSeconds) noexcept {
    const auto direction = targetValue >= 0.5F ? 0 : 1;
    startAutoFade(direction, durationSeconds, crossfaderCurve.load(std::memory_order_relaxed));
}

bool AudioEngine::isAutoFadeActive() const noexcept {
    return autoFadeActive.load(std::memory_order_acquire);
}

float AudioEngine::getAutoFadeProgress() const noexcept {
    return autoFadeProgress.load(std::memory_order_relaxed);
}

float AudioEngine::getDeckFadeGain(int deckIndex) const noexcept {
    if (deckIndex == 0) return lastFadeGainA.load(std::memory_order_relaxed);
    if (deckIndex == 1) return lastFadeGainB.load(std::memory_order_relaxed);
    return 0.0F;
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

float AudioEngine::getDeckPreFaderPeak(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) {
        return 0.0F;
    }
    return deckFor(deckIndex).preFaderPeak.load(std::memory_order_relaxed);
}

float AudioEngine::getSampleMixLevel() const noexcept {
    return sampleMixLevel.load(std::memory_order_relaxed);
}

float AudioEngine::getMasterLevel() const noexcept {
    return masterLevel.load(std::memory_order_relaxed);
}

float AudioEngine::getMasterLimiterGainReductionDb() const noexcept {
    return masterLimiterGainReductionDb.load(std::memory_order_relaxed);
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
    deck.filterResetNeeded.store(true, std::memory_order_release);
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
    autoFadeProgress.store(0.0F, std::memory_order_relaxed);
    stopAllSamplePads();
    deckA.transport.stop();
    deckB.transport.stop();
    deckA.level.store(0.0F, std::memory_order_relaxed);
    deckB.level.store(0.0F, std::memory_order_relaxed);
    deckA.preFaderPeak.store(0.0F, std::memory_order_relaxed);
    deckB.preFaderPeak.store(0.0F, std::memory_order_relaxed);
    sampleMixLevel.store(0.0F, std::memory_order_relaxed);
    masterLevel.store(0.0F, std::memory_order_relaxed);
    masterLimiterGainReductionDb.store(0.0F, std::memory_order_relaxed);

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

    for (auto& pad : samplePads) {
        pad.activeSlot.store(-1, std::memory_order_release);
        pad.audioReadingSlot.store(-1, std::memory_order_release);
        pad.playingState.store(false, std::memory_order_release);
        pad.durationSeconds.store(0.0, std::memory_order_release);
        pad.playing = false;
        pad.fadingOut = false;
        pad.readPosition = 0.0;
        pad.envelopeGain = 0.0F;
        pad.playingSlot = -1;
        for (auto& slot : pad.slots) {
            slot.buffer.setSize(0, 0);
            slot.numSamples = 0;
        }
    }

    audioRunning.store(false, std::memory_order_release);
    __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "Audio engine shutdown complete.");
}

void AudioEngine::updateDeckFilters(DeckChannel& deck, double sampleRate, bool forceUpdate) noexcept {
    const auto safeRate = std::max(8000.0, sampleRate);
    const bool rateChanged = std::fabs(deck.preparedSampleRate - safeRate) > 1.0;

    if (rateChanged) {
        deck.preparedSampleRate = safeRate;
        for (int ch = 0; ch < 2; ++ch) {
            configureHighPass64(deck.subsonicHpf[ch], safeRate, kSubsonicHpfHz, kButterworthQ);
        }
        forceUpdate = true;
    }

    const float targetLow = deck.eqLowDb.load(std::memory_order_relaxed);
    const float targetMid = deck.eqMidDb.load(std::memory_order_relaxed);
    const float targetHigh = deck.eqHighDb.load(std::memory_order_relaxed);

    auto stepToward = [](float current, float target, float maxDelta) noexcept -> float {
        const float diff = target - current;
        if (std::fabs(diff) <= maxDelta) {
            return target;
        }
        return current + (diff > 0.0F ? maxDelta : -maxDelta);
    };

    const float nextLow = forceUpdate ? targetLow : stepToward(deck.smoothedLowDb, targetLow, kEqMaxStepDbPerSubBlock);
    const float nextMid = forceUpdate ? targetMid : stepToward(deck.smoothedMidDb, targetMid, kEqMaxStepDbPerSubBlock);
    const float nextHigh = forceUpdate ? targetHigh : stepToward(deck.smoothedHighDb, targetHigh, kEqMaxStepDbPerSubBlock);

    const bool lowChanged = forceUpdate || std::fabs(nextLow - deck.smoothedLowDb) > 1e-4F;
    const bool midChanged = forceUpdate || std::fabs(nextMid - deck.smoothedMidDb) > 1e-4F;
    const bool highChanged = forceUpdate || std::fabs(nextHigh - deck.smoothedHighDb) > 1e-4F;

    if (lowChanged) {
        deck.smoothedLowDb = nextLow;
        for (int ch = 0; ch < 2; ++ch) {
            configureLowShelf64(deck.lowFilter[ch], safeRate, kLowShelfHz, kButterworthQ, static_cast<double>(nextLow));
        }
    }
    if (midChanged) {
        deck.smoothedMidDb = nextMid;
        for (int ch = 0; ch < 2; ++ch) {
            configurePeak64(deck.midFilter[ch], safeRate, kMidPeakHz, kMidQ, static_cast<double>(nextMid));
        }
    }
    if (highChanged) {
        deck.smoothedHighDb = nextHigh;
        for (int ch = 0; ch < 2; ++ch) {
            configureHighShelf64(deck.highFilter[ch], safeRate, kHighShelfHz, kButterworthQ, static_cast<double>(nextHigh));
        }
    }

    const bool settled =
        std::fabs(deck.smoothedLowDb - targetLow) <= 1e-4F &&
        std::fabs(deck.smoothedMidDb - targetMid) <= 1e-4F &&
        std::fabs(deck.smoothedHighDb - targetHigh) <= 1e-4F;
    if (settled) {
        deck.eqDirty.store(false, std::memory_order_release);
    }
}

void AudioEngine::processDeckChunk(
    DeckChannel& deck,
    int numSamples,
    double sampleRate,
    float smoothAlpha,
    float& postFaderPeakOut,
    float& preFaderPeakOut
) noexcept {
    deck.buffer.clear(0, numSamples);
    juce::AudioSourceChannelInfo deckInfo(&deck.buffer, 0, numSamples);
    deck.transport.getNextAudioBlock(deckInfo);

    if (deck.filterResetNeeded.exchange(false, std::memory_order_acq_rel)) {
        for (int ch = 0; ch < 2; ++ch) {
            deck.subsonicHpf[ch].reset();
            deck.lowFilter[ch].reset();
            deck.midFilter[ch].reset();
            deck.highFilter[ch].reset();
        }
        deck.channelLimiter.reset();
        updateDeckFilters(deck, sampleRate, true);
    }

    const float targetInputGain = dbToLinear(deck.gainDb.load(std::memory_order_relaxed));
    const float targetVolume = deck.volume.load(std::memory_order_relaxed);
    float inputGain = deck.smoothedInputGain;
    float chanVolume = deck.smoothedVolume;

    auto* left = deck.buffer.getWritePointer(0);
    auto* right = deck.buffer.getWritePointer(1);
    float prePeak = 0.0F;
    float postPeak = 0.0F;

    int offset = 0;
    while (offset < numSamples) {
        const int subCount = std::min(kEqSubBlockSamples, numSamples - offset);
        if (deck.eqDirty.load(std::memory_order_acquire) || std::fabs(deck.preparedSampleRate - sampleRate) > 1.0) {
            updateDeckFilters(deck, sampleRate, false);
        }

        for (int i = 0; i < subCount; ++i) {
            const int idx = offset + i;
            inputGain += smoothAlpha * (targetInputGain - inputGain);
            chanVolume += smoothAlpha * (targetVolume - chanVolume);

            // Stage 1: Input Trim (GAIN) in floating-point headroom
            double sL = static_cast<double>(left[idx]) * static_cast<double>(inputGain);
            double sR = static_cast<double>(right[idx]) * static_cast<double>(inputGain);

            // Stage 2: 28 Hz Subsonic HPF (removes DC / sub-bass rumble before LOW boost)
            sL = deck.subsonicHpf[0].process(sL);
            sR = deck.subsonicHpf[1].process(sR);

            // Stage 3: 64-bit 3-Band DJ EQ (exact unity bypass at 0 dB)
            sL = deck.lowFilter[0].process(sL);
            sL = deck.midFilter[0].process(sL);
            sL = deck.highFilter[0].process(sL);

            sR = deck.lowFilter[1].process(sR);
            sR = deck.midFilter[1].process(sR);
            sR = deck.highFilter[1].process(sR);

            float fL = static_cast<float>(sL);
            float fR = static_cast<float>(sR);
            prePeak = std::max(prePeak, std::max(std::fabs(fL), std::fabs(fR)));

            // Stage 4: Transparent per-channel peak limiter (unity <= 0.94, prevents GAIN/LOW from clipping or pumping other deck)
            deck.channelLimiter.processSample(fL, fR);

            // Stage 5: Channel Volume Fader (0..1)
            fL *= chanVolume;
            fR *= chanVolume;
            left[idx] = fL;
            right[idx] = fR;
            postPeak = std::max(postPeak, std::max(std::fabs(fL), std::fabs(fR)));
        }

        offset += subCount;
    }

    for (int ch = 0; ch < 2; ++ch) {
        deck.subsonicHpf[ch].flushDenormals();
        deck.lowFilter[ch].flushDenormals();
        deck.midFilter[ch].flushDenormals();
        deck.highFilter[ch].flushDenormals();
    }

    deck.smoothedInputGain = inputGain;
    deck.smoothedVolume = chanVolume;
    preFaderPeakOut = prePeak;
    postFaderPeakOut = postPeak;
}

void AudioEngine::mixSamplePadsIntoChunk(
    int numSamples,
    double outputSampleRate,
    float smoothAlpha,
    float& samplePeakOut
) noexcept {
    sampleMixBuffer.clear(0, numSamples);
    auto* mixL = sampleMixBuffer.getWritePointer(0);
    auto* mixR = sampleMixBuffer.getWritePointer(1);

    const float attackStep = 1.0F / std::max(1.0F, static_cast<float>(0.002 * outputSampleRate));
    const float releaseStep = 1.0F / std::max(1.0F, static_cast<float>(0.004 * outputSampleRate));

    for (auto& pad : samplePads) {
        const int active = pad.activeSlot.load(std::memory_order_acquire);
        const auto seq = pad.commandSeq.load(std::memory_order_acquire);
        if (seq != pad.appliedCommandSeq) {
            const int cmd = pad.pendingCommand.load(std::memory_order_acquire);
            pad.appliedCommandSeq = seq;
            if (cmd == 1 && active >= 0) {
                pad.playing = true;
                pad.fadingOut = false;
                pad.readPosition = 0.0;
                pad.envelopeGain = 0.0F;
                pad.playingSlot = active;
            } else if (cmd == 2) {
                if (pad.playing) {
                    pad.fadingOut = true;
                }
            }
        }

        if (!pad.playing || active < 0 || pad.playingSlot != active) {
            pad.playing = false;
            pad.fadingOut = false;
            pad.playingState.store(false, std::memory_order_relaxed);
            continue;
        }

        pad.audioReadingSlot.store(active, std::memory_order_release);
        if (pad.activeSlot.load(std::memory_order_acquire) != active) {
            pad.audioReadingSlot.store(-1, std::memory_order_release);
            pad.playing = false;
            pad.fadingOut = false;
            pad.playingState.store(false, std::memory_order_relaxed);
            continue;
        }

        const auto& slot = pad.slots[active];
        const int length = slot.numSamples;
        if (length <= 0 || slot.buffer.getNumChannels() < 2) {
            pad.audioReadingSlot.store(-1, std::memory_order_release);
            pad.playing = false;
            pad.fadingOut = false;
            pad.playingState.store(false, std::memory_order_relaxed);
            continue;
        }

        const auto* srcL = slot.buffer.getReadPointer(0);
        const auto* srcR = slot.buffer.getReadPointer(1);
        const double step = slot.sampleRate / std::max(8000.0, outputSampleRate);
        const float targetVol = pad.volume.load(std::memory_order_relaxed);
        const bool isLoop = pad.triggerMode.load(std::memory_order_relaxed) ==
            static_cast<int>(SampleTriggerMode::Loop);

        float vol = pad.smoothedVolume;
        float env = pad.envelopeGain;
        double pos = pad.readPosition;

        for (int i = 0; i < numSamples; ++i) {
            if (!pad.playing) {
                break;
            }

            if (pos >= static_cast<double>(length)) {
                if (isLoop && !pad.fadingOut) {
                    pos = std::fmod(pos, static_cast<double>(length));
                } else {
                    pad.playing = false;
                    pad.fadingOut = false;
                    break;
                }
            }

            const int idx0 = static_cast<int>(pos);
            const float frac = static_cast<float>(pos - static_cast<double>(idx0));
            const int idx1 = (idx0 + 1 < length) ? (idx0 + 1) : (isLoop ? 0 : idx0);

            const float sampleL = srcL[idx0] + frac * (srcL[idx1] - srcL[idx0]);
            const float sampleR = srcR[idx0] + frac * (srcR[idx1] - srcR[idx0]);

            if (pad.fadingOut) {
                env -= releaseStep;
                if (env <= 0.0F) {
                    env = 0.0F;
                    pad.playing = false;
                    pad.fadingOut = false;
                    break;
                }
            } else if (env < 1.0F) {
                env = std::min(1.0F, env + attackStep);
            }

            vol += smoothAlpha * (targetVol - vol);
            const float gain = vol * env;
            mixL[i] += sampleL * gain;
            mixR[i] += sampleR * gain;
            pos += step;
        }

        pad.smoothedVolume = vol;
        pad.envelopeGain = env;
        pad.readPosition = pos;
        pad.audioReadingSlot.store(-1, std::memory_order_release);
        pad.playingState.store(pad.playing && !pad.fadingOut, std::memory_order_relaxed);
    }

    float peak = 0.0F;
    for (int i = 0; i < numSamples; ++i) {
        peak = std::max(peak, std::max(std::fabs(mixL[i]), std::fabs(mixR[i])));
    }
    samplePeakOut = peak;
}

void AudioEngine::prepareToPlay(int samplesPerBlockExpected, double sampleRate) {
    const auto actualSampleRate = sampleRate > 0.0 ? sampleRate : 44100.0;
    const auto capacity = std::max(samplesPerBlockExpected, 1024);
    currentSampleRate.store(actualSampleRate, std::memory_order_release);

    gainSmoothingAlpha = static_cast<float>(1.0 - std::exp(-1.0 / (kGainSmoothingTimeSeconds * actualSampleRate)));
    evaluateFadeCurve(
        crossfaderCurve.load(std::memory_order_relaxed),
        crossfader.load(std::memory_order_acquire),
        smoothedFadeGainA,
        smoothedFadeGainB
    );
    lastFadeGainA.store(smoothedFadeGainA, std::memory_order_relaxed);
    lastFadeGainB.store(smoothedFadeGainB, std::memory_order_relaxed);
    smoothedMasterGain = masterVolume.load(std::memory_order_relaxed);

    auto prepareDeckDsp = [actualSampleRate](DeckChannel& deck) {
        deck.smoothedInputGain = dbToLinear(deck.gainDb.load(std::memory_order_relaxed));
        deck.smoothedVolume = deck.volume.load(std::memory_order_relaxed);
        deck.smoothedLowDb = deck.eqLowDb.load(std::memory_order_relaxed);
        deck.smoothedMidDb = deck.eqMidDb.load(std::memory_order_relaxed);
        deck.smoothedHighDb = deck.eqHighDb.load(std::memory_order_relaxed);
        deck.preparedSampleRate = 0.0;
        for (int ch = 0; ch < 2; ++ch) {
            deck.subsonicHpf[ch].reset();
            deck.lowFilter[ch].reset();
            deck.midFilter[ch].reset();
            deck.highFilter[ch].reset();
        }
        deck.channelLimiter.prepare(actualSampleRate, 0.94F, 0.985F, 0.30, 6.0, 85.0);
        deck.eqDirty.store(true, std::memory_order_release);
    };

    prepareDeckDsp(deckA);
    prepareDeckDsp(deckB);
    updateDeckFilters(deckA, actualSampleRate, true);
    updateDeckFilters(deckB, actualSampleRate, true);
    masterLimiter.prepare(actualSampleRate, 0.92F, 0.985F, 0.25, 8.0, 95.0);

    for (auto& pad : samplePads) {
        pad.smoothedVolume = pad.volume.load(std::memory_order_relaxed);
    }

    deckA.buffer.setSize(2, capacity, false, false, true);
    deckB.buffer.setSize(2, capacity, false, false, true);
    sampleMixBuffer.setSize(2, capacity, false, false, true);

    deckA.transport.prepareToPlay(capacity, actualSampleRate);
    deckB.transport.prepareToPlay(capacity, actualSampleRate);
}

void AudioEngine::releaseResources() {
    deckA.transport.releaseResources();
    deckB.transport.releaseResources();
    deckA.buffer.setSize(0, 0);
    deckB.buffer.setSize(0, 0);
    sampleMixBuffer.setSize(0, 0);
}

void AudioEngine::getNextAudioBlock(const juce::AudioSourceChannelInfo& info) {
    if (info.buffer == nullptr || info.numSamples <= 0) {
        return;
    }

    auto* output = info.buffer;
    output->clear(info.startSample, info.numSamples);

    const auto bufferCapacity = std::min({
        deckA.buffer.getNumSamples(),
        deckB.buffer.getNumSamples(),
        sampleMixBuffer.getNumSamples()
    });
    if (bufferCapacity <= 0) {
        return;
    }

    const auto sampleRate = currentSampleRate.load(std::memory_order_relaxed);
    const auto safeRate = sampleRate > 0.0 ? sampleRate : 44100.0;
    const auto outputChannels = output->getNumChannels();
    const auto targetMasterGain = masterVolume.load(std::memory_order_relaxed);
    const auto alpha = gainSmoothingAlpha;

    float deckABlockPeak = 0.0F;
    float deckBBlockPeak = 0.0F;
    float deckAPrePeak = 0.0F;
    float deckBPrePeak = 0.0F;
    float sampleBlockPeak = 0.0F;
    float masterBlockPeak = 0.0F;
    float minMasterLimiterGain = 1.0F;

    int processed = 0;
    while (processed < info.numSamples) {
        const auto chunkSize = std::min(info.numSamples - processed, bufferCapacity);

        float chunkPeakA = 0.0F;
        float chunkPrePeakA = 0.0F;
        float chunkPeakB = 0.0F;
        float chunkPrePeakB = 0.0F;
        float chunkSamplePeak = 0.0F;
        processDeckChunk(deckA, chunkSize, safeRate, alpha, chunkPeakA, chunkPrePeakA);
        processDeckChunk(deckB, chunkSize, safeRate, alpha, chunkPeakB, chunkPrePeakB);
        deckABlockPeak = std::max(deckABlockPeak, chunkPeakA);
        deckBBlockPeak = std::max(deckBBlockPeak, chunkPeakB);
        deckAPrePeak = std::max(deckAPrePeak, chunkPrePeakA);
        deckBPrePeak = std::max(deckBPrePeak, chunkPrePeakB);

        mixSamplePadsIntoChunk(chunkSize, safeRate, alpha, chunkSamplePeak);
        sampleBlockPeak = std::max(sampleBlockPeak, chunkSamplePeak);

        const auto manualSeqBefore = manualCrossfaderSeq.load(std::memory_order_acquire);
        const auto fading = autoFadeActive.load(std::memory_order_acquire);
        const auto curve = crossfaderCurve.load(std::memory_order_relaxed);
        const auto* aL = deckA.buffer.getReadPointer(0);
        const auto* aR = deckA.buffer.getReadPointer(1);
        const auto* bL = deckB.buffer.getReadPointer(0);
        const auto* bR = deckB.buffer.getReadPointer(1);
        const auto* sL = sampleMixBuffer.getReadPointer(0);
        const auto* sR = sampleMixBuffer.getReadPointer(1);
        auto* outL = outputChannels > 0 ? output->getWritePointer(0, info.startSample + processed) : nullptr;
        auto* outR = outputChannels > 1 ? output->getWritePointer(1, info.startSample + processed) : nullptr;

        if (fading) {
            const auto seq = autoFadeStartSeq.load(std::memory_order_acquire);
            if (seq != appliedAutoFadeSeq) {
                audioFadeStartX = autoFadeStartX.load(std::memory_order_relaxed);
                audioFadeTargetX = autoFadeTargetX.load(std::memory_order_relaxed);
                const auto durSec = std::clamp(
                    autoFadeDurationSeconds.load(std::memory_order_relaxed),
                    kMinFadeDurationSec,
                    kMaxFadeDurationSec
                );
                audioFadeElapsedSamples = 0.0;
                audioFadeTotalSamples = std::max(1.0, static_cast<double>(durSec) * safeRate);
                appliedAutoFadeSeq = seq;
            }

            float currentX = audioFadeStartX;
            float progress = 0.0F;
            for (int sample = 0; sample < chunkSize; ++sample) {
                audioFadeElapsedSamples += 1.0;
                progress = std::clamp(
                    static_cast<float>(audioFadeElapsedSamples / audioFadeTotalSamples),
                    0.0F,
                    1.0F
                );
                currentX = audioFadeStartX + (audioFadeTargetX - audioFadeStartX) * progress;

                float targetGainA = 0.0F;
                float targetGainB = 0.0F;
                evaluateFadeCurve(curve, currentX, targetGainA, targetGainB);

                smoothedFadeGainA += alpha * (targetGainA - smoothedFadeGainA);
                smoothedFadeGainB += alpha * (targetGainB - smoothedFadeGainB);
                smoothedMasterGain += alpha * (targetMasterGain - smoothedMasterGain);

                float sumL = (aL[sample] * smoothedFadeGainA + bL[sample] * smoothedFadeGainB + sL[sample]) * smoothedMasterGain;
                float sumR = (aR[sample] * smoothedFadeGainA + bR[sample] * smoothedFadeGainB + sR[sample]) * smoothedMasterGain;
                const float gr = masterLimiter.processSample(sumL, sumR);
                minMasterLimiterGain = std::min(minMasterLimiterGain, gr);

                if (outL != nullptr) {
                    outL[sample] = sumL;
                    masterBlockPeak = std::max(masterBlockPeak, std::fabs(sumL));
                }
                if (outR != nullptr) {
                    outR[sample] = sumR;
                    masterBlockPeak = std::max(masterBlockPeak, std::fabs(sumR));
                }
            }

            // Guard against race: never overwrite a manual crossfader override or a newer AutoFade command
            if (manualCrossfaderSeq.load(std::memory_order_acquire) == manualSeqBefore &&
                autoFadeActive.load(std::memory_order_acquire) &&
                autoFadeStartSeq.load(std::memory_order_acquire) == appliedAutoFadeSeq) {
                crossfader.store(currentX, std::memory_order_release);
                autoFadeProgress.store(progress, std::memory_order_relaxed);
                if (progress >= 1.0F) {
                    autoFadeActive.store(false, std::memory_order_release);
                }
            }
        } else {
            const auto x = crossfader.load(std::memory_order_acquire);
            float targetGainA = 0.0F;
            float targetGainB = 0.0F;
            evaluateFadeCurve(curve, x, targetGainA, targetGainB);

            for (int sample = 0; sample < chunkSize; ++sample) {
                smoothedFadeGainA += alpha * (targetGainA - smoothedFadeGainA);
                smoothedFadeGainB += alpha * (targetGainB - smoothedFadeGainB);
                smoothedMasterGain += alpha * (targetMasterGain - smoothedMasterGain);

                float sumL = (aL[sample] * smoothedFadeGainA + bL[sample] * smoothedFadeGainB + sL[sample]) * smoothedMasterGain;
                float sumR = (aR[sample] * smoothedFadeGainA + bR[sample] * smoothedFadeGainB + sR[sample]) * smoothedMasterGain;
                const float gr = masterLimiter.processSample(sumL, sumR);
                minMasterLimiterGain = std::min(minMasterLimiterGain, gr);

                if (outL != nullptr) {
                    outL[sample] = sumL;
                    masterBlockPeak = std::max(masterBlockPeak, std::fabs(sumL));
                }
                if (outR != nullptr) {
                    outR[sample] = sumR;
                    masterBlockPeak = std::max(masterBlockPeak, std::fabs(sumR));
                }
            }
        }

        processed += chunkSize;
    }

    lastFadeGainA.store(smoothedFadeGainA, std::memory_order_relaxed);
    lastFadeGainB.store(smoothedFadeGainB, std::memory_order_relaxed);
    updateMeterLevel(deckA.level, deckABlockPeak);
    updateMeterLevel(deckB.level, deckBBlockPeak);
    updateMeterLevel(deckA.preFaderPeak, deckAPrePeak);
    updateMeterLevel(deckB.preFaderPeak, deckBPrePeak);
    updateMeterLevel(sampleMixLevel, sampleBlockPeak);
    updateMeterLevel(masterLevel, masterBlockPeak);
    masterLimiterGainReductionDb.store(
        minMasterLimiterGain < 0.999F ? linearToDb(minMasterLimiterGain) : 0.0F,
        std::memory_order_relaxed
    );
}

AudioEngine& getAudioEngine() {
    static AudioEngine engine;
    return engine;
}
