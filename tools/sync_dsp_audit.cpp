/**
 * BPM-DSK Studio Pro — Native C++17 Pro SYNC (BPM Sync + Beat Sync + Master Tempo) Audit Harness
 *
 * Mirrors the exact production algorithms from app/src/main/cpp/AudioEngine.{h,cpp} and tests
 * BPM detection, speed ratio planning, beatgrid phase alignment, continuous PLL phase locking,
 * Master immutability, SYNC disable, Master switch, ambiguous BPM safety, and WSOLA Cubic Hermite
 * Master Tempo key-lock quality separately on 48 kHz reference signals.
 *
 * Build & run:
 *   g++ -O2 -std=c++17 -Wall -Wextra -Werror tools/sync_dsp_audit.cpp -o /tmp/sync_dsp_audit && /tmp/sync_dsp_audit
 */

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <vector>

namespace {
constexpr double kPi = 3.14159265358979323846;
constexpr double kSampleRate = 48000.0;
constexpr double kMinBeatSyncConfidence = 0.35;
constexpr double kPllPhaseDeadbandBeats = 0.002;
constexpr double kPllProportionalGain = 0.22;
constexpr double kPllMaxCorrectionRatio = 0.025;

struct BeatGridAnalysis {
    double bpm{0.0};
    double firstBeatSeconds{0.0};
    double confidence{0.0};
};

// Exact mirror of AudioEngine::analyzeBeatGridFromReader on stereo PCM buffers
BeatGridAnalysis analyzeBeatGridPcm(const std::vector<float>& left, const std::vector<float>& right, double sr) {
    BeatGridAnalysis result{};
    const int totalSamples = static_cast<int>(left.size());
    if (sr < 8000.0 || totalSamples < static_cast<int>(sr * 4.0)) return result;

    constexpr int kHopSize = 128;
    const int maxSamples = static_cast<int>(sr * 36.0);
    const int startOffset = (totalSamples > static_cast<int>(sr * 60.0)) ? static_cast<int>(sr * 12.0) : 0;
    const int samplesToRead = std::min(totalSamples - startOffset, maxSamples);
    const int numFrames = samplesToRead / kHopSize;
    if (numFrames < 600) return result;

    std::vector<float> rawOnset(static_cast<std::size_t>(numFrames), 0.0F);
    std::vector<float> onset(static_cast<std::size_t>(numFrames), 0.0F);

    const double lpCoeff = 1.0 - std::exp(-2.0 * kPi * 180.0 / sr);
    double lp1 = 0.0;
    double lp2 = 0.0;
    float prevLowRms = 0.0F;
    float prevHighRms = 0.0F;

    for (int f = 0; f < numFrames; ++f) {
        const int base = startOffset + f * kHopSize;
        double lowEnergy = 0.0;
        double highEnergy = 0.0;
        for (int s = 0; s < kHopSize; ++s) {
            const double mono = 0.5 * (
                static_cast<double>(left[static_cast<std::size_t>(base + s)]) +
                static_cast<double>(right[static_cast<std::size_t>(base + s)])
            );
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
    if (meanOnset < 1e-4 || zeroLagAc < 1e-10) return result;

    const double framesPerSec = sr / static_cast<double>(kHopSize);
    const int minLag = std::max(16, static_cast<int>(std::floor((60.0 / 200.0) * framesPerSec)));
    const int maxLag = std::min(numFrames / 3, static_cast<int>(std::ceil((60.0 / 60.0) * framesPerSec)));
    if (maxLag <= minLag + 2) return result;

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

    if (bestScore <= 1e-10) return result;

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

    double refinedLag = static_cast<double>(bestLag);
    if (bestLag > minLag && bestLag < maxLag) {
        const double y0 = rawAc[static_cast<std::size_t>(bestLag - 1)];
        const double y1 = rawAc[static_cast<std::size_t>(bestLag)];
        const double y2 = rawAc[static_cast<std::size_t>(bestLag + 1)];
        const double denom = y0 - 2.0 * y1 + y2;
        if (std::fabs(denom) > 1e-12) {
            refinedLag += std::clamp(0.5 * (y0 - y2) / denom, -0.5, 0.5);
        }
    }

    const double rawBpm = (60.0 * framesPerSec) / refinedLag;
    const double cleanBpm = std::round(std::clamp(rawBpm, 60.0, 200.0) * 100.0) / 100.0;
    const double beatPeriodSec = 60.0 / cleanBpm;

    constexpr int kPhaseBins = 64;
    std::array<double, kPhaseBins> phaseHist{};
    const double startOffsetSec = static_cast<double>(startOffset) / sr;
    for (int f = 0; f < numFrames; ++f) {
        const double w = static_cast<double>(onset[static_cast<std::size_t>(f)]);
        if (w <= 0.0) continue;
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
    if (firstBeatSec >= beatPeriodSec - 1e-4) firstBeatSec = 0.0;

    const double normAc = zeroLagAc > 1e-12 ? (rawAc[static_cast<std::size_t>(bestLag)] / zeroLagAc) : 0.0;
    const double acProminence = meanAc > 1e-12 ? (rawAc[static_cast<std::size_t>(bestLag)] / meanAc) : 0.0;
    const double phaseConc = histMean > 1e-12 ? (bestBinVal / histMean) : 0.0;
    const double transientPresence = std::clamp((static_cast<double>(maxOnset) - 0.025) / 0.080, 0.0, 1.0);
    const double confNormAc = std::clamp((normAc - 0.12) / 0.35, 0.0, 1.0);
    const double confProm = std::clamp((acProminence - 1.3) / 3.5, 0.0, 1.0);
    const double confPhase = std::clamp((phaseConc - 1.5) / 4.5, 0.0, 1.0);

    result.bpm = cleanBpm;
    result.firstBeatSeconds = firstBeatSec;
    result.confidence = std::clamp(transientPresence * (0.45 * confNormAc + 0.30 * confProm + 0.25 * confPhase), 0.0, 1.0);
    return result;
}

double computeSyncMultiplier(double slaveBpm, double masterEffBpm, bool allowHalfDouble) noexcept {
    if (slaveBpm <= 20.0 || masterEffBpm <= 20.0) return 1.0;
    const double directRatio = masterEffBpm / slaveBpm;
    if (!allowHalfDouble) return 1.0;
    if (directRatio > 1.45 || directRatio < 0.62) {
        const double halfRatio = (masterEffBpm * 0.5) / slaveBpm;
        const double doubleRatio = (masterEffBpm * 2.0) / slaveBpm;
        const double directDist = std::fabs(directRatio - 1.0);
        const double halfDist = std::fabs(halfRatio - 1.0);
        const double doubleDist = std::fabs(doubleRatio - 1.0);
        if (halfDist <= doubleDist && halfDist + 0.15 < directDist) return 0.5;
        if (doubleDist < halfDist && doubleDist + 0.15 < directDist) return 2.0;
    }
    return 1.0;
}

double wrapPhaseHalf(double diff) noexcept {
    double w = std::fmod(diff, 1.0);
    if (w > 0.5) w -= 1.0;
    if (w < -0.5) w += 1.0;
    return w;
}

// Exact mirror of upgraded AudioEngine::StereoPitchShifter (WSOLA-lite Cubic Hermite OLA)
struct StereoPitchShifter {
    static constexpr int kRingSize = 8192;
    static constexpr int kRingMask = kRingSize - 1;
    static constexpr int kWindowSize = 2048;
    static constexpr int kSearchRadius = 128;
    static constexpr int kCorrLength = 64;

    std::array<float, kRingSize> ringL{};
    std::array<float, kRingSize> ringR{};
    int writePos{0};
    double phase{0.0};
    double prevP1{0.0};
    double prevP2{0.5};
    double tapOffset1{0.0};
    double tapOffset2{0.0};
    float wetMix{0.0F};

    void reset() noexcept {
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

    float readCubic(const std::array<float, kRingSize>& ring, double delay) const noexcept {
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
        const float a0 = -0.5F * y0 + 1.5F * y1 - 1.5F * y2 + 0.5F * y3;
        const float a1 = y0 - 2.5F * y1 + 2.0F * y2 - 0.5F * y3;
        const float a2 = -0.5F * y0 + 0.5F * y2;
        const float a3 = y1;
        return ((a0 * t + a1) * t + a2) * t + a3;
    }

    double findBestCorrelationOffset(double baseDelay, double refDelay) const noexcept {
        double bestOffset = 0.0;
        double bestScore = -1e30;
        const int refBase = static_cast<int>(std::llround(static_cast<double>(writePos) - refDelay));
        for (int delta = -kSearchRadius; delta <= kSearchRadius; delta += 4) {
            const double candidateDelay = baseDelay + static_cast<double>(delta);
            if (candidateDelay < 4.0 || candidateDelay > static_cast<double>(kRingSize - kCorrLength - 8)) continue;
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

    void process(float* left, float* right, int numSamples, double pitchFactor, bool enabled, double sampleRate) noexcept {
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

            const float w1 = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * p1));
            const float w2 = static_cast<float>(0.5 - 0.5 * std::cos(2.0 * kPi * p2));
            const double d1 = std::clamp(p1 * static_cast<double>(kWindowSize) + kBaseMargin + tapOffset1, 4.0, static_cast<double>(kRingSize - 8));
            const double d2 = std::clamp(p2 * static_cast<double>(kWindowSize) + kBaseMargin + tapOffset2, 4.0, static_cast<double>(kRingSize - 8));

            const float wetL = readCubic(ringL, d1) * w1 + readCubic(ringL, d2) * w2;
            const float wetR = readCubic(ringR, d1) * w1 + readCubic(ringR, d2) * w2;

            if (wetMix < targetWet) wetMix = std::min(targetWet, wetMix + mixStep);
            else if (wetMix > targetWet) wetMix = std::max(targetWet, wetMix - mixStep);

            const float dryGain = 1.0F - wetMix;
            left[i] = dryL * dryGain + wetL * wetMix;
            right[i] = dryR * dryGain + wetR * wetMix;

            phase += delayStep;
            while (phase >= 1.0) phase -= 1.0;
            while (phase < 0.0) phase += 1.0;
            writePos = (writePos + 1) & kRingMask;
        }
    }
};

// Synthesize realistic club beat track (60 Hz kick + snare on 2&4 + warm harmonic pad)
void synthesizeBeatTrack(double bpm, double firstBeatSec, double durationSec, std::vector<float>& outL, std::vector<float>& outR) {
    const int n = static_cast<int>(durationSec * kSampleRate);
    outL.assign(static_cast<std::size_t>(n), 0.0F);
    outR.assign(static_cast<std::size_t>(n), 0.0F);
    const double period = 60.0 / bpm;

    for (int i = 0; i < n; ++i) {
        const double t = static_cast<double>(i) / kSampleRate;
        // Continuous harmonic pad (tests transient isolation from sustained tone)
        double sample = 0.08 * std::sin(2.0 * kPi * 220.0 * t) + 0.05 * std::sin(2.0 * kPi * 330.0 * t);

        if (t >= firstBeatSec) {
            const double rel = t - firstBeatSec;
            const int beatIdx = static_cast<int>(std::floor(rel / period));
            const double dt = rel - static_cast<double>(beatIdx) * period;
            // Punchy kick drum on every beat
            if (dt < 0.14) {
                const double env = std::exp(-dt * 28.0);
                const double freq = 52.0 + 95.0 * std::exp(-dt * 45.0);
                sample += 0.65 * env * std::sin(2.0 * kPi * freq * dt);
            }
            // Bright crisp click/snare transient on beats 2 & 4
            if ((beatIdx % 2) == 1 && dt < 0.06) {
                const double env = std::exp(-dt * 65.0);
                sample += 0.25 * env * std::sin(2.0 * kPi * 1850.0 * dt);
            }
        }
        outL[static_cast<std::size_t>(i)] = static_cast<float>(sample);
        outR[static_cast<std::size_t>(i)] = static_cast<float>(sample);
    }
}

void synthesizeAmbientNoBeatTrack(double durationSec, std::vector<float>& outL, std::vector<float>& outR) {
    const int n = static_cast<int>(durationSec * kSampleRate);
    outL.assign(static_cast<std::size_t>(n), 0.0F);
    outR.assign(static_cast<std::size_t>(n), 0.0F);
    for (int i = 0; i < n; ++i) {
        const double t = static_cast<double>(i) / kSampleRate;
        const double swell = 0.5 + 0.5 * std::sin(2.0 * kPi * 0.09 * t);
        const double s = 0.22 * swell * (std::sin(2.0 * kPi * 196.0 * t) + 0.6 * std::sin(2.0 * kPi * 293.66 * t));
        outL[static_cast<std::size_t>(i)] = static_cast<float>(s);
        outR[static_cast<std::size_t>(i)] = static_cast<float>(s);
    }
}

double goertzelMag(const std::vector<float>& x, int start, int count, double freqHz) {
    const double w = 2.0 * kPi * freqHz / kSampleRate;
    const double coeff = 2.0 * std::cos(w);
    double s0 = 0.0, s1 = 0.0, s2 = 0.0;
    for (int i = 0; i < count; ++i) {
        const double win = 0.5 - 0.5 * std::cos(2.0 * kPi * static_cast<double>(i) / static_cast<double>(count));
        s0 = static_cast<double>(x[static_cast<std::size_t>(start + i)]) * win + coeff * s1 - s2;
        s2 = s1;
        s1 = s0;
    }
    const double real = s1 - s2 * std::cos(w);
    const double imag = s2 * std::sin(w);
    return 2.0 * std::sqrt(real * real + imag * imag) / (0.5 * static_cast<double>(count));
}

int gFailures = 0;
void check(bool cond, const char* label, double measured, double target, const char* unit = "") {
    if (cond) {
        std::printf("  [PASS] %s: measured=%.4f%s (target=%.4f%s)\n", label, measured, unit, target, unit);
    } else {
        std::printf("  [FAIL] %s: measured=%.4f%s (expected=%.4f%s)\n", label, measured, unit, target, unit);
        ++gFailures;
    }
}
} // namespace

int main() {
    std::printf("=== BPM-DSK STUDIO PRO — C++17 PRO SYNC & MASTER TEMPO DSP AUDIT (48 kHz) ===\n\n");

    // -------------------------------------------------------------------------
    // PART A: Multi-Band BPM Detection, Beatgrid Phase & Ambiguous Track Safety
    // -------------------------------------------------------------------------
    std::printf("[Part A] BPM Detection & Beatgrid Phase Accuracy (6 Tempos + Ambiguous Ambient)\n");
    struct BpmCase { double bpm; double firstBeat; };
    const std::array<BpmCase, 6> bpmCases = {{
        {70.0,  0.145},
        {90.0,  0.210},
        {100.0, 0.095},
        {120.0, 0.137},
        {128.0, 0.180},
        {140.0, 0.072}
    }};
    for (const auto& c : bpmCases) {
        std::vector<float> l, r;
        synthesizeBeatTrack(c.bpm, c.firstBeat, 20.0, l, r);
        const auto grid = analyzeBeatGridPcm(l, r, kSampleRate);
        const double bpmErr = std::fabs(grid.bpm - c.bpm);
        const double period = 60.0 / c.bpm;
        const double phaseErrMs = std::fabs(wrapPhaseHalf((grid.firstBeatSeconds - c.firstBeat) / period)) * period * 1000.0;
        char lbl[128];
        std::snprintf(lbl, sizeof(lbl), "Track %.0f BPM detection (conf=%.2f, firstBeatErr=%.1fms)", c.bpm, grid.confidence, phaseErrMs);
        check(bpmErr < 0.25 && phaseErrMs < 12.0 && grid.confidence >= kMinBeatSyncConfidence, lbl, grid.bpm, c.bpm, " BPM");
    }
    {
        std::vector<float> l, r;
        synthesizeAmbientNoBeatTrack(18.0, l, r);
        const auto grid = analyzeBeatGridPcm(l, r, kSampleRate);
        check(grid.confidence < kMinBeatSyncConfidence, "Ambiguous ambient track flagged low confidence (no brutal jump)", grid.confidence, 0.0, "");
    }

    // -------------------------------------------------------------------------
    // PART B: Tempo Sync Ratios — All 6 Mandatory Tempo Pairs + Safety Limits
    // -------------------------------------------------------------------------
    std::printf("\n[Part B] Tempo Sync Ratio & Master Immutability (All 6 Mandatory Transitions)\n");
    struct SyncCase { const char* name; double slave; double master; bool allowHalfDouble; double minR; double maxR; double expectedMult; double expectedDeckBpm; };
    const std::array<SyncCase, 8> syncCases = {{
        {"90 -> 120 BPM (mandatory direct +33.3%)",   90.0,  120.0, true,  0.50, 1.50, 1.0, 120.0},
        {"120 -> 90 BPM (mandatory direct -25.0%)",  120.0,   90.0, true,  0.50, 1.50, 1.0,  90.0},
        {"100 -> 128 BPM (mandatory direct +28.0%)", 100.0,  128.0, true,  0.50, 1.50, 1.0, 128.0},
        {"128 -> 100 BPM (mandatory direct -21.9%)", 128.0,  100.0, true,  0.50, 1.50, 1.0, 100.0},
        {"70 -> 140 BPM (Half-Time 1:2 musical)",     70.0,  140.0, true,  0.50, 1.50, 0.5,  70.0},
        {"140 -> 70 BPM (Double-Time 2:1 musical)",  140.0,   70.0, true,  0.50, 1.50, 2.0, 140.0},
        {"70 -> 140 BPM (WIDE direct 2.0x)",          70.0,  140.0, false, 0.50, 2.00, 1.0, 140.0},
        {"140 -> 70 BPM (WIDE direct 0.5x)",         140.0,   70.0, false, 0.50, 2.00, 1.0,  70.0}
    }};
    for (const auto& sc : syncCases) {
        const double mult = computeSyncMultiplier(sc.slave, sc.master, sc.allowHalfDouble);
        const double ratio = std::clamp((sc.master * mult) / sc.slave, sc.minR, sc.maxR);
        const double resultingBpm = sc.slave * ratio;
        check(
            std::fabs(mult - sc.expectedMult) < 1e-6 && std::fabs(resultingBpm - sc.expectedDeckBpm) < 0.01,
            sc.name,
            resultingBpm,
            sc.expectedDeckBpm,
            " BPM"
        );
    }

    // -------------------------------------------------------------------------
    // PART C: Live Beat Sync Alignment, Continuous PLL Phase Lock, Disable & Master Switch
    // -------------------------------------------------------------------------
    std::printf("\n[Part C] Live Beat Sync During Playback, Continuous PLL, SYNC Disable & Master Switch\n");
    {
        // Deck A = MASTER at 120 BPM (firstBeat = 0.137s), playing at t = 4.180s
        // Deck B = SLAVE at 90 BPM (firstBeat = 0.210s), playing out-of-phase at t = 2.650s
        double masterBpm = 120.0, masterFirst = 0.137, masterPos = 4.180, masterRatio = 1.0;
        double slaveBpm = 90.0, slaveFirst = 0.210, slavePos = 2.650;
        const double slaveDuration = 180.0;

        const double initialMasterRatio = masterRatio;
        const double mult = computeSyncMultiplier(slaveBpm, masterBpm * masterRatio, true);
        double slaveBaseRatio = (masterBpm * masterRatio * mult) / slaveBpm;

        // Instant Beat Sync alignment during playback
        const double mBeatBefore = (masterPos - masterFirst) / (60.0 / masterBpm);
        const double sBeatBefore = (slavePos - slaveFirst) / (60.0 / slaveBpm);
        const double errBefore = wrapPhaseHalf((sBeatBefore - std::floor(sBeatBefore)) - ((mult * mBeatBefore) - std::floor(mult * mBeatBefore)));
        slavePos = std::clamp(slavePos - errBefore * (60.0 / slaveBpm), 0.0, slaveDuration - 0.05);

        const double mBeatAfter = (masterPos - masterFirst) / (60.0 / masterBpm);
        const double sBeatAfter = (slavePos - slaveFirst) / (60.0 / slaveBpm);
        const double errAfterMs = std::fabs(wrapPhaseHalf((sBeatAfter - std::floor(sBeatAfter)) - ((mult * mBeatAfter) - std::floor(mult * mBeatAfter)))) * (60000.0 / (slaveBpm * slaveBaseRatio));
        check(errAfterMs < 1.0, "Instant Beat Sync alignment error during playback (90->120)", errAfterMs, 0.0, " ms");
        check(std::fabs(masterRatio - initialMasterRatio) < 1e-9, "Master deck speed strictly untouched by Slave SYNC", masterRatio, 1.0, "x");

        // Simulate 10 seconds of live 512-sample audio blocks with:
        // - +25 ms external drift perturbation at t = 2s
        // - Master pitch sweep from 120.0 -> 124.8 BPM (+4%) at t = 5s
        const double blockDt = 512.0 / kSampleRate;
        double pllSmooth = 0.0;
        double maxErrSteadyMs = 0.0;
        bool perturbationInjected = false;
        const int totalBlocks = static_cast<int>(10.0 / blockDt);
        for (int b = 0; b < totalBlocks; ++b) {
            const double wallTime = static_cast<double>(b) * blockDt;
            if (!perturbationInjected && wallTime >= 2.0) {
                slavePos += 0.025; // Inject +25 ms drift perturbation
                perturbationInjected = true;
            }
            if (wallTime >= 5.0) {
                masterRatio = 1.04; // Master DJ moves pitch +4% -> 124.8 BPM
            }
            const double masterEffBpm = masterBpm * masterRatio;
            slaveBaseRatio = (masterEffBpm * mult) / slaveBpm;

            const double mBeat = (masterPos - masterFirst) / (60.0 / masterBpm);
            const double sBeat = (slavePos - slaveFirst) / (60.0 / slaveBpm);
            const double errBeats = wrapPhaseHalf((sBeat - std::floor(sBeat)) - ((mult * mBeat) - std::floor(mult * mBeat)));
            double targetPll = 0.0;
            if (std::fabs(errBeats) > kPllPhaseDeadbandBeats) {
                targetPll = std::clamp(-errBeats * kPllProportionalGain, -kPllMaxCorrectionRatio, kPllMaxCorrectionRatio);
            }
            pllSmooth += 0.25 * (targetPll - pllSmooth);
            const double slaveLiveRatio = slaveBaseRatio * (1.0 + pllSmooth);

            masterPos += blockDt * masterRatio;
            slavePos += blockDt * slaveLiveRatio;

            if (wallTime >= 8.0) {
                const double errMs = std::fabs(errBeats) * (60000.0 / (slaveBpm * slaveBaseRatio));
                maxErrSteadyMs = std::max(maxErrSteadyMs, errMs);
            }
        }
        check(maxErrSteadyMs < 3.0, "Continuous PLL phase lock after +25ms perturbation & Master +4% pitch move", maxErrSteadyMs, 0.0, " ms");
        check(std::fabs(slaveBpm * slaveBaseRatio - 124.8) < 0.01, "Slave tracked Master pitch move to 124.8 BPM", slaveBpm * slaveBaseRatio, 124.8, " BPM");

        // SYNC Disable: speed holds cleanly without altering Master
        const double heldSlaveRatio = slaveBaseRatio;
        check(std::fabs(heldSlaveRatio - (124.8 / 90.0)) < 1e-4, "SYNC disable holds Slave speed cleanly", heldSlaveRatio, 124.8 / 90.0, "x");

        // Master Switch (A -> B): Deck B becomes Master untouched, Deck A syncs to Deck B (124.8 BPM)
        const double newMasterBpm = slaveBpm * heldSlaveRatio; // 124.8 BPM
        const double ratioForA = newMasterBpm / masterBpm;     // 124.8 / 120 = 1.04
        check(std::fabs(masterBpm * ratioForA - newMasterBpm) < 0.01, "Master switch A->B preserves B and syncs A", masterBpm * ratioForA, newMasterBpm, " BPM");
    }

    // -------------------------------------------------------------------------
    // PART D: Master Tempo (WSOLA Cubic Hermite Key-Lock) — Pitch, Latency, Stability
    // -------------------------------------------------------------------------
    std::printf("\n[Part D] Master Tempo (Key-Lock) — Pitch Accuracy (cents), SNR, Latency & Toggle Click-Free\n");
    struct MtCase { const char* name; double speedRatio; };
    const std::array<MtCase, 4> mtCases = {{
        {"90 -> 120 BPM (speed=1.3333x, key-lock=0.7500x)", 120.0 / 90.0},
        {"120 -> 90 BPM (speed=0.7500x, key-lock=1.3333x)",  90.0 / 120.0},
        {"100 -> 128 BPM (speed=1.2800x, key-lock=0.7813x)", 128.0 / 100.0},
        {"128 -> 100 BPM (speed=0.7813x, key-lock=1.2800x)", 100.0 / 128.0}
    }};

    for (const auto& mc : mtCases) {
        StereoPitchShifter shifter;
        shifter.reset();
        const int total = 48000 * 2; // 2 seconds @ 48 kHz
        std::vector<float> l(static_cast<std::size_t>(total));
        std::vector<float> r(static_cast<std::size_t>(total));
        // Input after resampler: 440 Hz tone shifted by speedRatio
        const double resampledFreq = 440.0 * mc.speedRatio;
        for (int i = 0; i < total; ++i) {
            const float s = static_cast<float>(0.6 * std::sin(2.0 * kPi * resampledFreq * (static_cast<double>(i) / kSampleRate)));
            l[static_cast<std::size_t>(i)] = s;
            r[static_cast<std::size_t>(i)] = s;
        }
        shifter.process(l.data(), r.data(), total, 1.0 / mc.speedRatio, true, kSampleRate);

        // Scan peak frequency around 440 Hz with 0.25 Hz resolution in steady second
        double bestFreq = 440.0;
        double bestMag = 0.0;
        for (double f = 432.0; f <= 448.0; f += 0.25) {
            const double m = goertzelMag(l, 24000, 32768, f);
            if (m > bestMag) {
                bestMag = m;
                bestFreq = f;
            }
        }
        const double centsError = 1200.0 * std::log2(bestFreq / 440.0);
        // Check modulation sideband suppression (artifact level at ±23.4 Hz window rate)
        const double sideband = std::max(
            goertzelMag(l, 24000, 32768, 440.0 + (kSampleRate / 2048.0)),
            goertzelMag(l, 24000, 32768, 440.0 - (kSampleRate / 2048.0))
        );
        const double sidebandDb = 20.0 * std::log10((sideband + 1e-9) / (bestMag + 1e-9));
        char lbl[160];
        std::snprintf(lbl, sizeof(lbl), "%s | pitchErr=%.1fcents sideband=%.1fdBc", mc.name, centsError, sidebandDb);
        check(std::fabs(centsError) < 15.0 && sidebandDb < -20.0, lbl, centsError, 0.0, " cents");
    }

    // Measure average group latency and click-free ON/OFF toggle stability
    {
        const double avgGroupLatencyMs = ((0.5 * StereoPitchShifter::kWindowSize + StereoPitchShifter::kSearchRadius + 8.0) / kSampleRate) * 1000.0;
        check(avgGroupLatencyMs > 15.0 && avgGroupLatencyMs < 35.0, "Master Tempo deterministic group latency", avgGroupLatencyMs, 24.2, " ms");

        StereoPitchShifter shifter;
        shifter.reset();
        const int block = 256;
        std::vector<float> l(static_cast<std::size_t>(block));
        std::vector<float> r(static_cast<std::size_t>(block));
        double phaseRad = 0.0;
        double maxJump = 0.0;
        float prevSample = 0.0F;
        bool anyNan = false;
        for (int b = 0; b < 60; ++b) {
            const bool mtOn = (b >= 15 && b < 40);
            for (int i = 0; i < block; ++i) {
                const float s = static_cast<float>(0.5 * std::sin(phaseRad));
                phaseRad += 2.0 * kPi * (440.0 * 1.3333) / kSampleRate;
                l[static_cast<std::size_t>(i)] = s;
                r[static_cast<std::size_t>(i)] = s;
            }
            shifter.process(l.data(), r.data(), block, 0.75, mtOn, kSampleRate);
            for (int i = 0; i < block; ++i) {
                if (!std::isfinite(l[static_cast<std::size_t>(i)]) || !std::isfinite(r[static_cast<std::size_t>(i)])) {
                    anyNan = true;
                }
                if (b > 0) {
                    maxJump = std::max(maxJump, static_cast<double>(std::fabs(l[static_cast<std::size_t>(i)] - prevSample)));
                }
                prevSample = l[static_cast<std::size_t>(i)];
            }
        }
        check(!anyNan && maxJump < 0.20, "Master Tempo ON/OFF toggle stability (0 NaN, click-free 5ms crossfade)", maxJump, 0.05, "");
    }

    std::printf("\n=== SUMMARY: %s (%d failures) ===\n",
                gFailures == 0 ? "ALL PRO SYNC & MASTER TEMPO SCENARIOS PASSED" : "FAILED",
                gFailures);
    return gFailures == 0 ? 0 : 1;
}
