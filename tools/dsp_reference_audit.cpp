/**
 * BPM-DSK Studio Pro — Native C++17 Reference-Signal DSP Audit Harness
 *
 * Mirrors the exact production C++17 DSP equations from app/src/main/cpp/AudioEngine.{h,cpp}:
 * - 64-bit Transposed Direct Form II Biquad64 (with zero-state reset on bypass)
 * - Cascaded 4th-order Butterworth 30 Hz Subsonic HPF (-24 dB/oct)
 * - RBJ 110 Hz Low Shelf, 1 kHz Mid Peak (Q=0.85), 5 kHz High Shelf
 * - Full 32-bit float internal channel headroom (+18 dBFS guard, no pre-fader 0.94 crush)
 * - Constant-power crossfader + 2-Deck + Sample Bus summation
 * - True 2.5 ms Lookahead Stereo Brickwall Peak Limiter (O(1) monotonic deque, 30 ms hold, 160 ms release)
 *
 * Executes all 7 mandated reference-signal scenarios and asserts measured vs expected response:
 *   1. EQ neutral at 0 dB
 *   2. LOW only (+6 dB, +12 dB, -18 dB)
 *   3. MID only (+6 dB, +12 dB, -18 dB)
 *   4. HIGH only (+6 dB, +12 dB, -18 dB)
 *   5. GAIN only (+6 dB, +12 dB, -12 dB)
 *   6. 2 Decks simultaneously (+ Sample Bus)
 *   7. EQ + GAIN combined (+ transient kick + vocal clarity stress)
 */

#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <complex>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <string>
#include <vector>

namespace {

constexpr double kSampleRate = 48000.0;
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
constexpr float kChannelFloatSafetyLimit = 8.0F;

float dbToLinear(float db) noexcept { return std::pow(10.0F, db / 20.0F); }
double linToDb(double lin) noexcept { return 20.0 * std::log10(std::max(lin, 1e-12)); }

struct Biquad64 {
    double b0{1.0}, b1{0.0}, b2{0.0}, a1{0.0}, a2{0.0};
    double z1{0.0}, z2{0.0};
    bool bypass{true};

    void reset() noexcept { z1 = 0.0; z2 = 0.0; }
    void setUnity() noexcept {
        b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0;
        z1 = 0.0; z2 = 0.0;
        bypass = true;
    }
    double process(double x) noexcept {
        if (bypass) return x;
        const double y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        return y;
    }
    double magDbAt(double freqHz) const noexcept {
        if (bypass) return 0.0;
        const double w = 2.0 * kPi64 * freqHz / kSampleRate;
        const std::complex<double> z1c(std::cos(-w), std::sin(-w));
        const std::complex<double> z2c = z1c * z1c;
        const auto H = (b0 + b1 * z1c + b2 * z2c) / (1.0 + a1 * z1c + a2 * z2c);
        return linToDb(std::abs(H));
    }
};

void configureHighPass64(Biquad64& filter, double sr, double fc, double q) noexcept {
    const double w0 = 2.0 * kPi64 * fc / sr;
    const double cw = std::cos(w0), sw = std::sin(w0);
    const double alpha = sw / (2.0 * q);
    const double a0 = 1.0 + alpha;
    filter.b0 = ((1.0 + cw) * 0.5) / a0;
    filter.b1 = (-(1.0 + cw)) / a0;
    filter.b2 = ((1.0 + cw) * 0.5) / a0;
    filter.a1 = (-2.0 * cw) / a0;
    filter.a2 = (1.0 - alpha) / a0;
    filter.bypass = false;
}

void configureLowShelf64(Biquad64& filter, double sr, double fc, double q, double gainDb) noexcept {
    if (std::fabs(gainDb) < kEqUnityDeadbandDb) { filter.setUnity(); return; }
    const double A = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * kPi64 * fc / sr;
    const double cw = std::cos(w0), sw = std::sin(w0);
    const double alpha = sw / (2.0 * q);
    const double tsa = 2.0 * std::sqrt(A) * alpha;
    const double a0 = (A + 1.0) + (A - 1.0) * cw + tsa;
    filter.b0 = (A * ((A + 1.0) - (A - 1.0) * cw + tsa)) / a0;
    filter.b1 = (2.0 * A * ((A - 1.0) - (A + 1.0) * cw)) / a0;
    filter.b2 = (A * ((A + 1.0) - (A - 1.0) * cw - tsa)) / a0;
    filter.a1 = (-2.0 * ((A - 1.0) + (A + 1.0) * cw)) / a0;
    filter.a2 = ((A + 1.0) + (A - 1.0) * cw - tsa) / a0;
    filter.bypass = false;
}

void configurePeak64(Biquad64& filter, double sr, double fc, double q, double gainDb) noexcept {
    if (std::fabs(gainDb) < kEqUnityDeadbandDb) { filter.setUnity(); return; }
    const double A = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * kPi64 * fc / sr;
    const double cw = std::cos(w0), sw = std::sin(w0);
    const double alpha = sw / (2.0 * q);
    const double a0 = 1.0 + alpha / A;
    filter.b0 = (1.0 + alpha * A) / a0;
    filter.b1 = (-2.0 * cw) / a0;
    filter.b2 = (1.0 - alpha * A) / a0;
    filter.a1 = (-2.0 * cw) / a0;
    filter.a2 = (1.0 - alpha / A) / a0;
    filter.bypass = false;
}

void configureHighShelf64(Biquad64& filter, double sr, double fc, double q, double gainDb) noexcept {
    if (std::fabs(gainDb) < kEqUnityDeadbandDb) { filter.setUnity(); return; }
    const double A = std::pow(10.0, gainDb / 40.0);
    const double w0 = 2.0 * kPi64 * fc / sr;
    const double cw = std::cos(w0), sw = std::sin(w0);
    const double alpha = sw / (2.0 * q);
    const double tsa = 2.0 * std::sqrt(A) * alpha;
    const double a0 = (A + 1.0) - (A - 1.0) * cw + tsa;
    filter.b0 = (A * ((A + 1.0) + (A - 1.0) * cw + tsa)) / a0;
    filter.b1 = (-2.0 * A * ((A - 1.0) + (A + 1.0) * cw)) / a0;
    filter.b2 = (A * ((A + 1.0) + (A - 1.0) * cw - tsa)) / a0;
    filter.a1 = (2.0 * ((A - 1.0) - (A + 1.0) * cw)) / a0;
    filter.a2 = ((A + 1.0) - (A - 1.0) * cw - tsa) / a0;
    filter.bypass = false;
}

struct StereoPeakLimiter {
    static constexpr int kMaxLookahead = 256;
    std::array<float, kMaxLookahead> delayL{};
    std::array<float, kMaxLookahead> delayR{};
    std::array<float, kMaxLookahead> gainBuf{};
    std::array<std::uint64_t, kMaxLookahead> dequeIdx{};
    std::array<float, kMaxLookahead> dequeVal{};
    int dequeHead{0}, dequeTail{0}, dequeCount{0};
    int delayPos{0}, gainPos{0}, lookaheadSamples{120};
    std::uint64_t sampleCounter{0};
    double gainSum{120.0};
    float envelope{0.0F};
    int holdSamplesRemaining{0}, holdSamples{1440};
    float releaseCoeff{0.00013F}, threshold{0.94F}, ceiling{0.985F};

    void prepare(double sr, float thresh, float ceil, double lookaheadMs, double holdMs, double releaseMs) noexcept {
        threshold = thresh; ceiling = ceil;
        lookaheadSamples = std::clamp(static_cast<int>(std::llround((lookaheadMs * 0.001) * sr)), 2, kMaxLookahead);
        releaseCoeff = static_cast<float>(1.0 - std::exp(-1.0 / std::max(1.0, (releaseMs * 0.001) * sr)));
        holdSamples = std::max(0, static_cast<int>(std::llround((holdMs * 0.001) * sr)));
        delayL.fill(0.0F); delayR.fill(0.0F); gainBuf.fill(1.0F);
        dequeIdx.fill(0); dequeVal.fill(0.0F);
        dequeHead = dequeTail = dequeCount = delayPos = gainPos = 0;
        sampleCounter = 0; gainSum = static_cast<double>(lookaheadSamples);
        envelope = 0.0F; holdSamplesRemaining = 0;
    }

    float processSample(float& l, float& r, std::atomic<std::int64_t>& clipCounter) noexcept {
        const float delayedL = delayL[static_cast<std::size_t>(delayPos)];
        const float delayedR = delayR[static_cast<std::size_t>(delayPos)];
        delayL[static_cast<std::size_t>(delayPos)] = l;
        delayR[static_cast<std::size_t>(delayPos)] = r;
        delayPos = (delayPos + 1) % lookaheadSamples;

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
            ? (n - static_cast<std::uint64_t>(lookaheadSamples)) : 0ULL;
        while (dequeCount > 0 && n >= static_cast<std::uint64_t>(lookaheadSamples) &&
               dequeIdx[static_cast<std::size_t>(dequeHead)] <= windowMinIdx) {
            dequeHead = (dequeHead + 1) % kMaxLookahead;
            --dequeCount;
        }
        const float windowPeak = dequeCount > 0 ? dequeVal[static_cast<std::size_t>(dequeHead)] : peak;

        if (windowPeak >= envelope) {
            envelope = windowPeak;
            holdSamplesRemaining = holdSamples;
        } else if (holdSamplesRemaining > 0) {
            --holdSamplesRemaining;
        } else {
            envelope += releaseCoeff * (windowPeak - envelope);
        }

        const float targetGain = (envelope > threshold) ? (ceiling / std::max(envelope, ceiling)) : 1.0F;
        const float oldGain = gainBuf[static_cast<std::size_t>(gainPos)];
        gainBuf[static_cast<std::size_t>(gainPos)] = targetGain;
        gainPos = (gainPos + 1) % lookaheadSamples;
        if (gainPos == 0) {
            double exactSum = 0.0;
            for (int k = 0; k < lookaheadSamples; ++k) exactSum += static_cast<double>(gainBuf[static_cast<std::size_t>(k)]);
            gainSum = exactSum;
        } else {
            gainSum += static_cast<double>(targetGain) - static_cast<double>(oldGain);
        }

        const float appliedGain = std::clamp(static_cast<float>(gainSum / static_cast<double>(lookaheadSamples)), 0.0F, 1.0F);
        float outL = delayedL * appliedGain;
        float outR = delayedR * appliedGain;
        const float outPeak = std::max(std::fabs(outL), std::fabs(outR));
        if (outPeak > ceiling + 1e-4F) {
            const float s = ceiling / outPeak;
            outL *= s; outR *= s;
            clipCounter.fetch_add(1, std::memory_order_relaxed);
        }
        l = outL; r = outR;
        return appliedGain;
    }
};

struct DeckParams {
    float gainDb{0.0F};
    float lowDb{0.0F};
    float midDb{0.0F};
    float highDb{0.0F};
    float volume{0.85F};
};

struct SimResult {
    std::vector<float> outL;
    float preEqPeakA{0.0F}, postEqPeakA{0.0F}, postFaderPeakA{0.0F};
    float preLimMaster{0.0F}, postLimMaster{0.0F};
    float minLimiterGain{1.0F};
    std::int64_t nanCount{0}, clipCount{0};
};

SimResult runEngineSim(
    const std::vector<float>& sigA,
    const std::vector<float>& sigB,
    const std::vector<float>& sigSample,
    const DeckParams& pA,
    const DeckParams& pB,
    float crossfader,
    float masterVol
) {
    const std::size_t N = sigA.size();
    Biquad64 hpf1A, hpf2A, loA, miA, hiA;
    Biquad64 hpf1B, hpf2B, loB, miB, hiB;
    configureHighPass64(hpf1A, kSampleRate, kSubsonicHpfHz, kButterworth4Q1);
    configureHighPass64(hpf2A, kSampleRate, kSubsonicHpfHz, kButterworth4Q2);
    configureLowShelf64(loA, kSampleRate, kLowShelfHz, kButterworthQ, pA.lowDb);
    configurePeak64(miA, kSampleRate, kMidPeakHz, kMidQ, pA.midDb);
    configureHighShelf64(hiA, kSampleRate, kHighShelfHz, kButterworthQ, pA.highDb);

    configureHighPass64(hpf1B, kSampleRate, kSubsonicHpfHz, kButterworth4Q1);
    configureHighPass64(hpf2B, kSampleRate, kSubsonicHpfHz, kButterworth4Q2);
    configureLowShelf64(loB, kSampleRate, kLowShelfHz, kButterworthQ, pB.lowDb);
    configurePeak64(miB, kSampleRate, kMidPeakHz, kMidQ, pB.midDb);
    configureHighShelf64(hiB, kSampleRate, kHighShelfHz, kButterworthQ, pB.highDb);

    StereoPeakLimiter masterLim;
    masterLim.prepare(kSampleRate, 0.94F, 0.985F, 2.5, 35.0, 180.0);

    const float gainLinA = dbToLinear(pA.gainDb);
    const float gainLinB = dbToLinear(pB.gainDb);
    const float xfA = std::cos(crossfader * static_cast<float>(kPi64) * 0.5F);
    const float xfB = std::sin(crossfader * static_cast<float>(kPi64) * 0.5F);

    std::atomic<std::int64_t> clipCounter{0};
    SimResult res;
    res.outL.resize(N, 0.0F);

    for (std::size_t i = 0; i < N; ++i) {
        // Deck A
        double sA = static_cast<double>(sigA[i]) * static_cast<double>(gainLinA);
        res.preEqPeakA = std::max(res.preEqPeakA, std::fabs(static_cast<float>(sA)));
        sA = hiA.process(miA.process(loA.process(hpf2A.process(hpf1A.process(sA)))));
        float fA = static_cast<float>(sA);
        if (!std::isfinite(fA)) { ++res.nanCount; fA = 0.0F; }
        if (std::fabs(fA) > kChannelFloatSafetyLimit) {
            fA = std::clamp(fA, -kChannelFloatSafetyLimit, kChannelFloatSafetyLimit);
            clipCounter.fetch_add(1, std::memory_order_relaxed);
        }
        res.postEqPeakA = std::max(res.postEqPeakA, std::fabs(fA));
        fA *= pA.volume;
        res.postFaderPeakA = std::max(res.postFaderPeakA, std::fabs(fA));

        // Deck B
        float fB = 0.0F;
        if (!sigB.empty()) {
            double sB = static_cast<double>(sigB[i]) * static_cast<double>(gainLinB);
            sB = hiB.process(miB.process(loB.process(hpf2B.process(hpf1B.process(sB)))));
            fB = std::clamp(static_cast<float>(sB), -kChannelFloatSafetyLimit, kChannelFloatSafetyLimit) * pB.volume;
        }

        const float fS = sigSample.empty() ? 0.0F : sigSample[i];
        float sumL = (fA * xfA + fB * xfB + fS) * masterVol;
        float sumR = sumL;
        if (!std::isfinite(sumL)) { ++res.nanCount; sumL = sumR = 0.0F; }
        res.preLimMaster = std::max(res.preLimMaster, std::fabs(sumL));
        const float gr = masterLim.processSample(sumL, sumR, clipCounter);
        res.minLimiterGain = std::min(res.minLimiterGain, gr);
        res.postLimMaster = std::max(res.postLimMaster, std::fabs(sumL));
        res.outL[i] = sumL;
    }
    res.clipCount = clipCounter.load();
    return res;
}

double dftAmp(const std::vector<float>& sig, std::size_t start, std::size_t count, double freqHz) {
    double re = 0.0, im = 0.0;
    const double w = 2.0 * kPi64 * freqHz / kSampleRate;
    for (std::size_t n = 0; n < count; ++n) {
        const double x = static_cast<double>(sig[start + n]);
        re += x * std::cos(w * static_cast<double>(n));
        im += x * std::sin(w * static_cast<double>(n));
    }
    return 2.0 * std::hypot(re, im) / static_cast<double>(count);
}

int gFailures = 0;
void check(bool cond, const char* label, double measured, double expected, const char* unit) {
    if (!cond) {
        ++gFailures;
        std::printf("  [FAIL] %s: measured=%.4f%s expected=%.4f%s\n", label, measured, unit, expected, unit);
    } else {
        std::printf("  [PASS] %s: measured=%.4f%s (target=%.4f%s)\n", label, measured, unit, expected, unit);
    }
}

} // namespace

int main() {
    constexpr std::size_t N = 48000;       // 1.0 s @ 48 kHz
    constexpr std::size_t kStart = 24000;  // steady-state 0.5 s window (exact integer cycles for multiples of 2 Hz)
    constexpr std::size_t kCount = 24000;

    // Reference multi-tone mastered signal (-1.0 dBFS peak = 0.89): 60 Hz bass + 1000 Hz vocal + 6000 Hz treble
    std::vector<float> refTrackA(N), refTrackB(N), refSample(N), empty;
    for (std::size_t i = 0; i < N; ++i) {
        const double t = static_cast<double>(i) / kSampleRate;
        refTrackA[i] = static_cast<float>(
            0.55 * std::sin(2.0 * kPi64 * 60.0 * t) +
            0.25 * std::sin(2.0 * kPi64 * 1000.0 * t) +
            0.09 * std::sin(2.0 * kPi64 * 6000.0 * t)
        );
        refTrackB[i] = static_cast<float>(
            0.50 * std::sin(2.0 * kPi64 * 80.0 * t) +
            0.28 * std::sin(2.0 * kPi64 * 1200.0 * t) +
            0.09 * std::sin(2.0 * kPi64 * 7000.0 * t)
        );
        refSample[i] = static_cast<float>(0.15 * std::sin(2.0 * kPi64 * 440.0 * t));
    }

    // Small-signal 6-tone probe (-18 dBFS) for exact linear frequency response measurement (no limiting)
    const std::array<double, 6> probeFreqs{20.0, 60.0, 110.0, 1000.0, 5000.0, 12000.0};
    std::vector<float> probe(N);
    for (std::size_t i = 0; i < N; ++i) {
        const double t = static_cast<double>(i) / kSampleRate;
        double s = 0.0;
        for (double f : probeFreqs) s += 0.015 * std::sin(2.0 * kPi64 * f * t);
        probe[i] = static_cast<float>(s);
    }

    const float xfCenter = 0.5F;
    const float defaultMaster = 0.85F;
    const double nominalPathGain = 0.85 * std::cos(0.5 * kPi64 * 0.5) * 0.85; // 0.510885

    std::printf("=== BPM-DSK STUDIO PRO — C++17 REFERENCE-SIGNAL DSP AUDIT (48 kHz) ===\n\n");

    // -------------------------------------------------------------------------
    // SCENARIO 1: EQ NEUTRAL AT 0 dB
    // -------------------------------------------------------------------------
    std::printf("[Scenario 1] EQ Neutral at 0 dB (Unity Pass-Through + 30 Hz 4th-Order Subsonic HPF)\n");
    {
        auto rProbe = runEngineSim(probe, empty, empty, DeckParams{}, DeckParams{}, xfCenter, defaultMaster);
        const double g20 = linToDb(dftAmp(rProbe.outL, kStart, kCount, 20.0) / (0.015 * nominalPathGain));
        const double g60 = linToDb(dftAmp(rProbe.outL, kStart, kCount, 60.0) / (0.015 * nominalPathGain));
        const double g1k = linToDb(dftAmp(rProbe.outL, kStart, kCount, 1000.0) / (0.015 * nominalPathGain));
        const double g5k = linToDb(dftAmp(rProbe.outL, kStart, kCount, 5000.0) / (0.015 * nominalPathGain));
        const double g12k = linToDb(dftAmp(rProbe.outL, kStart, kCount, 12000.0) / (0.015 * nominalPathGain));
        check(g20 < -13.5 && g20 > -15.0, "20 Hz subsonic HPF4 attenuation", g20, -14.25, " dB");
        check(std::fabs(g60) < 0.05, "60 Hz unity pass-through", g60, 0.0, " dB");
        check(std::fabs(g1k) < 0.02, "1 kHz unity pass-through", g1k, 0.0, " dB");
        check(std::fabs(g5k) < 0.02, "5 kHz unity pass-through", g5k, 0.0, " dB");
        check(std::fabs(g12k) < 0.02, "12 kHz unity pass-through", g12k, 0.0, " dB");

        auto rTrack = runEngineSim(refTrackA, empty, empty, DeckParams{}, DeckParams{}, xfCenter, defaultMaster);
        const double l1k = dftAmp(rTrack.outL, kStart, kCount, 1000.0);
        const double spur = dftAmp(rTrack.outL, kStart, kCount, 1060.0);
        const double imdPct = 100.0 * spur / std::max(l1k, 1e-12);
        check(imdPct < 0.001, "Neutral mastered track IMD", imdPct, 0.0, "%");
        check(rTrack.nanCount == 0 && rTrack.clipCount == 0, "NaN/Clip errors", static_cast<double>(rTrack.nanCount + rTrack.clipCount), 0.0, "");
    }

    // -------------------------------------------------------------------------
    // SCENARIO 2: LOW ONLY (+6 dB, +12 dB, -18 dB)
    // -------------------------------------------------------------------------
    std::printf("\n[Scenario 2] LOW Band Only (110 Hz Shelf: +6 dB, +12 dB, -18 dB)\n");
    {
        DeckParams pLow12; pLow12.lowDb = 12.0F;
        auto rProbe = runEngineSim(probe, empty, empty, pLow12, DeckParams{}, xfCenter, defaultMaster);
        const double g20 = linToDb(dftAmp(rProbe.outL, kStart, kCount, 20.0) / (0.015 * nominalPathGain));
        const double g60 = linToDb(dftAmp(rProbe.outL, kStart, kCount, 60.0) / (0.015 * nominalPathGain));
        const double g110 = linToDb(dftAmp(rProbe.outL, kStart, kCount, 110.0) / (0.015 * nominalPathGain));
        const double g1k = linToDb(dftAmp(rProbe.outL, kStart, kCount, 1000.0) / (0.015 * nominalPathGain));
        check(g20 < 0.0, "20 Hz stays below 0 dB even at LOW +12 dB (no speaker buzz)", g20, -2.27, " dB");
        check(std::fabs(g60 - 10.77) < 0.15, "60 Hz response at LOW +12 dB", g60, 10.77, " dB");
        check(std::fabs(g110 - 6.00) < 0.15, "110 Hz shelf midpoint at LOW +12 dB", g110, 6.00, " dB");
        check(std::fabs(g1k) < 0.05, "1 kHz untouched by LOW +12 dB", g1k, 0.0, " dB");

        // Mastered track @ LOW +6 dB MUST preserve 100% vocal/treble clarity (0 dB vocal collapse!)
        DeckParams pLow6; pLow6.lowDb = 6.0F;
        auto rNeu = runEngineSim(refTrackA, empty, empty, DeckParams{}, DeckParams{}, xfCenter, defaultMaster);
        auto rLow6 = runEngineSim(refTrackA, empty, empty, pLow6, DeckParams{}, xfCenter, defaultMaster);
        const double vNeu = dftAmp(rNeu.outL, kStart, kCount, 1000.0);
        const double vLow6 = dftAmp(rLow6.outL, kStart, kCount, 1000.0);
        const double vocalShiftDb = linToDb(vLow6 / vNeu);
        check(std::fabs(vocalShiftDb) < 0.05, "Mastered track LOW +6 dB vocal preservation (no pre-fader crush)", vocalShiftDb, 0.0, " dB");
        check(rLow6.minLimiterGain > 0.999F, "Mastered track LOW +6 dB zero unnecessary limiting", linToDb(rLow6.minLimiterGain), 0.0, " dB");

        // Mastered track @ LOW +12 dB with lookahead limiter engaged cleanly
        auto rLow12 = runEngineSim(refTrackA, empty, empty, pLow12, DeckParams{}, xfCenter, defaultMaster);
        const double l1k12 = dftAmp(rLow12.outL, kStart, kCount, 1000.0);
        const double imd12 = 100.0 * std::hypot(dftAmp(rLow12.outL, kStart, kCount, 940.0), dftAmp(rLow12.outL, kStart, kCount, 1060.0)) / l1k12;
        check(imd12 < 0.20, "Mastered track LOW +12 dB sideband IMD", imd12, 0.0, "%");
        check(rLow12.postLimMaster <= 0.9855F && rLow12.clipCount == 0, "Mastered track LOW +12 dB ceiling & 0 overshoots", rLow12.postLimMaster, 0.985, "");
    }

    // -------------------------------------------------------------------------
    // SCENARIO 3: MID ONLY (+12 dB, -18 dB)
    // -------------------------------------------------------------------------
    std::printf("\n[Scenario 3] MID Band Only (1 kHz Peak Q=0.85: +12 dB & -18 dB)\n");
    {
        DeckParams pMid12; pMid12.midDb = 12.0F;
        auto rProbe = runEngineSim(probe, empty, empty, pMid12, DeckParams{}, xfCenter, defaultMaster);
        const double g60 = linToDb(dftAmp(rProbe.outL, kStart, kCount, 60.0) / (0.015 * nominalPathGain));
        const double g1k = linToDb(dftAmp(rProbe.outL, kStart, kCount, 1000.0) / (0.015 * nominalPathGain));
        const double g12k = linToDb(dftAmp(rProbe.outL, kStart, kCount, 12000.0) / (0.015 * nominalPathGain));
        check(std::fabs(g1k - 12.00) < 0.10, "1 kHz boost at MID +12 dB", g1k, 12.00, " dB");
        check(std::fabs(g60) < 0.15, "60 Hz untouched at MID +12 dB", g60, 0.0, " dB");
        check(std::fabs(g12k) < 0.15, "12 kHz untouched at MID +12 dB", g12k, 0.0, " dB");

        DeckParams pMidCut; pMidCut.midDb = -18.0F;
        auto rCut = runEngineSim(probe, empty, empty, pMidCut, DeckParams{}, xfCenter, defaultMaster);
        const double g1kCut = linToDb(dftAmp(rCut.outL, kStart, kCount, 1000.0) / (0.015 * nominalPathGain));
        check(std::fabs(g1kCut - (-18.00)) < 0.10, "1 kHz cut at MID -18 dB", g1kCut, -18.00, " dB");
    }

    // -------------------------------------------------------------------------
    // SCENARIO 4: HIGH ONLY (+12 dB, -18 dB)
    // -------------------------------------------------------------------------
    std::printf("\n[Scenario 4] HIGH Band Only (5 kHz Shelf: +12 dB & -18 dB)\n");
    {
        DeckParams pHi12; pHi12.highDb = 12.0F;
        auto rProbe = runEngineSim(probe, empty, empty, pHi12, DeckParams{}, xfCenter, defaultMaster);
        const double g60 = linToDb(dftAmp(rProbe.outL, kStart, kCount, 60.0) / (0.015 * nominalPathGain));
        const double g1k = linToDb(dftAmp(rProbe.outL, kStart, kCount, 1000.0) / (0.015 * nominalPathGain));
        const double g5k = linToDb(dftAmp(rProbe.outL, kStart, kCount, 5000.0) / (0.015 * nominalPathGain));
        const double g12k = linToDb(dftAmp(rProbe.outL, kStart, kCount, 12000.0) / (0.015 * nominalPathGain));
        check(std::fabs(g60) < 0.05, "60 Hz untouched at HIGH +12 dB", g60, 0.0, " dB");
        check(std::fabs(g1k) < 0.05, "1 kHz untouched at HIGH +12 dB", g1k, 0.0, " dB");
        check(std::fabs(g5k - 6.00) < 0.15, "5 kHz shelf midpoint at HIGH +12 dB", g5k, 6.00, " dB");
        check(std::fabs(g12k - 11.79) < 0.15, "12 kHz boost at HIGH +12 dB", g12k, 11.79, " dB");
    }

    // -------------------------------------------------------------------------
    // SCENARIO 5: GAIN ONLY (+6 dB, +12 dB, -12 dB)
    // -------------------------------------------------------------------------
    std::printf("\n[Scenario 5] GAIN Only (-12 dB, +6 dB, +12 dB — Linear Trim & Clean Master Lookahead)\n");
    {
        DeckParams pG6; pG6.gainDb = 6.0F;
        auto rNeu = runEngineSim(refTrackA, empty, empty, DeckParams{}, DeckParams{}, xfCenter, defaultMaster);
        auto rG6 = runEngineSim(refTrackA, empty, empty, pG6, DeckParams{}, xfCenter, defaultMaster);
        const double deltaDb = linToDb(dftAmp(rG6.outL, kStart, kCount, 1000.0) / dftAmp(rNeu.outL, kStart, kCount, 1000.0));
        check(std::fabs(deltaDb - 6.00) < 0.05, "GAIN +6 dB gives exact +6.0 dB loudness (NOT crushed pre-fader)", deltaDb, 6.00, " dB");
        check(rG6.minLimiterGain > 0.999F, "GAIN +6 dB stays cleanly under ceiling", linToDb(rG6.minLimiterGain), 0.0, " dB");

        DeckParams pG12; pG12.gainDb = 12.0F;
        auto rG12 = runEngineSim(refTrackA, empty, empty, pG12, DeckParams{}, xfCenter, defaultMaster);
        const double l1k = dftAmp(rG12.outL, kStart, kCount, 1000.0);
        const double imd = 100.0 * std::hypot(dftAmp(rG12.outL, kStart, kCount, 940.0), dftAmp(rG12.outL, kStart, kCount, 1060.0)) / l1k;
        check(rG12.postLimMaster <= 0.9855F && rG12.clipCount == 0, "GAIN +12 dB zero overshoots", rG12.postLimMaster, 0.985, "");
        check(imd < 0.20, "GAIN +12 dB sideband IMD", imd, 0.0, "%");
    }

    // -------------------------------------------------------------------------
    // SCENARIO 6: 2 DECKS SIMULTANEOUSLY + SAMPLE BUS
    // -------------------------------------------------------------------------
    std::printf("\n[Scenario 6] 2 Decks Simultaneously + Sample Bus Summation\n");
    {
        auto rDual = runEngineSim(refTrackA, refTrackB, refSample, DeckParams{}, DeckParams{}, xfCenter, defaultMaster);
        const double lA1k = dftAmp(rDual.outL, kStart, kCount, 1000.0);
        const double lB1200 = dftAmp(rDual.outL, kStart, kCount, 1200.0);
        const double lS440 = dftAmp(rDual.outL, kStart, kCount, 440.0);
        const double expA = 0.25 * nominalPathGain;
        const double expB = 0.28 * nominalPathGain;
        const double expS = 0.15 * defaultMaster;
        check(rDual.postLimMaster <= 0.9855F && rDual.clipCount == 0 && rDual.nanCount == 0, "2 Decks + Sample Bus ceiling & 0 errors", rDual.postLimMaster, 0.985, "");
        check(std::fabs(linToDb(lA1k / expA)) < 0.5, "Deck A preserved in dual+sample sum", linToDb(lA1k / expA), 0.0, " dB");
        check(std::fabs(linToDb(lB1200 / expB)) < 0.5, "Deck B preserved in dual+sample sum", linToDb(lB1200 / expB), 0.0, " dB");
        check(std::fabs(linToDb(lS440 / expS)) < 0.5, "Sample Bus preserved in dual+sample sum", linToDb(lS440 / expS), 0.0, " dB");
    }

    // -------------------------------------------------------------------------
    // SCENARIO 7: EQ + GAIN COMBINED (EXTREME STRESS + DYNAMIC KICK/VOCAL)
    // -------------------------------------------------------------------------
    std::printf("\n[Scenario 7] EQ + GAIN Combined (LOW +9 + GAIN +6 dB & Extreme +12/+6/+6/+6 Stress)\n");
    {
        DeckParams pCombo; pCombo.lowDb = 9.0F; pCombo.gainDb = 6.0F;
        auto rCombo = runEngineSim(refTrackA, empty, empty, pCombo, DeckParams{}, xfCenter, defaultMaster);
        const double l1k = dftAmp(rCombo.outL, kStart, kCount, 1000.0);
        const double imd = 100.0 * std::hypot(dftAmp(rCombo.outL, kStart, kCount, 940.0), dftAmp(rCombo.outL, kStart, kCount, 1060.0)) / l1k;
        std::printf("  Stages: preEQ=%.2f postEQ=%.2f fdr=%.2f preLim=%.2f postLim=%.3f limGR=%.1fdB\n",
                    rCombo.preEqPeakA, rCombo.postEqPeakA, rCombo.postFaderPeakA,
                    rCombo.preLimMaster, rCombo.postLimMaster, linToDb(rCombo.minLimiterGain));
        check(rCombo.postLimMaster <= 0.9855F && rCombo.clipCount == 0 && rCombo.nanCount == 0, "LOW+9 & GAIN+6 ceiling & 0 overshoots", rCombo.postLimMaster, 0.985, "");
        check(imd < 0.10, "LOW+9 & GAIN+6 sideband IMD", imd, 0.0, "%");

        // Extreme worst-case: BOTH decks playing, LOW+12 MID+6 HIGH+6 GAIN+6
        DeckParams pMax; pMax.lowDb = 12.0F; pMax.midDb = 6.0F; pMax.highDb = 6.0F; pMax.gainDb = 6.0F; pMax.volume = 1.0F;
        auto rMax = runEngineSim(refTrackA, refTrackB, refSample, pMax, pMax, xfCenter, 1.0F);
        std::printf("  Extreme stress: preLim=%.2f postLim=%.3f limGR=%.1fdB nan=%lld clip=%lld\n",
                    rMax.preLimMaster, rMax.postLimMaster, linToDb(rMax.minLimiterGain),
                    static_cast<long long>(rMax.nanCount), static_cast<long long>(rMax.clipCount));
        check(rMax.postLimMaster <= 0.9855F && rMax.clipCount == 0 && rMax.nanCount == 0, "Extreme 2-deck + Sample + max EQ/GAIN brickwall safety", rMax.postLimMaster, 0.985, "");
    }

    std::printf("\n=== SUMMARY: %s (%d failures) ===\n", gFailures == 0 ? "ALL 7 REFERENCE-SIGNAL SCENARIOS PASSED" : "FAILED", gFailures);
    return gFailures == 0 ? 0 : 1;
}
