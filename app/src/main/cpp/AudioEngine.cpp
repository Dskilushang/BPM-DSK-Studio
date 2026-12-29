#include "AudioEngine.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <stdexcept>
#include <thread>
#include <vector>
#include <android/log.h>

namespace {
constexpr float kMinGainDb = -12.0F;
constexpr float kMaxGainDb = 12.0F;
constexpr float kMinEqDb = -18.0F;
constexpr float kMaxEqDb = 12.0F;
constexpr float kMinFadeDurationSec = 1.0F;
constexpr float kMaxFadeDurationSec = 30.0F;
constexpr float kMinPitchPercent = -50.0F;
constexpr float kMaxPitchPercent = 100.0F;
constexpr float kMinPitchBendPercent = -8.0F;
constexpr float kMaxPitchBendPercent = 8.0F;
constexpr double kMinLoopLengthSec = 0.08;
constexpr double kMinBeatSyncConfidence = 0.35;
constexpr double kPllPhaseDeadbandBeats = 0.002;
constexpr double kPllProportionalGain = 0.22;
constexpr double kPllMaxCorrectionRatio = 0.025;

// Authentic DJ 3-band EQ frequencies + 4th-order Butterworth 30 Hz subsonic HPF (-24 dB/oct)
constexpr double kPi64 = 3.14159265358979323846;
constexpr double kSubsonicHpfHz = 30.0;
constexpr double kButterworth4Q1 = 0.5411961001461970;
constexpr double kButterworth4Q2 = 1.3065629648763766;
constexpr double kLowShelfHz = 110.0;
constexpr double kMidPeakHz = 1000.0;
constexpr double kHighShelfHz = 5000.0;
constexpr double kButterworthQ = 0.70710678118654752440;
constexpr double kMidQ = 0.85;
constexpr double kEqUnityDeadbandDb = 0.05;
constexpr float kEqMaxStepDbPerSubBlock = 0.12F;
constexpr int kEqSubBlockSamples = 16;
constexpr float kChannelFloatSafetyLimit = 8.0F; // +18 dBFS internal float headroom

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

void updateUnclampedPeakLevel(std::atomic<float>& target, float blockPeak) noexcept {
    const auto safe = std::isfinite(blockPeak) ? std::clamp(blockPeak, 0.0F, kChannelFloatSafetyLimit) : 0.0F;
    const auto previous = target.load(std::memory_order_relaxed);
    const auto smoothed = safe > previous ? safe : previous * 0.84F;
    target.store(smoothed < 0.0005F ? 0.0F : smoothed, std::memory_order_relaxed);
}
} // namespace

AudioEngine::DeckChannel::DeckChannel()
    : resampler(std::make_unique<juce::ResamplingAudioSource>(&transport, false, 2)) {
    for (auto& cue : hotCuesSeconds) {
        cue.store(-1.0, std::memory_order_relaxed);
    }
}

AudioEngine::AudioEngine() = default;

void AudioEngine::StereoPeakLimiter::prepare(
    double sampleRate,
    float thresh,
    float ceil,
    double lookaheadMs,
    double holdMs,
    double releaseMs
) noexcept {
    const double sr = std::max(8000.0, sampleRate);
    threshold = thresh;
    ceiling = ceil;
    lookaheadSamples = std::clamp(
        static_cast<int>(std::llround((lookaheadMs * 0.001) * sr)),
        2,
        kMaxLookahead
    );
    releaseCoeff = static_cast<float>(1.0 - std::exp(-1.0 / std::max(1.0, (releaseMs * 0.001) * sr)));
    holdSamples = std::max(0, static_cast<int>(std::llround((holdMs * 0.001) * sr)));
    reset();
}

void AudioEngine::StereoPeakLimiter::reset() noexcept {
    delayL.fill(0.0F);
    delayR.fill(0.0F);
    gainBuf.fill(1.0F);
    dequeIdx.fill(0);
    dequeVal.fill(0.0F);
    dequeHead = 0;
    dequeTail = 0;
    dequeCount = 0;
    delayPos = 0;
    gainPos = 0;
    sampleCounter = 0;
    gainSum = static_cast<double>(lookaheadSamples);
    envelope = 0.0F;
    holdSamplesRemaining = 0;
}

float AudioEngine::StereoPeakLimiter::processSample(
    float& l,
    float& r,
    std::atomic<std::int64_t>& clipCounter
) noexcept {
    // 1. Read delayed stereo sample and push incoming stereo sample into lookahead ring
    const float delayedL = delayL[static_cast<std::size_t>(delayPos)];
    const float delayedR = delayR[static_cast<std::size_t>(delayPos)];
    delayL[static_cast<std::size_t>(delayPos)] = l;
    delayR[static_cast<std::size_t>(delayPos)] = r;
    delayPos = (delayPos + 1) % lookaheadSamples;

    // 2. O(1) monotonic deque sliding maximum over the L-sample lookahead window
    const float peak = std::max(std::fabs(l), std::fabs(r));
    const std::uint64_t n = sampleCounter++;

    while (dequeCount > 0) {
        const int backIdx = (dequeTail - 1 + kMaxLookahead) % kMaxLookahead;
        if (dequeVal[static_cast<std::size_t>(backIdx)] <= peak) {
            dequeTail = backIdx;
            --dequeCount;
        } else {
            break;
        }
    }
    dequeIdx[static_cast<std::size_t>(dequeTail)] = n;
    dequeVal[static_cast<std::size_t>(dequeTail)] = peak;
    dequeTail = (dequeTail + 1) % kMaxLookahead;
    ++dequeCount;

    const std::uint64_t windowMinIdx = (n >= static_cast<std::uint64_t>(lookaheadSamples))
        ? (n - static_cast<std::uint64_t>(lookaheadSamples))
        : 0ULL;
    while (dequeCount > 0 && n >= static_cast<std::uint64_t>(lookaheadSamples) &&
           dequeIdx[static_cast<std::size_t>(dequeHead)] <= windowMinIdx) {
        dequeHead = (dequeHead + 1) % kMaxLookahead;
        --dequeCount;
    }
    const float windowPeak = dequeCount > 0 ? dequeVal[static_cast<std::size_t>(dequeHead)] : peak;

    // 3. Peak-hold + smooth release envelope (30 ms hold >= 20 Hz half-period -> zero bass ripple)
    if (windowPeak >= envelope) {
        envelope = windowPeak;
        holdSamplesRemaining = holdSamples;
    } else if (holdSamplesRemaining > 0) {
        --holdSamplesRemaining;
    } else {
        envelope += releaseCoeff * (windowPeak - envelope);
    }

    // 4. Exact L-sample moving-average lookahead gain ramp (unity 1.0 when envelope <= threshold)
    const float targetGain = (envelope > threshold) ? (ceiling / std::max(envelope, ceiling)) : 1.0F;
    const float oldGain = gainBuf[static_cast<std::size_t>(gainPos)];
    gainBuf[static_cast<std::size_t>(gainPos)] = targetGain;
    gainPos = (gainPos + 1) % lookaheadSamples;
    if (gainPos == 0) {
        // Drift-free exact sum refresh every L samples (O(1) amortized)
        double exactSum = 0.0;
        for (int k = 0; k < lookaheadSamples; ++k) {
            exactSum += static_cast<double>(gainBuf[static_cast<std::size_t>(k)]);
        }
        gainSum = exactSum;
    } else {
        gainSum += static_cast<double>(targetGain) - static_cast<double>(oldGain);
    }

    const float appliedGain = std::clamp(
        static_cast<float>(gainSum / static_cast<double>(lookaheadSamples)),
        0.0F,
        1.0F
    );

    float outL = delayedL * appliedGain;
    float outR = delayedR * appliedGain;
    const float outPeak = std::max(std::fabs(outL), std::fabs(outR));
    if (outPeak > ceiling + 1e-4F) {
        const float safetyScale = ceiling / outPeak;
        outL *= safetyScale;
        outR *= safetyScale;
        clipCounter.fetch_add(1, std::memory_order_relaxed);
    }
    l = outL;
    r = outR;
    return appliedGain;
}

void AudioEngine::StereoPitchShifter::reset() noexcept {
    ringL.fill(0.0F);
    ringR.fill(0.0F);
    writePos = 0;
    phase = 0.0;
    prevP1 = 0.0;
    prevP2 = 0.5;
    tapOffset1 = 0.0;
    tapOffset2 = 0.0;
    wetMix = 0.0F;
}

float AudioEngine::StereoPitchShifter::readCubic(const std::array<float, kRingSize>& ring, double delay) const noexcept {
    const double rp = static_cast<double>(writePos) - delay;
    const double fl = std::floor(rp);
    const int i1 = static_cast<int>(fl) & kRingMask;
    const int i0 = (i1 - 1) & kRingMask;
    const int i2 = (i1 + 1) & kRingMask;
    const int i3 = (i1 + 2) & kRingMask;
    const float t = static_cast<float>(rp - fl);

    const float y0 = ring[static_cast<std::size_t>(i0)];
    const float y1 = ring[static_cast<std::size_t>(i1)];
    const float y2 = ring[static_cast<std::size_t>(i2)];
    const float y3 = ring[static_cast<std::size_t>(i3)];

    // Catmull-Rom 4-point Cubic Hermite interpolation (flat HF response)
    const float a0 = -0.5F * y0 + 1.5F * y1 - 1.5F * y2 + 0.5F * y3;
    const float a1 = y0 - 2.5F * y1 + 2.0F * y2 - 0.5F * y3;
    const float a2 = -0.5F * y0 + 0.5F * y2;
    const float a3 = y1;
    return ((a0 * t + a1) * t + a2) * t + a3;
}

double AudioEngine::StereoPitchShifter::findBestCorrelationOffset(double baseDelay, double refDelay) const noexcept {
    double bestOffset = 0.0;
    double bestScore = -1e30;
    const int refBase = static_cast<int>(std::llround(static_cast<double>(writePos) - refDelay));

    for (int delta = -kSearchRadius; delta <= kSearchRadius; delta += 4) {
        const double candidateDelay = baseDelay + static_cast<double>(delta);
        if (candidateDelay < 4.0 || candidateDelay > static_cast<double>(kRingSize - kCorrLength - 8)) {
            continue;
        }
        const int candBase = static_cast<int>(std::llround(static_cast<double>(writePos) - candidateDelay));
        double dot = 0.0;
        double energy = 1e-9;
        for (int k = 0; k < kCorrLength; ++k) {
            const int rIdx = (refBase - k) & kRingMask;
            const int cIdx = (candBase - k) & kRingMask;
            const double refMono = 0.5 * (
                static_cast<double>(ringL[static_cast<std::size_t>(rIdx)]) +
                static_cast<double>(ringR[static_cast<std::size_t>(rIdx)])
            );
            const double candMono = 0.5 * (
                static_cast<double>(ringL[static_cast<std::size_t>(cIdx)]) +
                static_cast<double>(ringR[static_cast<std::size_t>(cIdx)])
            );
            dot += refMono * candMono;
            energy += candMono * candMono;
        }
        const double score = dot / std::sqrt(energy);
        if (score > bestScore) {
            bestScore = score;
            bestOffset = static_cast<double>(delta);
        }
    }
    return bestOffset;
}

void AudioEngine::StereoPitchShifter::process(
    float* left,
    float* right,
    int numSamples,
    double pitchFactor,
    bool enabled,
    double sampleRate
) noexcept {
    const float targetWet = (enabled && std::fabs(pitchFactor - 1.0) >= 0.0015) ? 1.0F : 0.0F;
    const float mixStep = 1.0F / std::max(1.0F, static_cast<float>(0.005 * std::max(8000.0, sampleRate)));

    if (targetWet <= 0.0F && wetMix <= 0.0F) {
        for (int i = 0; i < numSamples; ++i) {
            ringL[static_cast<std::size_t>(writePos)] = left[i];
            ringR[static_cast<std::size_t>(writePos)] = right[i];
            writePos = (writePos + 1) & kRingMask;
        }
        return;
    }

    const double clampedPitch = std::clamp(pitchFactor, 0.45, 2.25);
    const double delayStep = (1.0 - clampedPitch) / static_cast<double>(kWindowSize);
    constexpr double kBaseMargin = static_cast<double>(kSearchRadius) + 8.0;

    for (int i = 0; i < numSamples; ++i) {
        const float dryL = left[i];
        const float dryR = right[i];
        ringL[static_cast<std::size_t>(writePos)] = dryL;
        ringR[static_cast<std::size_t>(writePos)] = dryR;

        const double p1 = phase;
        const double p2 = p1 >= 0.5 ? (p1 - 0.5) : (p1 + 0.5);

        // When a grain crosses zero-weight wrap point, phase-align it via WSOLA correlation
        if (std::fabs(p1 - prevP1) > 0.5) {
            const double d2Ref = p2 * static_cast<double>(kWindowSize) + kBaseMargin + tapOffset2;
            const double d1Base = p1 * static_cast<double>(kWindowSize) + kBaseMargin;
            tapOffset1 = findBestCorrelationOffset(d1Base, d2Ref);
        }
        if (std::fabs(p2 - prevP2) > 0.5) {
            const double d1Ref = p1 * static_cast<double>(kWindowSize) + kBaseMargin + tapOffset1;
            const double d2Base = p2 * static_cast<double>(kWindowSize) + kBaseMargin;
            tapOffset2 = findBestCorrelationOffset(d2Base, d1Ref);
        }
        prevP1 = p1;
        prevP2 = p2;

        const float w1 = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi64 * p1));
        const float w2 = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi64 * p2));
        const double d1 = std::clamp(
            p1 * static_cast<double>(kWindowSize) + kBaseMargin + tapOffset1,
            4.0,
            static_cast<double>(kRingSize - 8)
        );
        const double d2 = std::clamp(
            p2 * static_cast<double>(kWindowSize) + kBaseMargin + tapOffset2,
            4.0,
            static_cast<double>(kRingSize - 8)
        );

        const float wetL = readCubic(ringL, d1) * w1 + readCubic(ringL, d2) * w2;
        const float wetR = readCubic(ringR, d1) * w1 + readCubic(ringR, d2) * w2;

        if (wetMix < targetWet) {
            wetMix = std::min(targetWet, wetMix + mixStep);
        } else if (wetMix > targetWet) {
            wetMix = std::max(targetWet, wetMix - mixStep);
        }

        const float dryGain = 1.0F - wetMix;
        left[i] = dryL * dryGain + wetL * wetMix;
        right[i] = dryR * dryGain + wetR * wetMix;

        phase += delayStep;
        while (phase >= 1.0) phase -= 1.0;
        while (phase < 0.0) phase += 1.0;
        writePos = (writePos + 1) & kRingMask;
    }
}

void AudioEngine::MasterAgc::prepare(double sampleRate) noexcept {
    const double sr = std::max(8000.0, sampleRate);
    rmsCoeff = static_cast<float>(1.0 - std::exp(-1.0 / (0.40 * sr)));
    attackCoeff = static_cast<float>(1.0 - std::exp(-1.0 / (0.25 * sr)));
    releaseCoeff = static_cast<float>(1.0 - std::exp(-1.0 / (1.20 * sr)));
    reset();
}

void AudioEngine::MasterAgc::reset() noexcept {
    rmsSq = 0.0F;
    currentGain = 1.0F;
}

float AudioEngine::MasterAgc::processSample(float& l, float& r, bool enabled) noexcept {
    const float monoSq = 0.5F * (l * l + r * r);
    rmsSq += rmsCoeff * (monoSq - rmsSq);
    if (rmsSq < 1e-12F) rmsSq = 0.0F;

    float targetGain = 1.0F;
    if (enabled) {
        const float rms = std::sqrt(rmsSq);
        // Noise gate at -42 dBFS (0.008) so silence/tails are never boosted
        if (rms > 0.008F) {
            constexpr float kTargetRms = 0.20F; // -14 dBFS DJ loudness target
            targetGain = std::clamp(kTargetRms / rms, 0.50F, 2.00F); // [-6 dB .. +6 dB]
        } else {
            targetGain = 1.0F;
        }
    }

    const float coeff = targetGain < currentGain ? attackCoeff : releaseCoeff;
    currentGain += coeff * (targetGain - currentGain);
    l *= currentGain;
    r *= currentGain;
    return currentGain;
}

AudioEngine::~AudioEngine() {
    shutdown();
    recorderThread.stopThread(2000);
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

AudioEngine::BeatGridAnalysis AudioEngine::analyzeBeatGridFromReader(juce::AudioFormatReader& reader) {
    BeatGridAnalysis result{};
    const double sr = reader.sampleRate;
    if (sr < 8000.0 || reader.lengthInSamples < static_cast<juce::int64>(sr * 4.0)) {
        return result;
    }

    constexpr int kHopSize = 128;
    const juce::int64 maxAnalyzeSamples = static_cast<juce::int64>(sr * 36.0);
    const juce::int64 available = reader.lengthInSamples;
    const juce::int64 samplesToRead = std::min(available, maxAnalyzeSamples);
    // Start slightly inside long tracks to avoid silent intros, while keeping exact file timestamp
    const juce::int64 startOffset = (available > static_cast<juce::int64>(sr * 60.0))
        ? static_cast<juce::int64>(sr * 12.0)
        : 0;
    const int numFrames = static_cast<int>(samplesToRead / kHopSize);
    if (numFrames < 600) {
        return result;
    }

    juce::AudioBuffer<float> chunk(2, kHopSize);
    std::vector<float> rawOnset(static_cast<std::size_t>(numFrames), 0.0F);
    std::vector<float> onset(static_cast<std::size_t>(numFrames), 0.0F);

    // 2nd-order 180 Hz low-pass filter to separate kick/sub-bass transients from mid/high percussion
    const double lpCoeff = 1.0 - std::exp(-2.0 * kPi64 * 180.0 / sr);
    double lp1 = 0.0;
    double lp2 = 0.0;
    float prevLowRms = 0.0F;
    float prevHighRms = 0.0F;

    for (int f = 0; f < numFrames; ++f) {
        const bool ok = reader.read(
            &chunk,
            0,
            kHopSize,
            startOffset + static_cast<juce::int64>(f) * kHopSize,
            true,
            reader.numChannels > 1
        );
        if (!ok) {
            break;
        }
        const auto* ch0 = chunk.getReadPointer(0);
        const auto* ch1 = reader.numChannels > 1 ? chunk.getReadPointer(1) : ch0;

        double lowEnergy = 0.0;
        double highEnergy = 0.0;
        for (int s = 0; s < kHopSize; ++s) {
            const double mono = 0.5 * (static_cast<double>(ch0[s]) + static_cast<double>(ch1[s]));
            lp1 += lpCoeff * (mono - lp1);
            lp2 += lpCoeff * (lp1 - lp2);
            const double hi = mono - lp2;
            lowEnergy += lp2 * lp2;
            highEnergy += hi * hi;
        }

        const float lowRms = static_cast<float>(std::sqrt(lowEnergy / static_cast<double>(kHopSize)));
        const float highRms = static_cast<float>(std::sqrt(highEnergy / static_cast<double>(kHopSize)));
        const float lowFlux = std::max(0.0F, lowRms - prevLowRms);
        const float highFlux = std::max(0.0F, highRms - prevHighRms);
        prevLowRms = lowRms;
        prevHighRms = highRms;
        rawOnset[static_cast<std::size_t>(f)] = 0.72F * lowFlux + 0.28F * highFlux;
    }

    // Local adaptive moving-average threshold (isolates sharp rhythmic transients from pads/vocals)
    constexpr int kLocalHalfWin = 28;
    double totalOnset = 0.0;
    double zeroLagAc = 0.0;
    float maxOnset = 0.0F;
    for (int f = 0; f < numFrames; ++f) {
        const int lo = std::max(0, f - kLocalHalfWin);
        const int hi = std::min(numFrames - 1, f + kLocalHalfWin);
        double localMean = 0.0;
        for (int k = lo; k <= hi; ++k) {
            localMean += static_cast<double>(rawOnset[static_cast<std::size_t>(k)]);
        }
        localMean /= static_cast<double>(hi - lo + 1);
        const float v = std::max(0.0F, rawOnset[static_cast<std::size_t>(f)] - static_cast<float>(localMean * 1.15));
        onset[static_cast<std::size_t>(f)] = v;
        maxOnset = std::max(maxOnset, v);
        totalOnset += static_cast<double>(v);
        zeroLagAc += static_cast<double>(v) * static_cast<double>(v);
    }

    const double meanOnset = totalOnset / static_cast<double>(numFrames);
    zeroLagAc /= static_cast<double>(numFrames);
    if (meanOnset < 1e-4 || zeroLagAc < 1e-10) {
        return result;
    }

    const double framesPerSec = sr / static_cast<double>(kHopSize);
    const int minLag = std::max(16, static_cast<int>(std::floor((60.0 / 200.0) * framesPerSec)));
    const int maxLag = std::min(numFrames / 3, static_cast<int>(std::ceil((60.0 / 60.0) * framesPerSec)));
    if (maxLag <= minLag + 2) {
        return result;
    }

    const int maxAcLag = std::min(numFrames - 32, maxLag * 3 + 2);
    std::vector<double> rawAc(static_cast<std::size_t>(maxAcLag + 1), 0.0);
    double acSum = 0.0;
    int acCount = 0;
    for (int lag = minLag; lag <= maxAcLag; ++lag) {
        double corr = 0.0;
        const int limit = numFrames - lag;
        for (int i = 0; i < limit; ++i) {
            corr += static_cast<double>(onset[static_cast<std::size_t>(i)]) *
                static_cast<double>(onset[static_cast<std::size_t>(i + lag)]);
        }
        corr /= static_cast<double>(limit);
        rawAc[static_cast<std::size_t>(lag)] = corr;
        if (lag <= maxLag) {
            acSum += corr;
            ++acCount;
        }
    }

    const double meanAc = acCount > 0 ? (acSum / static_cast<double>(acCount)) : 0.0;
    int bestLag = minLag;
    double bestScore = 0.0;
    for (int lag = minLag; lag <= maxLag; ++lag) {
        double comb = rawAc[static_cast<std::size_t>(lag)];
        if (lag * 2 <= maxAcLag) comb += 0.50 * rawAc[static_cast<std::size_t>(lag * 2)];
        if (lag * 3 <= maxAcLag) comb += 0.25 * rawAc[static_cast<std::size_t>(lag * 3)];

        const double candidateBpm = (60.0 * framesPerSec) / static_cast<double>(lag);
        const double weight = 1.0 + 0.06 * std::exp(-std::pow((candidateBpm - 116.0) / 48.0, 2.0));
        const double score = comb * weight;
        if (score > bestScore) {
            bestScore = score;
            bestLag = lag;
        }
    }

    if (bestScore <= 1e-10) {
        return result;
    }

    // Octave disambiguation (resolves 2&4 snare pattern & half-integer frame splits like 120 BPM @ 187.5 frames):
    // Compare 3-frame peak energy around halfLag (2x BPM) vs bestLag; true 120/140 BPM has >= 55% energy at halfLag,
    // while true 60/70 BPM has < 10% energy halfway between beats.
    const int halfLag = static_cast<int>(std::llround(static_cast<double>(bestLag) * 0.5));
    if (halfLag >= minLag + 2 && halfLag < bestLag) {
        auto peakEnergy3 = [&](int center) noexcept -> double {
            double s = rawAc[static_cast<std::size_t>(center)];
            if (center - 1 >= minLag) s += rawAc[static_cast<std::size_t>(center - 1)];
            if (center + 1 <= maxAcLag) s += rawAc[static_cast<std::size_t>(center + 1)];
            return s;
        };
        int bestHalf = halfLag;
        double peakHalfEnergy = 0.0;
        for (int dl = -2; dl <= 2; ++dl) {
            const int cand = halfLag + dl;
            if (cand >= minLag + 1 && cand <= maxLag - 1) {
                const double e = peakEnergy3(cand);
                if (e > peakHalfEnergy) {
                    peakHalfEnergy = e;
                    bestHalf = cand;
                }
            }
        }
        if (peakHalfEnergy >= 0.55 * peakEnergy3(bestLag)) {
            bestLag = bestHalf;
        }
    }

    // Parabolic sub-frame interpolation for < 0.05 BPM precision
    double refinedLag = static_cast<double>(bestLag);
    if (bestLag > minLag && bestLag < maxLag) {
        const double y0 = rawAc[static_cast<std::size_t>(bestLag - 1)];
        const double y1 = rawAc[static_cast<std::size_t>(bestLag)];
        const double y2 = rawAc[static_cast<std::size_t>(bestLag + 1)];
        const double denom = y0 - 2.0 * y1 + y2;
        if (std::fabs(denom) > 1e-12) {
            const double delta = std::clamp(0.5 * (y0 - y2) / denom, -0.5, 0.5);
            refinedLag += delta;
        }
    }

    const double rawBpm = (60.0 * framesPerSec) / refinedLag;
    const double cleanBpm = std::round(std::clamp(rawBpm, 60.0, 200.0) * 100.0) / 100.0;
    const double beatPeriodSec = 60.0 / cleanBpm;

    // Circular 64-bin phase histogram to estimate exact firstBeatSeconds (modulo beatPeriodSec)
    constexpr int kPhaseBins = 64;
    std::array<double, kPhaseBins> phaseHist{};
    const double startOffsetSec = static_cast<double>(startOffset) / sr;
    for (int f = 0; f < numFrames; ++f) {
        const double w = static_cast<double>(onset[static_cast<std::size_t>(f)]);
        if (w <= 0.0) continue;
        // Onset flux peaks ~0.5 hop after the leading edge of a transient
        const double tSec = std::max(0.0, startOffsetSec + ((static_cast<double>(f) - 0.5) * static_cast<double>(kHopSize)) / sr);
        const double phaseFrac = std::fmod(tSec, beatPeriodSec) / beatPeriodSec;
        const double binPos = phaseFrac * static_cast<double>(kPhaseBins);
        const int b0 = static_cast<int>(std::floor(binPos)) % kPhaseBins;
        const int b1 = (b0 + 1) % kPhaseBins;
        const double frac = binPos - std::floor(binPos);
        phaseHist[static_cast<std::size_t>(b0)] += w * (1.0 - frac);
        phaseHist[static_cast<std::size_t>(b1)] += w * frac;
    }

    std::array<double, kPhaseBins> smoothHist{};
    double histMean = 0.0;
    int bestBin = 0;
    double bestBinVal = -1.0;
    for (int b = 0; b < kPhaseBins; ++b) {
        const int prev = (b - 1 + kPhaseBins) % kPhaseBins;
        const int next = (b + 1) % kPhaseBins;
        const double v = 0.25 * phaseHist[static_cast<std::size_t>(prev)] +
            0.50 * phaseHist[static_cast<std::size_t>(b)] +
            0.25 * phaseHist[static_cast<std::size_t>(next)];
        smoothHist[static_cast<std::size_t>(b)] = v;
        histMean += v;
        if (v > bestBinVal) {
            bestBinVal = v;
            bestBin = b;
        }
    }
    histMean /= static_cast<double>(kPhaseBins);

    double refinedBin = static_cast<double>(bestBin);
    {
        const double y0 = smoothHist[static_cast<std::size_t>((bestBin - 1 + kPhaseBins) % kPhaseBins)];
        const double y1 = smoothHist[static_cast<std::size_t>(bestBin)];
        const double y2 = smoothHist[static_cast<std::size_t>((bestBin + 1) % kPhaseBins)];
        const double denom = y0 - 2.0 * y1 + y2;
        if (std::fabs(denom) > 1e-12) {
            refinedBin += std::clamp(0.5 * (y0 - y2) / denom, -0.5, 0.5);
        }
    }
    while (refinedBin < 0.0) refinedBin += static_cast<double>(kPhaseBins);
    while (refinedBin >= static_cast<double>(kPhaseBins)) refinedBin -= static_cast<double>(kPhaseBins);

    double firstBeatSec = (refinedBin / static_cast<double>(kPhaseBins)) * beatPeriodSec;
    if (firstBeatSec >= beatPeriodSec - 1e-4) {
        firstBeatSec = 0.0;
    }

    // Confidence requires BOTH periodic autocorrelation vs zero-lag energy AND genuine drum transient amplitude
    const double normAc = zeroLagAc > 1e-12 ? (rawAc[static_cast<std::size_t>(bestLag)] / zeroLagAc) : 0.0;
    const double acProminence = meanAc > 1e-12 ? (rawAc[static_cast<std::size_t>(bestLag)] / meanAc) : 0.0;
    const double phaseConc = histMean > 1e-12 ? (bestBinVal / histMean) : 0.0;
    const double transientPresence = std::clamp((static_cast<double>(maxOnset) - 0.025) / 0.080, 0.0, 1.0);
    const double confNormAc = std::clamp((normAc - 0.12) / 0.35, 0.0, 1.0);
    const double confProm = std::clamp((acProminence - 1.3) / 3.5, 0.0, 1.0);
    const double confPhase = std::clamp((phaseConc - 1.5) / 4.5, 0.0, 1.0);
    const double confidence = std::clamp(transientPresence * (0.45 * confNormAc + 0.30 * confProm + 0.25 * confPhase), 0.0, 1.0);

    result.bpm = cleanBpm;
    result.firstBeatSeconds = firstBeatSec;
    result.confidence = confidence;
    return result;
}

double AudioEngine::computeSyncMultiplier(double slaveBpm, double masterEffBpm, bool allowHalfDouble) noexcept {
    if (slaveBpm <= 20.0 || masterEffBpm <= 20.0) {
        return 1.0;
    }
    const double directRatio = masterEffBpm / slaveBpm;
    if (!allowHalfDouble) {
        return 1.0;
    }
    // Only engage Half-Time (0.5x) or Double-Time (2.0x) when direct ratio is outside
    // normal DJ stretch range (> 1.45 or < 0.62) AND octave-folded ratio is decisively closer to 1.0.
    // This guarantees 90->120 (+33.3%), 120->90 (-25%), 100->128 (+28%), 128->100 (-21.9%)
    // ALWAYS sync directly 1:1 while 70->140 (1:2) and 140->70 (2:1) lock cleanly at ratio 1.0!
    if (directRatio > 1.45 || directRatio < 0.62) {
        const double halfRatio = (masterEffBpm * 0.5) / slaveBpm;
        const double doubleRatio = (masterEffBpm * 2.0) / slaveBpm;
        const double directDist = std::fabs(directRatio - 1.0);
        const double halfDist = std::fabs(halfRatio - 1.0);
        const double doubleDist = std::fabs(doubleRatio - 1.0);
        if (halfDist <= doubleDist && halfDist + 0.15 < directDist) {
            return 0.5;
        }
        if (doubleDist < halfDist && doubleDist + 0.15 < directDist) {
            return 2.0;
        }
    }
    return 1.0;
}

double AudioEngine::wrapPhaseHalf(double diff) noexcept {
    double w = std::fmod(diff, 1.0);
    if (w > 0.5) w -= 1.0;
    if (w < -0.5) w += 1.0;
    return w;
}

double AudioEngine::computeDeckPhaseAt(const DeckChannel& deck, double posSeconds) noexcept {
    const double bpm = deck.activeBpm.load(std::memory_order_acquire);
    if (bpm <= 20.0 || !std::isfinite(posSeconds)) {
        return 0.0;
    }
    const double period = 60.0 / bpm;
    const double firstBeat = deck.firstBeatSeconds.load(std::memory_order_acquire);
    const double beatPos = (posSeconds - firstBeat) / period;
    double frac = beatPos - std::floor(beatPos);
    if (frac < 0.0) frac += 1.0;
    if (frac >= 1.0) frac = 0.0;
    return frac;
}

double AudioEngine::computeDeckBaseSpeedRatio(const DeckChannel& deck) const noexcept {
    const float minR = syncMinRatio.load(std::memory_order_relaxed);
    const float maxR = syncMaxRatio.load(std::memory_order_relaxed);
    const bool pitchOn = deck.pitchEnabled.load(std::memory_order_relaxed);
    const float pitchPct = pitchOn ? deck.pitchPercent.load(std::memory_order_relaxed) : 0.0F;
    return std::clamp(1.0 + static_cast<double>(pitchPct) * 0.01, static_cast<double>(minR), static_cast<double>(maxR));
}

void AudioEngine::initialise() {
    std::lock_guard<std::mutex> lock(lifecycleMutex);

    if (!juceInitialised.load(std::memory_order_acquire)) {
        formatManager.registerBasicFormats();
        if (!readAheadThread.isThreadRunning()) {
            readAheadThread.startThread();
        }
        if (!recorderThread.isThreadRunning()) {
            recorderThread.startThread();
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

bool AudioEngine::isValidHotCueSlot(int slot) noexcept {
    return slot >= 0 && slot < kNumHotCues;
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

    const BeatGridAnalysis grid = analyzeBeatGridFromReader(*reader);
    const auto sourceRate = reader->sampleRate;
    auto newReaderSource = std::make_unique<juce::AudioFormatReaderSource>(reader.release(), true);
    auto& deck = deckFor(deckIndex);

    deck.transport.stop();
    deck.transport.setSource(nullptr);
    deck.readerSource = std::move(newReaderSource);
    deck.transport.setSource(deck.readerSource.get(), 32768, &readAheadThread, sourceRate);
    deck.transport.setPosition(0.0);
    deck.cuePositionSeconds.store(0.0, std::memory_order_release);
    for (auto& hc : deck.hotCuesSeconds) {
        hc.store(-1.0, std::memory_order_release);
    }
    deck.loopActive.store(false, std::memory_order_release);
    deck.loopInSeconds.store(0.0, std::memory_order_release);
    deck.loopOutSeconds.store(0.0, std::memory_order_release);
    deck.detectedBpm.store(grid.bpm, std::memory_order_release);
    deck.activeBpm.store(grid.bpm, std::memory_order_release);
    deck.firstBeatSeconds.store(grid.firstBeatSeconds, std::memory_order_release);
    deck.bpmConfidence.store(grid.confidence, std::memory_order_release);
    deck.syncLocked.store(false, std::memory_order_release);
    deck.syncMultiplier.store(1.0, std::memory_order_release);
    deck.beatPhase.store(0.0, std::memory_order_release);
    deck.phaseErrorBeats.store(0.0, std::memory_order_release);
    deck.phaseErrorMs.store(0.0, std::memory_order_release);
    deck.smoothedPllCorrection = 0.0;
    deck.effectiveSpeedRatio.store(computeDeckBaseSpeedRatio(deck), std::memory_order_release);
    deck.filterResetNeeded.store(true, std::memory_order_release);
    deck.level.store(0.0F, std::memory_order_relaxed);
    deck.preEqPeak.store(0.0F, std::memory_order_relaxed);
    deck.preFaderPeak.store(0.0F, std::memory_order_relaxed);
    deck.loaded.store(true, std::memory_order_release);

    // Auto-assign first loaded deck as Master if no Master exists yet
    int expectedMaster = -1;
    masterDeckIndex.compare_exchange_strong(expectedMaster, deckIndex, std::memory_order_acq_rel);

    __android_log_print(
        ANDROID_LOG_INFO,
        "BPMDSK-Audio",
        "Deck %c loaded: %.0f Hz, BPM=%.2f, firstBeat=%.3fs, conf=%.2f.",
        deckIndex == 0 ? 'A' : 'B',
        sourceRate,
        grid.bpm,
        grid.firstBeatSeconds,
        grid.confidence
    );

    return {};
}

// -----------------------------------------------------------------------------
// Real Pitch / Pitch Bend / Master Tempo / Beatgrid / Pro BPM+Beat SYNC
// -----------------------------------------------------------------------------

void AudioEngine::setDeckPitchEnabled(int deckIndex, bool enabled) noexcept {
    if (deckIndex != 0 && deckIndex != 1) return;
    auto& deck = deckFor(deckIndex);
    deck.pitchEnabled.store(enabled, std::memory_order_relaxed);
    if (!enabled) {
        deck.syncLocked.store(false, std::memory_order_release);
    }
    deck.effectiveSpeedRatio.store(computeDeckBaseSpeedRatio(deck), std::memory_order_release);
}

void AudioEngine::setDeckPitchPercent(int deckIndex, float percent) noexcept {
    if (deckIndex != 0 && deckIndex != 1) return;
    auto& deck = deckFor(deckIndex);
    const float clamped = std::clamp(percent, kMinPitchPercent, kMaxPitchPercent);
    deck.pitchPercent.store(clamped, std::memory_order_relaxed);
    // Manual pitch move on a Slave releases SYNC lock so the DJ regains full control
    if (deck.syncLocked.load(std::memory_order_acquire)) {
        deck.syncLocked.store(false, std::memory_order_release);
        deck.smoothedPllCorrection = 0.0;
    }
    deck.effectiveSpeedRatio.store(computeDeckBaseSpeedRatio(deck), std::memory_order_release);
}

void AudioEngine::setDeckPitchBendPercent(int deckIndex, float bendPercent) noexcept {
    if (deckIndex != 0 && deckIndex != 1) return;
    deckFor(deckIndex).pitchBendPercent.store(
        std::clamp(bendPercent, kMinPitchBendPercent, kMaxPitchBendPercent),
        std::memory_order_relaxed
    );
}

void AudioEngine::setDeckMasterTempoEnabled(int deckIndex, bool enabled) noexcept {
    if (deckIndex != 0 && deckIndex != 1) return;
    auto& deck = deckFor(deckIndex);
    deck.masterTempoEnabled.store(enabled, std::memory_order_relaxed);
    // Click-free dry/wet crossfade in StereoPitchShifter — never reset EQ biquads!
}

void AudioEngine::setDeckBpmOverride(int deckIndex, double bpm) noexcept {
    if (deckIndex != 0 && deckIndex != 1) return;
    if (!std::isfinite(bpm) || bpm < 40.0 || bpm > 250.0) return;
    auto& deck = deckFor(deckIndex);
    deck.activeBpm.store(bpm, std::memory_order_release);
    // If PCM detection had low confidence, trust explicit metadata BPM as moderately confident for tempo sync
    if (deck.bpmConfidence.load(std::memory_order_acquire) < 0.25) {
        deck.bpmConfidence.store(0.50, std::memory_order_release);
    }
}

double AudioEngine::getDeckDetectedBpm(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 0.0;
    return deckFor(deckIndex).activeBpm.load(std::memory_order_acquire);
}

double AudioEngine::getDeckEffectiveBpm(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 0.0;
    const auto& deck = deckFor(deckIndex);
    const double baseBpm = deck.activeBpm.load(std::memory_order_acquire);
    if (baseBpm <= 20.0) return 0.0;
    const double ratio = deck.effectiveSpeedRatio.load(std::memory_order_acquire);
    return baseBpm * (ratio > 0.1 ? ratio : computeDeckBaseSpeedRatio(deck));
}

double AudioEngine::getDeckEffectiveSpeedRatio(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 1.0;
    return deckFor(deckIndex).effectiveSpeedRatio.load(std::memory_order_acquire);
}

double AudioEngine::getDeckFirstBeatSeconds(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 0.0;
    return deckFor(deckIndex).firstBeatSeconds.load(std::memory_order_acquire);
}

double AudioEngine::getDeckBpmConfidence(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 0.0;
    return deckFor(deckIndex).bpmConfidence.load(std::memory_order_acquire);
}

double AudioEngine::getDeckBeatPhase(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 0.0;
    return deckFor(deckIndex).beatPhase.load(std::memory_order_relaxed);
}

double AudioEngine::getDeckPhaseErrorBeats(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 0.0;
    return deckFor(deckIndex).phaseErrorBeats.load(std::memory_order_relaxed);
}

double AudioEngine::getDeckPhaseErrorMs(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 0.0;
    return deckFor(deckIndex).phaseErrorMs.load(std::memory_order_relaxed);
}

void AudioEngine::setMasterDeck(int deckIndex) noexcept {
    if (deckIndex != 0 && deckIndex != 1) {
        masterDeckIndex.store(-1, std::memory_order_release);
        return;
    }
    auto& newMaster = deckFor(deckIndex);
    // CRITICAL RULE: Never modify the Master deck's pitch or speed!
    newMaster.syncLocked.store(false, std::memory_order_release);
    newMaster.syncMultiplier.store(1.0, std::memory_order_release);
    newMaster.phaseErrorBeats.store(0.0, std::memory_order_relaxed);
    newMaster.phaseErrorMs.store(0.0, std::memory_order_relaxed);
    newMaster.smoothedPllCorrection = 0.0;
    masterDeckIndex.store(deckIndex, std::memory_order_release);
    __android_log_print(
        ANDROID_LOG_INFO,
        "BPMDSK-Audio",
        "MASTER deck switched to Deck %c (effBPM=%.2f, pitch=%.2f%% untouched).",
        deckIndex == 0 ? 'A' : 'B',
        getDeckEffectiveBpm(deckIndex),
        newMaster.pitchPercent.load(std::memory_order_relaxed)
    );
}

int AudioEngine::getMasterDeck() const noexcept {
    return masterDeckIndex.load(std::memory_order_acquire);
}

void AudioEngine::setSyncSafetyLimits(float minRatio, float maxRatio) noexcept {
    const float safeMin = std::clamp(minRatio, 0.50F, 0.95F);
    const float safeMax = std::clamp(maxRatio, 1.05F, 2.00F);
    syncMinRatio.store(safeMin, std::memory_order_release);
    syncMaxRatio.store(safeMax, std::memory_order_release);
}

void AudioEngine::alignSlavePhaseNow(int slaveDeckIndex, int masterIdx, double multiplier) noexcept {
    auto& slave = deckFor(slaveDeckIndex);
    const auto& master = deckFor(masterIdx);
    const double slaveBpm = slave.activeBpm.load(std::memory_order_acquire);
    const double masterBpm = master.activeBpm.load(std::memory_order_acquire);
    if (slaveBpm <= 20.0 || masterBpm <= 20.0) return;

    const double slaveConf = slave.bpmConfidence.load(std::memory_order_acquire);
    const double masterConf = master.bpmConfidence.load(std::memory_order_acquire);
    if (slaveConf < kMinBeatSyncConfidence || masterConf < kMinBeatSyncConfidence) {
        __android_log_print(
            ANDROID_LOG_INFO,
            "BPMDSK-Audio",
            "BeatSync seek skipped (ambiguous BPM conf: master=%.2f, slave=%.2f); tempo-only sync active.",
            masterConf,
            slaveConf
        );
        return;
    }

    const double masterPos = master.transport.getCurrentPosition();
    const double masterPeriod = 60.0 / masterBpm;
    const double masterFirst = master.firstBeatSeconds.load(std::memory_order_acquire);
    const double masterBeatPos = (masterPos - masterFirst) / masterPeriod;

    const double slavePos = slave.transport.getCurrentPosition();
    const double slaveDuration = std::max(0.0, slave.transport.getLengthInSeconds());
    const double slavePeriod = 60.0 / slaveBpm;
    const double slaveFirst = slave.firstBeatSeconds.load(std::memory_order_acquire);
    const double slaveBeatPos = (slavePos - slaveFirst) / slavePeriod;

    const double targetSlavePhase = (multiplier * masterBeatPos) - std::floor(multiplier * masterBeatPos);
    const double actualSlavePhase = slaveBeatPos - std::floor(slaveBeatPos);
    const double errSlaveBeats = wrapPhaseHalf(actualSlavePhase - targetSlavePhase);

    if (std::fabs(errSlaveBeats) > 0.012 && slaveDuration > 0.25) {
        double alignedPos = slavePos - errSlaveBeats * slavePeriod;
        if (alignedPos < 0.0) {
            alignedPos += slavePeriod;
        }
        alignedPos = clampCuePosition(alignedPos, slaveDuration);
        slave.transport.setPosition(alignedPos);
        slave.loopDeclickGain = 0.0F; // 3 ms click-free crossfade ramp
        slave.phaseErrorBeats.store(0.0, std::memory_order_relaxed);
        slave.phaseErrorMs.store(0.0, std::memory_order_relaxed);
        __android_log_print(
            ANDROID_LOG_INFO,
            "BPMDSK-Audio",
            "BeatSync aligned Deck %c: err=%.3f beats, pos %.3fs -> %.3fs (mult=%.1f).",
            slaveDeckIndex == 0 ? 'A' : 'B',
            errSlaveBeats,
            slavePos,
            alignedPos,
            multiplier
        );
    }
}

bool AudioEngine::enableDeckSync(int slaveDeckIndex, bool beatAlign, bool allowHalfDouble) noexcept {
    if (slaveDeckIndex != 0 && slaveDeckIndex != 1) return false;
    const int otherIndex = 1 - slaveDeckIndex;
    auto& slave = deckFor(slaveDeckIndex);
    auto& master = deckFor(otherIndex);

    const double slaveBpm = slave.activeBpm.load(std::memory_order_acquire);
    const double masterBaseBpm = master.activeBpm.load(std::memory_order_acquire);
    if (slaveBpm <= 20.0 || masterBaseBpm <= 20.0) {
        return false;
    }

    // Designate other deck as Master WITHOUT modifying its pitch or speed
    if (masterDeckIndex.load(std::memory_order_acquire) != otherIndex) {
        master.syncLocked.store(false, std::memory_order_release);
        master.syncMultiplier.store(1.0, std::memory_order_release);
        masterDeckIndex.store(otherIndex, std::memory_order_release);
    }

    const double masterRatio = computeDeckBaseSpeedRatio(master);
    const double masterEffBpm = masterBaseBpm * masterRatio;
    syncAllowHalfDouble.store(allowHalfDouble, std::memory_order_release);

    const double mult = computeSyncMultiplier(slaveBpm, masterEffBpm, allowHalfDouble);
    const double minR = static_cast<double>(syncMinRatio.load(std::memory_order_acquire));
    const double maxR = static_cast<double>(syncMaxRatio.load(std::memory_order_acquire));
    const double targetRatio = std::clamp((masterEffBpm * mult) / slaveBpm, minR, maxR);
    const float targetPitchPct = std::clamp(
        static_cast<float>((targetRatio - 1.0) * 100.0),
        kMinPitchPercent,
        kMaxPitchPercent
    );

    slave.pitchEnabled.store(true, std::memory_order_release);
    slave.pitchPercent.store(targetPitchPct, std::memory_order_release);
    slave.syncMultiplier.store(mult, std::memory_order_release);
    slave.effectiveSpeedRatio.store(targetRatio, std::memory_order_release);
    slave.smoothedPllCorrection = 0.0;
    slave.syncLocked.store(true, std::memory_order_release);

    if (beatAlign) {
        alignSlavePhaseNow(slaveDeckIndex, otherIndex, mult);
    }

    __android_log_print(
        ANDROID_LOG_INFO,
        "BPMDSK-Audio",
        "SYNC ON: Slave Deck %c (%.2f->%.2f BPM, ratio=%.4f, pitch=%+.2f%%, mult=%.1f) -> Master Deck %c (%.2f BPM).",
        slaveDeckIndex == 0 ? 'A' : 'B',
        slaveBpm,
        slaveBpm * targetRatio,
        targetRatio,
        targetPitchPct,
        mult,
        otherIndex == 0 ? 'A' : 'B',
        masterEffBpm
    );
    return true;
}

void AudioEngine::disableDeckSync(int deckIndex) noexcept {
    if (deckIndex != 0 && deckIndex != 1) return;
    auto& deck = deckFor(deckIndex);
    deck.syncLocked.store(false, std::memory_order_release);
    deck.syncMultiplier.store(1.0, std::memory_order_release);
    deck.smoothedPllCorrection = 0.0;
    deck.phaseErrorBeats.store(0.0, std::memory_order_relaxed);
    deck.phaseErrorMs.store(0.0, std::memory_order_relaxed);
    __android_log_print(
        ANDROID_LOG_INFO,
        "BPMDSK-Audio",
        "SYNC OFF: Deck %c unlocked (holding pitch=%+.2f%%).",
        deckIndex == 0 ? 'A' : 'B',
        deck.pitchPercent.load(std::memory_order_relaxed)
    );
}

bool AudioEngine::isDeckSyncLocked(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return false;
    return deckFor(deckIndex).syncLocked.load(std::memory_order_acquire);
}

double AudioEngine::getDeckSyncMultiplier(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 1.0;
    return deckFor(deckIndex).syncMultiplier.load(std::memory_order_acquire);
}

// -----------------------------------------------------------------------------
// Real Hot Cues (A / B / C)
// -----------------------------------------------------------------------------

double AudioEngine::triggerDeckHotCue(int deckIndex, int slot) {
    if ((deckIndex != 0 && deckIndex != 1) || !isValidHotCueSlot(slot)) {
        return -1.0;
    }
    std::lock_guard<std::mutex> lock(lifecycleMutex);
    auto& deck = deckFor(deckIndex);
    if (!deck.loaded.load(std::memory_order_acquire)) {
        return -1.0;
    }

    const double duration = std::max(0.0, deck.transport.getLengthInSeconds());
    const double existing = deck.hotCuesSeconds[static_cast<std::size_t>(slot)].load(std::memory_order_acquire);
    if (existing < 0.0) {
        const double currentPos = clampCuePosition(deck.transport.getCurrentPosition(), duration);
        deck.hotCuesSeconds[static_cast<std::size_t>(slot)].store(currentPos, std::memory_order_release);
        return currentPos;
    }

    const double target = clampCuePosition(existing, duration);
    deck.transport.setPosition(target);
    deck.filterResetNeeded.store(true, std::memory_order_release);
    return target;
}

void AudioEngine::clearDeckHotCue(int deckIndex, int slot) noexcept {
    if ((deckIndex != 0 && deckIndex != 1) || !isValidHotCueSlot(slot)) {
        return;
    }
    deckFor(deckIndex).hotCuesSeconds[static_cast<std::size_t>(slot)].store(-1.0, std::memory_order_release);
}

double AudioEngine::getDeckHotCueSeconds(int deckIndex, int slot) const noexcept {
    if ((deckIndex != 0 && deckIndex != 1) || !isValidHotCueSlot(slot)) {
        return -1.0;
    }
    return deckFor(deckIndex).hotCuesSeconds[static_cast<std::size_t>(slot)].load(std::memory_order_acquire);
}

// -----------------------------------------------------------------------------
// Real Seamless Loop / Reloop
// -----------------------------------------------------------------------------

double AudioEngine::setDeckLoopIn(int deckIndex) noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 0.0;
    auto& deck = deckFor(deckIndex);
    if (!deck.loaded.load(std::memory_order_acquire)) return 0.0;
    const double duration = std::max(0.0, deck.transport.getLengthInSeconds());
    const double pos = clampCuePosition(deck.transport.getCurrentPosition(), duration);
    deck.loopInSeconds.store(pos, std::memory_order_release);
    if (deck.loopOutSeconds.load(std::memory_order_acquire) <= pos + kMinLoopLengthSec) {
        deck.loopOutSeconds.store(0.0, std::memory_order_release);
        deck.loopActive.store(false, std::memory_order_release);
    }
    return pos;
}

double AudioEngine::setDeckLoopOut(int deckIndex) noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 0.0;
    auto& deck = deckFor(deckIndex);
    if (!deck.loaded.load(std::memory_order_acquire)) return 0.0;
    const double duration = std::max(0.0, deck.transport.getLengthInSeconds());
    const double inPos = deck.loopInSeconds.load(std::memory_order_acquire);
    const double pos = std::clamp(deck.transport.getCurrentPosition(), 0.0, duration);
    if (pos > inPos + kMinLoopLengthSec) {
        deck.loopOutSeconds.store(pos, std::memory_order_release);
        deck.loopActive.store(true, std::memory_order_release);
        return pos;
    }
    return 0.0;
}

bool AudioEngine::toggleDeckLoop(int deckIndex, double autoLoopSeconds) noexcept {
    if (deckIndex != 0 && deckIndex != 1) return false;
    auto& deck = deckFor(deckIndex);
    if (!deck.loaded.load(std::memory_order_acquire)) return false;

    if (deck.loopActive.load(std::memory_order_acquire)) {
        deck.loopActive.store(false, std::memory_order_release);
        return false;
    }

    const double duration = std::max(0.0, deck.transport.getLengthInSeconds());
    double inPos = deck.loopInSeconds.load(std::memory_order_acquire);
    double outPos = deck.loopOutSeconds.load(std::memory_order_acquire);
    if (outPos <= inPos + kMinLoopLengthSec) {
        const double len = std::clamp(autoLoopSeconds, 0.25, 16.0);
        inPos = clampCuePosition(deck.transport.getCurrentPosition(), duration);
        outPos = std::min(duration, inPos + len);
        if (outPos <= inPos + kMinLoopLengthSec) {
            return false;
        }
        deck.loopInSeconds.store(inPos, std::memory_order_release);
        deck.loopOutSeconds.store(outPos, std::memory_order_release);
    }
    deck.loopActive.store(true, std::memory_order_release);
    return true;
}

void AudioEngine::clearDeckLoop(int deckIndex) noexcept {
    if (deckIndex != 0 && deckIndex != 1) return;
    auto& deck = deckFor(deckIndex);
    deck.loopActive.store(false, std::memory_order_release);
    deck.loopInSeconds.store(0.0, std::memory_order_release);
    deck.loopOutSeconds.store(0.0, std::memory_order_release);
}

bool AudioEngine::isDeckLoopActive(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return false;
    return deckFor(deckIndex).loopActive.load(std::memory_order_acquire);
}

double AudioEngine::getDeckLoopInSeconds(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 0.0;
    return deckFor(deckIndex).loopInSeconds.load(std::memory_order_acquire);
}

double AudioEngine::getDeckLoopOutSeconds(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) return 0.0;
    return deckFor(deckIndex).loopOutSeconds.load(std::memory_order_acquire);
}

// -----------------------------------------------------------------------------
// Real Master AGC & PFL (MON) Split-Cue Monitoring
// -----------------------------------------------------------------------------

void AudioEngine::setMasterAgcEnabled(bool enabled) noexcept {
    masterAgcEnabled.store(enabled, std::memory_order_relaxed);
}

bool AudioEngine::isMasterAgcEnabled() const noexcept {
    return masterAgcEnabled.load(std::memory_order_relaxed);
}

void AudioEngine::setDeckPflEnabled(int deckIndex, bool enabled) noexcept {
    if (deckIndex != 0 && deckIndex != 1) return;
    deckFor(deckIndex).pflEnabled.store(enabled, std::memory_order_relaxed);
}

void AudioEngine::setSamplePflEnabled(bool enabled) noexcept {
    samplePflEnabled.store(enabled, std::memory_order_relaxed);
}

// -----------------------------------------------------------------------------
// Real Lock-Free Master Mix WAV Recording
// -----------------------------------------------------------------------------

std::string AudioEngine::startRecording(const std::string& filePath) {
    if (filePath.empty()) {
        return "Chemin de fichier d'enregistrement vide.";
    }
    std::lock_guard<std::mutex> lock(lifecycleMutex);
    if (recordingActive.load(std::memory_order_acquire)) {
        return "Enregistrement déjà actif.";
    }

    try {
        if (!juceInitialised.load(std::memory_order_acquire)) {
            formatManager.registerBasicFormats();
            if (!readAheadThread.isThreadRunning()) readAheadThread.startThread();
            juceInitialised.store(true, std::memory_order_release);
        }
        if (!recorderThread.isThreadRunning()) {
            recorderThread.startThread();
        }
        ensureAudioOutput();
    } catch (const std::exception& err) {
        return err.what();
    }

    juce::File outFile(filePath);
    outFile.getParentDirectory().createDirectory();
    if (outFile.existsAsFile()) {
        outFile.deleteFile();
    }

    std::unique_ptr<juce::OutputStream> outStream = std::make_unique<juce::FileOutputStream>(outFile);
    if (static_cast<juce::FileOutputStream*>(outStream.get())->failedToOpen()) {
        return "Impossible de créer le fichier WAV d'enregistrement.";
    }

    const double sr = std::max(8000.0, currentSampleRate.load(std::memory_order_acquire));
    juce::WavAudioFormat wavFormat;
    auto writer = wavFormat.createWriterFor(
        outStream,
        juce::AudioFormatWriterOptions{}
            .withSampleRate(sr)
            .withNumChannels(2)
            .withBitsPerSample(16)
    );
    if (!writer) {
        return "Échec de l'initialisation de l'encodeur WAV.";
    }

    threadedWriter = std::make_unique<juce::AudioFormatWriter::ThreadedWriter>(
        writer.release(),
        recorderThread,
        65536
    );
    recordedSamples.store(0, std::memory_order_release);
    activeWriter.store(threadedWriter.get(), std::memory_order_release);
    recordingActive.store(true, std::memory_order_release);
    __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "Master WAV recording started: %s @ %.0f Hz.", filePath.c_str(), sr);
    return {};
}

void AudioEngine::stopRecording() {
    std::lock_guard<std::mutex> lock(lifecycleMutex);
    if (!recordingActive.load(std::memory_order_acquire) && !threadedWriter) {
        return;
    }
    recordingActive.store(false, std::memory_order_release);
    activeWriter.store(nullptr, std::memory_order_release);
    // Allow any in-flight audio callback block to finish before flushing WAV header
    std::this_thread::sleep_for(std::chrono::milliseconds(30));
    threadedWriter.reset();
    __android_log_print(ANDROID_LOG_INFO, "BPMDSK-Audio", "Master WAV recording stopped and finalized.");
}

bool AudioEngine::isRecording() const noexcept {
    return recordingActive.load(std::memory_order_acquire);
}

double AudioEngine::getRecordingDurationSeconds() const noexcept {
    const double sr = std::max(8000.0, currentSampleRate.load(std::memory_order_relaxed));
    return static_cast<double>(recordedSamples.load(std::memory_order_relaxed)) / sr;
}

// -----------------------------------------------------------------------------
// 9-Pad Independent Sample Player
// -----------------------------------------------------------------------------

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
        if (!recorderThread.isThreadRunning()) {
            recorderThread.startThread();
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

    const int currentMaster = masterDeckIndex.load(std::memory_order_acquire);
    const int otherIndex = 1 - deckIndex;
    const auto& otherDeck = deckFor(otherIndex);
    if (currentMaster < 0 || (!otherDeck.transport.isPlaying() && !deck.syncLocked.load(std::memory_order_acquire))) {
        if (!deck.syncLocked.load(std::memory_order_acquire) && currentMaster != deckIndex && !otherDeck.transport.isPlaying()) {
            masterDeckIndex.store(deckIndex, std::memory_order_release);
        }
    }

    // If starting a SYNC-locked Slave while Master is already playing, align phase right on launch
    if (deck.syncLocked.load(std::memory_order_acquire)) {
        const int masterIdx = masterDeckIndex.load(std::memory_order_acquire);
        if (masterIdx == otherIndex && otherDeck.transport.isPlaying()) {
            const double mult = deck.syncMultiplier.load(std::memory_order_acquire);
            alignSlavePhaseNow(deckIndex, masterIdx, mult);
        }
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
    deck.preEqPeak.store(0.0F, std::memory_order_relaxed);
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
        deck.preEqPeak.store(0.0F, std::memory_order_relaxed);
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
    const auto clamped = std::clamp(gainDb, kMinGainDb, kMaxGainDb);
    auto& deck = deckFor(deckIndex);
    const auto prev = deck.gainDb.exchange(clamped, std::memory_order_relaxed);
    if (std::fabs(clamped - prev) >= 0.25F) {
        __android_log_print(
            ANDROID_LOG_INFO,
            "BPMDSK-Audio",
            "Deck %c GAIN=%.2f dB",
            deckIndex == 0 ? 'A' : 'B',
            static_cast<double>(clamped)
        );
    }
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
    float prev = 0.0F;
    const char* bandName = "?";
    switch (band) {
        case 0:
            prev = deck.eqLowDb.exchange(clamped, std::memory_order_relaxed);
            bandName = "LOW";
            break;
        case 1:
            prev = deck.eqMidDb.exchange(clamped, std::memory_order_relaxed);
            bandName = "MID";
            break;
        case 2:
            prev = deck.eqHighDb.exchange(clamped, std::memory_order_relaxed);
            bandName = "HIGH";
            break;
        default:
            return;
    }
    deck.eqDirty.store(true, std::memory_order_release);
    if (std::fabs(clamped - prev) >= 0.25F) {
        __android_log_print(
            ANDROID_LOG_INFO,
            "BPMDSK-Audio",
            "Deck %c EQ %s=%.2f dB (L=%.2f M=%.2f H=%.2f)",
            deckIndex == 0 ? 'A' : 'B',
            bandName,
            static_cast<double>(clamped),
            static_cast<double>(deck.eqLowDb.load(std::memory_order_relaxed)),
            static_cast<double>(deck.eqMidDb.load(std::memory_order_relaxed)),
            static_cast<double>(deck.eqHighDb.load(std::memory_order_relaxed))
        );
    }
}

float AudioEngine::getDeckLevel(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) {
        return 0.0F;
    }
    return deckFor(deckIndex).level.load(std::memory_order_relaxed);
}

float AudioEngine::getDeckPreEqPeak(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) {
        return 0.0F;
    }
    return deckFor(deckIndex).preEqPeak.load(std::memory_order_relaxed);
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

float AudioEngine::getMasterPreLimiterPeak() const noexcept {
    return masterPreLimiterPeak.load(std::memory_order_relaxed);
}

float AudioEngine::getMasterLevel() const noexcept {
    return masterLevel.load(std::memory_order_relaxed);
}

float AudioEngine::getMasterLimiterGainReductionDb() const noexcept {
    return masterLimiterGainReductionDb.load(std::memory_order_relaxed);
}

float AudioEngine::getDeckGainDb(int deckIndex) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) {
        return 0.0F;
    }
    return deckFor(deckIndex).gainDb.load(std::memory_order_relaxed);
}

float AudioEngine::getDeckEqDb(int deckIndex, int band) const noexcept {
    if (deckIndex != 0 && deckIndex != 1) {
        return 0.0F;
    }
    const auto& deck = deckFor(deckIndex);
    switch (band) {
        case 0: return deck.eqLowDb.load(std::memory_order_relaxed);
        case 1: return deck.eqMidDb.load(std::memory_order_relaxed);
        case 2: return deck.eqHighDb.load(std::memory_order_relaxed);
        default: return 0.0F;
    }
}

std::int64_t AudioEngine::getDspNonFiniteCount() const noexcept {
    return dspNonFiniteCount.load(std::memory_order_relaxed);
}

std::int64_t AudioEngine::getDspClipCount() const noexcept {
    return dspClipCount.load(std::memory_order_relaxed);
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
    stopRecording();
    std::lock_guard<std::mutex> lock(lifecycleMutex);

    autoFadeActive.store(false, std::memory_order_release);
    autoFadeProgress.store(0.0F, std::memory_order_relaxed);
    stopAllSamplePads();
    deckA.transport.stop();
    deckB.transport.stop();
    deckA.level.store(0.0F, std::memory_order_relaxed);
    deckB.level.store(0.0F, std::memory_order_relaxed);
    deckA.preEqPeak.store(0.0F, std::memory_order_relaxed);
    deckB.preEqPeak.store(0.0F, std::memory_order_relaxed);
    deckA.preFaderPeak.store(0.0F, std::memory_order_relaxed);
    deckB.preFaderPeak.store(0.0F, std::memory_order_relaxed);
    sampleMixLevel.store(0.0F, std::memory_order_relaxed);
    masterPreLimiterPeak.store(0.0F, std::memory_order_relaxed);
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
    deckA.loopActive.store(false, std::memory_order_release);
    deckB.loopActive.store(false, std::memory_order_release);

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
            configureHighPass64(deck.subsonicHpf1[ch], safeRate, kSubsonicHpfHz, kButterworth4Q1);
            configureHighPass64(deck.subsonicHpf2[ch], safeRate, kSubsonicHpfHz, kButterworth4Q2);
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
    int deckIndex,
    DeckChannel& deck,
    int numSamples,
    double sampleRate,
    float smoothAlpha,
    float& postFaderPeakOut,
    float& preEqPeakOut,
    float& postEqPeakOut
) noexcept {
    // Seamless Loop wrap check before pulling block
    if (deck.loopActive.load(std::memory_order_acquire) && deck.transport.isPlaying()) {
        const double loopIn = deck.loopInSeconds.load(std::memory_order_acquire);
        const double loopOut = deck.loopOutSeconds.load(std::memory_order_acquire);
        if (loopOut > loopIn + kMinLoopLengthSec && deck.transport.getCurrentPosition() >= loopOut) {
            deck.transport.setPosition(loopIn);
            deck.loopDeclickGain = 0.0F;
        }
    }

    // Effective resampling speed ratio (Pro SYNC Master/Slave + continuous PLL + Pitch + Bend)
    const double minR = static_cast<double>(syncMinRatio.load(std::memory_order_relaxed));
    const double maxR = static_cast<double>(syncMaxRatio.load(std::memory_order_relaxed));
    const float bendPct = deck.pitchBendPercent.load(std::memory_order_relaxed);
    const int currentMaster = masterDeckIndex.load(std::memory_order_acquire);
    const bool isSlaveSynced = deck.syncLocked.load(std::memory_order_acquire) &&
        currentMaster >= 0 && currentMaster != deckIndex;

    double baseRatio = computeDeckBaseSpeedRatio(deck);
    double pllCorrection = 0.0;

    if (isSlaveSynced) {
        const auto& master = deckFor(currentMaster);
        const double masterBaseBpm = master.activeBpm.load(std::memory_order_acquire);
        const double slaveBaseBpm = deck.activeBpm.load(std::memory_order_acquire);
        if (masterBaseBpm > 20.0 && slaveBaseBpm > 20.0) {
            const double masterSpeed = master.effectiveSpeedRatio.load(std::memory_order_acquire);
            const double masterEffBpm = masterBaseBpm * (masterSpeed > 0.1 ? masterSpeed : 1.0);
            const double mult = deck.syncMultiplier.load(std::memory_order_acquire);
            baseRatio = std::clamp((masterEffBpm * mult) / slaveBaseBpm, minR, maxR);
            const float livePitchPct = std::clamp(
                static_cast<float>((baseRatio - 1.0) * 100.0),
                kMinPitchPercent,
                kMaxPitchPercent
            );
            deck.pitchPercent.store(livePitchPct, std::memory_order_relaxed);

            // Real-time beat phase measurement & smooth PLL phase maintenance while both play
            const double masterPos = master.transport.getCurrentPosition();
            const double masterPeriod = 60.0 / masterBaseBpm;
            const double masterFirst = master.firstBeatSeconds.load(std::memory_order_acquire);
            const double masterBeatPos = (masterPos - masterFirst) / masterPeriod;

            const double slavePos = deck.transport.getCurrentPosition();
            const double slavePeriod = 60.0 / slaveBaseBpm;
            const double slaveFirst = deck.firstBeatSeconds.load(std::memory_order_acquire);
            const double slaveBeatPos = (slavePos - slaveFirst) / slavePeriod;

            const double targetPhase = (mult * masterBeatPos) - std::floor(mult * masterBeatPos);
            const double actualPhase = slaveBeatPos - std::floor(slaveBeatPos);
            const double errBeats = wrapPhaseHalf(actualPhase - targetPhase);
            const double slaveEffPeriodMs = (60000.0 / std::max(20.0, slaveBaseBpm * baseRatio));
            deck.phaseErrorBeats.store(errBeats, std::memory_order_relaxed);
            deck.phaseErrorMs.store(errBeats * slaveEffPeriodMs, std::memory_order_relaxed);

            const bool confident =
                deck.bpmConfidence.load(std::memory_order_relaxed) >= kMinBeatSyncConfidence &&
                master.bpmConfidence.load(std::memory_order_relaxed) >= kMinBeatSyncConfidence;
            if (confident && deck.transport.isPlaying() && master.transport.isPlaying()) {
                double targetPll = 0.0;
                if (std::fabs(errBeats) > kPllPhaseDeadbandBeats) {
                    targetPll = std::clamp(-errBeats * kPllProportionalGain, -kPllMaxCorrectionRatio, kPllMaxCorrectionRatio);
                }
                deck.smoothedPllCorrection += 0.25 * (targetPll - deck.smoothedPllCorrection);
                pllCorrection = deck.smoothedPllCorrection;
            } else {
                deck.smoothedPllCorrection *= 0.8;
            }
        }
    } else {
        deck.smoothedPllCorrection = 0.0;
        // Even when not synced, report phase offset vs the Master deck if both have valid BPMs
        if (currentMaster >= 0 && currentMaster != deckIndex) {
            const auto& master = deckFor(currentMaster);
            const double masterBaseBpm = master.activeBpm.load(std::memory_order_acquire);
            const double slaveBaseBpm = deck.activeBpm.load(std::memory_order_acquire);
            if (masterBaseBpm > 20.0 && slaveBaseBpm > 20.0) {
                const double masterPhase = computeDeckPhaseAt(master, master.transport.getCurrentPosition());
                const double slavePhase = computeDeckPhaseAt(deck, deck.transport.getCurrentPosition());
                const double errBeats = wrapPhaseHalf(slavePhase - masterPhase);
                const double effPeriodMs = 60000.0 / std::max(20.0, slaveBaseBpm * baseRatio);
                deck.phaseErrorBeats.store(errBeats, std::memory_order_relaxed);
                deck.phaseErrorMs.store(errBeats * effPeriodMs, std::memory_order_relaxed);
            } else {
                deck.phaseErrorBeats.store(0.0, std::memory_order_relaxed);
                deck.phaseErrorMs.store(0.0, std::memory_order_relaxed);
            }
        } else {
            deck.phaseErrorBeats.store(0.0, std::memory_order_relaxed);
            deck.phaseErrorMs.store(0.0, std::memory_order_relaxed);
        }
    }

    const double speedRatio = std::clamp(
        baseRatio * (1.0 + pllCorrection) + static_cast<double>(bendPct) * 0.01,
        minR,
        maxR
    );
    deck.effectiveSpeedRatio.store(speedRatio, std::memory_order_release);
    deck.beatPhase.store(computeDeckPhaseAt(deck, deck.transport.getCurrentPosition()), std::memory_order_relaxed);
    deck.resampler->setResamplingRatio(speedRatio);

    deck.buffer.clear(0, numSamples);
    deck.preFaderBuffer.clear(0, numSamples);
    juce::AudioSourceChannelInfo deckInfo(&deck.buffer, 0, numSamples);
    deck.resampler->getNextAudioBlock(deckInfo);

    if (deck.filterResetNeeded.exchange(false, std::memory_order_acq_rel)) {
        for (int ch = 0; ch < 2; ++ch) {
            deck.subsonicHpf1[ch].reset();
            deck.subsonicHpf2[ch].reset();
            deck.lowFilter[ch].reset();
            deck.midFilter[ch].reset();
            deck.highFilter[ch].reset();
        }
        deck.pitchShifter.reset();
        updateDeckFilters(deck, sampleRate, true);
    }

    auto* left = deck.buffer.getWritePointer(0);
    auto* right = deck.buffer.getWritePointer(1);
    auto* preL = deck.preFaderBuffer.getWritePointer(0);
    auto* preR = deck.preFaderBuffer.getWritePointer(1);

    // Real-time WSOLA Cubic Hermite Master Tempo (Key-Lock) with click-free 5 ms crossfade
    const bool mtOn = deck.masterTempoEnabled.load(std::memory_order_relaxed);
    deck.pitchShifter.process(left, right, numSamples, 1.0 / speedRatio, mtOn, sampleRate);

    const float targetInputGain = dbToLinear(deck.gainDb.load(std::memory_order_relaxed));
    const float targetVolume = deck.volume.load(std::memory_order_relaxed);
    float inputGain = deck.smoothedInputGain;
    float chanVolume = deck.smoothedVolume;
    float loopEnv = deck.loopDeclickGain;
    const float loopEnvStep = 1.0F / std::max(1.0F, static_cast<float>(0.003 * sampleRate));

    float preEqPeak = 0.0F;
    float postEqPeak = 0.0F;
    float postFaderPeak = 0.0F;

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
            if (loopEnv < 1.0F) {
                loopEnv = std::min(1.0F, loopEnv + loopEnvStep);
            }

            float inL = left[idx];
            float inR = right[idx];
            if (!std::isfinite(inL) || !std::isfinite(inR)) {
                dspNonFiniteCount.fetch_add(1, std::memory_order_relaxed);
                inL = 0.0F;
                inR = 0.0F;
            }

            // Stage 1: Input Trim (GAIN) + Loop De-Click
            double sL = static_cast<double>(inL) * static_cast<double>(inputGain * loopEnv);
            double sR = static_cast<double>(inR) * static_cast<double>(inputGain * loopEnv);
            preEqPeak = std::max(preEqPeak, std::max(std::fabs(static_cast<float>(sL)), std::fabs(static_cast<float>(sR))));

            // Stage 2: 4th-order 30 Hz Butterworth Subsonic HPF (-24 dB/oct prevents sub-bass buzz under LOW boost)
            sL = deck.subsonicHpf2[0].process(deck.subsonicHpf1[0].process(sL));
            sR = deck.subsonicHpf2[1].process(deck.subsonicHpf1[1].process(sR));

            // Stage 3: 64-bit 3-Band DJ EQ (exact unity bypass at 0 dB)
            sL = deck.lowFilter[0].process(sL);
            sL = deck.midFilter[0].process(sL);
            sL = deck.highFilter[0].process(sL);

            sR = deck.lowFilter[1].process(sR);
            sR = deck.midFilter[1].process(sR);
            sR = deck.highFilter[1].process(sR);

            float fL = static_cast<float>(sL);
            float fR = static_cast<float>(sR);
            if (!std::isfinite(fL) || !std::isfinite(fR)) {
                dspNonFiniteCount.fetch_add(1, std::memory_order_relaxed);
                fL = 0.0F;
                fR = 0.0F;
            }

            // Stage 4: Full 32-bit float internal channel headroom (+18 dBFS safety guard only;
            // no pre-fader 0.94 ceiling clamp so EQ boosts keep crystal-clear mids & highs).
            if (std::fabs(fL) > kChannelFloatSafetyLimit || std::fabs(fR) > kChannelFloatSafetyLimit) {
                fL = std::clamp(fL, -kChannelFloatSafetyLimit, kChannelFloatSafetyLimit);
                fR = std::clamp(fR, -kChannelFloatSafetyLimit, kChannelFloatSafetyLimit);
                dspClipCount.fetch_add(1, std::memory_order_relaxed);
            }
            postEqPeak = std::max(postEqPeak, std::max(std::fabs(fL), std::fabs(fR)));

            // Capture Pre-Fader Listen (MON) tap (post-EQ, pre-fader, pre-crossfader)
            preL[idx] = fL;
            preR[idx] = fR;

            // Stage 5: Channel Volume Fader (0..1)
            fL *= chanVolume;
            fR *= chanVolume;
            left[idx] = fL;
            right[idx] = fR;
            postFaderPeak = std::max(postFaderPeak, std::max(std::fabs(fL), std::fabs(fR)));
        }

        offset += subCount;
    }

    for (int ch = 0; ch < 2; ++ch) {
        deck.subsonicHpf1[ch].flushDenormals();
        deck.subsonicHpf2[ch].flushDenormals();
        deck.lowFilter[ch].flushDenormals();
        deck.midFilter[ch].flushDenormals();
        deck.highFilter[ch].flushDenormals();
    }

    deck.smoothedInputGain = inputGain;
    deck.smoothedVolume = chanVolume;
    deck.loopDeclickGain = loopEnv;
    preEqPeakOut = preEqPeak;
    postEqPeakOut = postEqPeak;
    postFaderPeakOut = postFaderPeak;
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

    auto prepareDeckDsp = [](DeckChannel& deck) {
        deck.smoothedInputGain = dbToLinear(deck.gainDb.load(std::memory_order_relaxed));
        deck.smoothedVolume = deck.volume.load(std::memory_order_relaxed);
        deck.smoothedLowDb = deck.eqLowDb.load(std::memory_order_relaxed);
        deck.smoothedMidDb = deck.eqMidDb.load(std::memory_order_relaxed);
        deck.smoothedHighDb = deck.eqHighDb.load(std::memory_order_relaxed);
        deck.loopDeclickGain = 1.0F;
        deck.preparedSampleRate = 0.0;
        for (int ch = 0; ch < 2; ++ch) {
            deck.subsonicHpf1[ch].reset();
            deck.subsonicHpf2[ch].reset();
            deck.lowFilter[ch].reset();
            deck.midFilter[ch].reset();
            deck.highFilter[ch].reset();
        }
        deck.pitchShifter.reset();
        deck.eqDirty.store(true, std::memory_order_release);
    };

    prepareDeckDsp(deckA);
    prepareDeckDsp(deckB);
    updateDeckFilters(deckA, actualSampleRate, true);
    updateDeckFilters(deckB, actualSampleRate, true);
    masterAgc.prepare(actualSampleRate);
    // True 2.5 ms lookahead brickwall Master limiter (unity <= 0.94, 35 ms hold, 180 ms release)
    masterLimiter.prepare(actualSampleRate, 0.94F, 0.985F, 2.5, 35.0, 180.0);
    dspNonFiniteCount.store(0, std::memory_order_relaxed);
    dspClipCount.store(0, std::memory_order_relaxed);

    for (auto& pad : samplePads) {
        pad.smoothedVolume = pad.volume.load(std::memory_order_relaxed);
    }

    deckA.buffer.setSize(2, capacity, false, false, true);
    deckA.preFaderBuffer.setSize(2, capacity, false, false, true);
    deckB.buffer.setSize(2, capacity, false, false, true);
    deckB.preFaderBuffer.setSize(2, capacity, false, false, true);
    sampleMixBuffer.setSize(2, capacity, false, false, true);
    recordScratchBuffer.setSize(2, capacity, false, false, true);

    deckA.resampler->prepareToPlay(capacity, actualSampleRate);
    deckB.resampler->prepareToPlay(capacity, actualSampleRate);
}

void AudioEngine::releaseResources() {
    deckA.resampler->releaseResources();
    deckB.resampler->releaseResources();
    deckA.buffer.setSize(0, 0);
    deckA.preFaderBuffer.setSize(0, 0);
    deckB.buffer.setSize(0, 0);
    deckB.preFaderBuffer.setSize(0, 0);
    sampleMixBuffer.setSize(0, 0);
    recordScratchBuffer.setSize(0, 0);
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
        sampleMixBuffer.getNumSamples(),
        recordScratchBuffer.getNumSamples()
    });
    if (bufferCapacity <= 0) {
        return;
    }

    const auto sampleRate = currentSampleRate.load(std::memory_order_relaxed);
    const auto safeRate = sampleRate > 0.0 ? sampleRate : 44100.0;
    const auto outputChannels = output->getNumChannels();
    const auto targetMasterGain = masterVolume.load(std::memory_order_relaxed);
    const bool agcOn = masterAgcEnabled.load(std::memory_order_relaxed);
    const bool pflA = deckA.pflEnabled.load(std::memory_order_relaxed);
    const bool pflB = deckB.pflEnabled.load(std::memory_order_relaxed);
    const bool pflS = samplePflEnabled.load(std::memory_order_relaxed);
    const bool splitCueActive = pflA || pflB || pflS;
    const auto alpha = gainSmoothingAlpha;

    float deckABlockPeak = 0.0F;
    float deckBBlockPeak = 0.0F;
    float deckAPreEqPeak = 0.0F;
    float deckBPreEqPeak = 0.0F;
    float deckAPostEqPeak = 0.0F;
    float deckBPostEqPeak = 0.0F;
    float sampleBlockPeak = 0.0F;
    float masterPreLimBlockPeak = 0.0F;
    float masterBlockPeak = 0.0F;
    float minMasterLimiterGain = 1.0F;

    int processed = 0;
    while (processed < info.numSamples) {
        const auto chunkSize = std::min(info.numSamples - processed, bufferCapacity);

        float chunkPeakA = 0.0F;
        float chunkPreEqA = 0.0F;
        float chunkPostEqA = 0.0F;
        float chunkPeakB = 0.0F;
        float chunkPreEqB = 0.0F;
        float chunkPostEqB = 0.0F;
        float chunkSamplePeak = 0.0F;
        // Process Master deck first so Slave tracks the Master's exact current-block speed & phase
        if (masterDeckIndex.load(std::memory_order_acquire) == 1) {
            processDeckChunk(1, deckB, chunkSize, safeRate, alpha, chunkPeakB, chunkPreEqB, chunkPostEqB);
            processDeckChunk(0, deckA, chunkSize, safeRate, alpha, chunkPeakA, chunkPreEqA, chunkPostEqA);
        } else {
            processDeckChunk(0, deckA, chunkSize, safeRate, alpha, chunkPeakA, chunkPreEqA, chunkPostEqA);
            processDeckChunk(1, deckB, chunkSize, safeRate, alpha, chunkPeakB, chunkPreEqB, chunkPostEqB);
        }
        deckABlockPeak = std::max(deckABlockPeak, chunkPeakA);
        deckBBlockPeak = std::max(deckBBlockPeak, chunkPeakB);
        deckAPreEqPeak = std::max(deckAPreEqPeak, chunkPreEqA);
        deckBPreEqPeak = std::max(deckBPreEqPeak, chunkPreEqB);
        deckAPostEqPeak = std::max(deckAPostEqPeak, chunkPostEqA);
        deckBPostEqPeak = std::max(deckBPostEqPeak, chunkPostEqB);

        mixSamplePadsIntoChunk(chunkSize, safeRate, alpha, chunkSamplePeak);
        sampleBlockPeak = std::max(sampleBlockPeak, chunkSamplePeak);

        const auto manualSeqBefore = manualCrossfaderSeq.load(std::memory_order_acquire);
        const auto fading = autoFadeActive.load(std::memory_order_acquire);
        const auto curve = crossfaderCurve.load(std::memory_order_relaxed);
        const auto* aL = deckA.buffer.getReadPointer(0);
        const auto* aR = deckA.buffer.getReadPointer(1);
        const auto* aPreL = deckA.preFaderBuffer.getReadPointer(0);
        const auto* aPreR = deckA.preFaderBuffer.getReadPointer(1);
        const auto* bL = deckB.buffer.getReadPointer(0);
        const auto* bR = deckB.buffer.getReadPointer(1);
        const auto* bPreL = deckB.preFaderBuffer.getReadPointer(0);
        const auto* bPreR = deckB.preFaderBuffer.getReadPointer(1);
        const auto* sL = sampleMixBuffer.getReadPointer(0);
        const auto* sR = sampleMixBuffer.getReadPointer(1);
        auto* recL = recordScratchBuffer.getWritePointer(0);
        auto* recR = recordScratchBuffer.getWritePointer(1);
        auto* outL = outputChannels > 0 ? output->getWritePointer(0, info.startSample + processed) : nullptr;
        auto* outR = outputChannels > 1 ? output->getWritePointer(1, info.startSample + processed) : nullptr;

        auto finalizeSample = [&](int sample, float sumL, float sumR) noexcept {
            if (!std::isfinite(sumL) || !std::isfinite(sumR)) {
                dspNonFiniteCount.fetch_add(1, std::memory_order_relaxed);
                sumL = 0.0F;
                sumR = 0.0F;
            }
            masterAgc.processSample(sumL, sumR, agcOn);
            masterPreLimBlockPeak = std::max(masterPreLimBlockPeak, std::max(std::fabs(sumL), std::fabs(sumR)));
            const float gr = masterLimiter.processSample(sumL, sumR, dspClipCount);
            minMasterLimiterGain = std::min(minMasterLimiterGain, gr);
            masterBlockPeak = std::max(masterBlockPeak, std::max(std::fabs(sumL), std::fabs(sumR)));

            // Recorder ALWAYS captures clean stereo Master mix regardless of Split-Cue MON state
            recL[sample] = sumL;
            recR[sample] = sumR;

            if (splitCueActive && outputChannels >= 2) {
                const float masterMono = 0.5F * (sumL + sumR);
                float cueMono = 0.0F;
                if (pflA) cueMono += 0.5F * (aPreL[sample] + aPreR[sample]);
                if (pflB) cueMono += 0.5F * (bPreL[sample] + bPreR[sample]);
                if (pflS) cueMono += 0.5F * (sL[sample] + sR[sample]);
                outL[sample] = std::clamp(masterMono, -0.995F, 0.995F);
                outR[sample] = softClipMasterSample(cueMono);
            } else {
                if (outL != nullptr) outL[sample] = sumL;
                if (outR != nullptr) outR[sample] = sumR;
            }
        };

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

                const float sumL = (aL[sample] * smoothedFadeGainA + bL[sample] * smoothedFadeGainB + sL[sample]) * smoothedMasterGain;
                const float sumR = (aR[sample] * smoothedFadeGainA + bR[sample] * smoothedFadeGainB + sR[sample]) * smoothedMasterGain;
                finalizeSample(sample, sumL, sumR);
            }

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

                const float sumL = (aL[sample] * smoothedFadeGainA + bL[sample] * smoothedFadeGainB + sL[sample]) * smoothedMasterGain;
                const float sumR = (aR[sample] * smoothedFadeGainA + bR[sample] * smoothedFadeGainB + sR[sample]) * smoothedMasterGain;
                finalizeSample(sample, sumL, sumR);
            }
        }

        if (auto* writer = activeWriter.load(std::memory_order_acquire)) {
            if (writer->write(recordScratchBuffer.getArrayOfReadPointers(), chunkSize)) {
                recordedSamples.fetch_add(chunkSize, std::memory_order_relaxed);
            }
        }

        processed += chunkSize;
    }

    lastFadeGainA.store(smoothedFadeGainA, std::memory_order_relaxed);
    lastFadeGainB.store(smoothedFadeGainB, std::memory_order_relaxed);
    updateMeterLevel(deckA.level, deckABlockPeak);
    updateMeterLevel(deckB.level, deckBBlockPeak);
    updateUnclampedPeakLevel(deckA.preEqPeak, deckAPreEqPeak);
    updateUnclampedPeakLevel(deckB.preEqPeak, deckBPreEqPeak);
    updateUnclampedPeakLevel(deckA.preFaderPeak, deckAPostEqPeak);
    updateUnclampedPeakLevel(deckB.preFaderPeak, deckBPostEqPeak);
    updateMeterLevel(sampleMixLevel, sampleBlockPeak);
    updateUnclampedPeakLevel(masterPreLimiterPeak, masterPreLimBlockPeak);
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
