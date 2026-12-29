#pragma once

#include <juce_audio_devices/juce_audio_devices.h>
#include <juce_audio_formats/juce_audio_formats.h>
#include <array>
#include <atomic>
#include <cstddef>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>

class AudioEngine final : private juce::AudioSource {
public:
    static constexpr int kNumSamplePads = 9;
    static constexpr int kNumHotCues = 3;

    enum class FadeCurve : int {
        Linear = 0,
        Smooth = 1,
        SharpCut = 2,
        ConstantPower = 3,
        SCurve = 4
    };

    enum class SampleTriggerMode : int {
        OneShot = 0,
        Hold = 1,
        Loop = 2
    };

    AudioEngine();
    ~AudioEngine() override;

    AudioEngine(const AudioEngine&) = delete;
    AudioEngine& operator=(const AudioEngine&) = delete;

    void initialise();
    std::string loadDeck(int deckIndex, const std::string& filePath);
    std::string playDeck(int deckIndex);
    void pauseDeck(int deckIndex);
    void stopDeck(int deckIndex);
    double cueDeck(int deckIndex);
    std::string cupDeck(int deckIndex);
    double getDeckCueSeconds(int deckIndex) const noexcept;

    // Real Pitch / Speed, Pitch Bend (Nudge), Master Tempo (Key-Lock), Beatgrid & Pro SYNC
    void setDeckPitchEnabled(int deckIndex, bool enabled) noexcept;
    void setDeckPitchPercent(int deckIndex, float percent) noexcept;
    void setDeckPitchBendPercent(int deckIndex, float bendPercent) noexcept;
    void setDeckMasterTempoEnabled(int deckIndex, bool enabled) noexcept;
    void setDeckBpmOverride(int deckIndex, double bpm) noexcept;
    double getDeckDetectedBpm(int deckIndex) const noexcept;
    double getDeckEffectiveBpm(int deckIndex) const noexcept;
    double getDeckEffectiveSpeedRatio(int deckIndex) const noexcept;
    double getDeckFirstBeatSeconds(int deckIndex) const noexcept;
    double getDeckBpmConfidence(int deckIndex) const noexcept;
    double getDeckBeatPhase(int deckIndex) const noexcept;
    double getDeckPhaseErrorBeats(int deckIndex) const noexcept;
    double getDeckPhaseErrorMs(int deckIndex) const noexcept;

    // Master / Slave BPM + Beat Sync controls
    void setMasterDeck(int deckIndex) noexcept;
    int getMasterDeck() const noexcept;
    void setSyncSafetyLimits(float minRatio, float maxRatio) noexcept;
    bool enableDeckSync(int slaveDeckIndex, bool beatAlign, bool allowHalfDouble) noexcept;
    void disableDeckSync(int deckIndex) noexcept;
    bool isDeckSyncLocked(int deckIndex) const noexcept;
    double getDeckSyncMultiplier(int deckIndex) const noexcept;

    // Real Hot Cues (A / B / C)
    double triggerDeckHotCue(int deckIndex, int slot);
    void clearDeckHotCue(int deckIndex, int slot) noexcept;
    double getDeckHotCueSeconds(int deckIndex, int slot) const noexcept;

    // Real Seamless Loop / Reloop
    double setDeckLoopIn(int deckIndex) noexcept;
    double setDeckLoopOut(int deckIndex) noexcept;
    bool toggleDeckLoop(int deckIndex, double autoLoopSeconds) noexcept;
    void clearDeckLoop(int deckIndex) noexcept;
    bool isDeckLoopActive(int deckIndex) const noexcept;
    double getDeckLoopInSeconds(int deckIndex) const noexcept;
    double getDeckLoopOutSeconds(int deckIndex) const noexcept;

    void setCrossfader(float value) noexcept;
    float getCrossfader() const noexcept;
    void setCrossfaderCurve(int curveMode) noexcept;
    int getCrossfaderCurve() const noexcept;

    void startAutoFade(int direction, float durationSeconds, int curveMode) noexcept;
    void cancelAutoFade() noexcept;
    void triggerAutoFade(float targetValue, float durationSeconds) noexcept;
    bool isAutoFadeActive() const noexcept;
    float getAutoFadeProgress() const noexcept;
    float getDeckFadeGain(int deckIndex) const noexcept;

    void setDeckVolume(int deckIndex, float volume) noexcept;
    void setDeckGainDb(int deckIndex, float gainDb) noexcept;
    void setMasterVolume(float volume) noexcept;
    void setDeckEq(int deckIndex, int band, float gainDb) noexcept;

    // Real Master AGC & PFL (MON) Split-Cue Monitoring
    void setMasterAgcEnabled(bool enabled) noexcept;
    bool isMasterAgcEnabled() const noexcept;
    void setDeckPflEnabled(int deckIndex, bool enabled) noexcept;
    void setSamplePflEnabled(bool enabled) noexcept;

    // Real Lock-Free Master Mix WAV Recording
    std::string startRecording(const std::string& filePath);
    void stopRecording();
    bool isRecording() const noexcept;
    double getRecordingDurationSeconds() const noexcept;

    // 9-Pad Independent Sample Player (lock-free, allocation-free audio playback)
    std::string loadSamplePadFromBytes(int padIndex, const void* data, std::size_t sizeBytes);
    void unloadSamplePad(int padIndex);
    std::string triggerSamplePad(int padIndex);
    void releaseSamplePad(int padIndex) noexcept;
    void stopSamplePad(int padIndex) noexcept;
    void stopAllSamplePads() noexcept;
    void setSamplePadVolume(int padIndex, float volume) noexcept;
    void setSamplePadMode(int padIndex, int mode) noexcept;
    bool isSamplePadLoaded(int padIndex) const noexcept;
    bool isSamplePadPlaying(int padIndex) const noexcept;
    int getSamplePadsPlayingMask() const noexcept;
    double getSamplePadDurationSeconds(int padIndex) const noexcept;
    bool isAnySamplePadPlaying() const noexcept;

    float getDeckLevel(int deckIndex) const noexcept;
    float getDeckPreEqPeak(int deckIndex) const noexcept;
    float getDeckPreFaderPeak(int deckIndex) const noexcept;
    float getSampleMixLevel() const noexcept;
    float getMasterPreLimiterPeak() const noexcept;
    float getMasterLevel() const noexcept;
    float getMasterLimiterGainReductionDb() const noexcept;
    float getDeckGainDb(int deckIndex) const noexcept;
    float getDeckEqDb(int deckIndex, int band) const noexcept;
    std::int64_t getDspNonFiniteCount() const noexcept;
    std::int64_t getDspClipCount() const noexcept;

    bool isDeckLoaded(int deckIndex) const noexcept;
    double getDeckPositionSeconds(int deckIndex) const noexcept;
    double getDeckDurationSeconds(int deckIndex) const noexcept;
    void seekDeck(int deckIndex, double positionSeconds);
    bool isDeckPlaying(int deckIndex) const noexcept;
    bool isAudioRunning() const noexcept;
    void shutdown();

    static void evaluateFadeCurve(int curveMode, float x, float& outGainA, float& outGainB) noexcept;
    static float softClipMasterSample(float x) noexcept;

private:
    /**
     * 64-bit Transposed Direct Form II Biquad filter (lock-free, zero allocation).
     * Eliminates 32-bit float low-frequency quantization noise/hum and guarantees
     * bit-exact unity pass-through when bypassed at 0 dB.
     */
    struct Biquad64 {
        double b0{1.0};
        double b1{0.0};
        double b2{0.0};
        double a1{0.0};
        double a2{0.0};
        double z1{0.0};
        double z2{0.0};
        bool bypass{true};

        void reset() noexcept {
            z1 = 0.0;
            z2 = 0.0;
        }

        void setUnity() noexcept {
            b0 = 1.0;
            b1 = 0.0;
            b2 = 0.0;
            a1 = 0.0;
            a2 = 0.0;
            z1 = 0.0;
            z2 = 0.0;
            bypass = true;
        }

        void flushDenormals() noexcept {
            if (z1 > -1e-18 && z1 < 1e-18) z1 = 0.0;
            if (z2 > -1e-18 && z2 < 1e-18) z2 = 0.0;
        }

        double process(double x) noexcept {
            if (bypass) {
                return x;
            }
            const double y = b0 * x + z1;
            z1 = b1 * x - a1 * y + z2;
            z2 = b2 * x - a2 * y;
            return y;
        }
    };

    /**
     * Transparent stereo-linked true lookahead brickwall peak limiter (zero allocation).
     * - 2.5 ms lookahead circular buffer (up to 256 samples, covering 8..96 kHz)
     * - O(1) monotonic deque sliding peak detector over the lookahead window
     * - 30 ms hold (>= half-period of 20 Hz sub-bass) -> zero 2*f bass envelope ripple
     * - Exact L-sample linear lookahead gain ramp with drift-free double accumulator
     * - 100% unity gain (1.0) whenever signal peaks <= threshold (0.94)
     */
    struct StereoPeakLimiter {
        static constexpr int kMaxLookahead = 256;

        std::array<float, kMaxLookahead> delayL{};
        std::array<float, kMaxLookahead> delayR{};
        std::array<float, kMaxLookahead> gainBuf{};
        std::array<std::uint64_t, kMaxLookahead> dequeIdx{};
        std::array<float, kMaxLookahead> dequeVal{};
        int dequeHead{0};
        int dequeTail{0};
        int dequeCount{0};
        int delayPos{0};
        int gainPos{0};
        int lookaheadSamples{120};
        std::uint64_t sampleCounter{0};
        double gainSum{120.0};
        float envelope{0.0F};
        int holdSamplesRemaining{0};
        int holdSamples{1440};
        float releaseCoeff{0.00013F};
        float threshold{0.94F};
        float ceiling{0.985F};

        void prepare(double sampleRate, float thresh, float ceil, double lookaheadMs, double holdMs, double releaseMs) noexcept;
        void reset() noexcept;
        float processSample(float& l, float& r, std::atomic<std::int64_t>& clipCounter) noexcept;
    };

    /**
     * Zero-allocation WSOLA-lite Correlation-Aligned Cubic Hermite Stereo Pitch Shifter
     * for Master Tempo (Key-Lock) across extended DJ sync ratios (0.5x .. 2.0x).
     */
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

        void reset() noexcept;
        void process(float* left, float* right, int numSamples, double pitchFactor, bool enabled, double sampleRate) noexcept;
    private:
        float readCubic(const std::array<float, kRingSize>& ring, double delay) const noexcept;
        double findBestCorrelationOffset(double baseDelay, double refDelay) const noexcept;
    };

    struct BeatGridAnalysis {
        double bpm{0.0};
        double firstBeatSeconds{0.0};
        double confidence{0.0};
    };

    /**
     * RMS-following Auto Gain Control (AGC) for the Master bus (zero allocation).
     */
    struct MasterAgc {
        float rmsSq{0.0F};
        float currentGain{1.0F};
        float rmsCoeff{0.0001F};
        float attackCoeff{0.0001F};
        float releaseCoeff{0.00002F};

        void prepare(double sampleRate) noexcept;
        void reset() noexcept;
        float processSample(float& l, float& r, bool enabled) noexcept;
    };

    struct DeckChannel {
        juce::AudioTransportSource transport;
        std::unique_ptr<juce::ResamplingAudioSource> resampler;
        std::unique_ptr<juce::AudioFormatReaderSource> readerSource;
        juce::AudioBuffer<float> buffer;
        juce::AudioBuffer<float> preFaderBuffer;

        // Real-time Master Tempo key-lock shifter
        StereoPitchShifter pitchShifter;

        // 64-bit DSP chain: 4th-order 30 Hz Subsonic HPF -> 110 Hz Low Shelf -> 1 kHz Mid Peak -> 5 kHz High Shelf
        // Runs with full 32-bit/64-bit floating-point channel headroom (no pre-fader 0.94 ceiling crushing mids/highs).
        Biquad64 subsonicHpf1[2];
        Biquad64 subsonicHpf2[2];
        Biquad64 lowFilter[2];
        Biquad64 midFilter[2];
        Biquad64 highFilter[2];

        // Audio-thread-only smoothed parameters (no zipper noise, no clicks)
        float smoothedInputGain{1.0F};
        float smoothedVolume{0.85F};
        float smoothedLowDb{0.0F};
        float smoothedMidDb{0.0F};
        float smoothedHighDb{0.0F};
        float loopDeclickGain{1.0F};
        double preparedSampleRate{0.0};

        std::atomic<bool> loaded{false};
        std::atomic<float> volume{0.85F};
        std::atomic<float> gainDb{0.0F};
        std::atomic<float> eqLowDb{0.0F};
        std::atomic<float> eqMidDb{0.0F};
        std::atomic<float> eqHighDb{0.0F};
        std::atomic<bool> eqDirty{true};
        std::atomic<bool> filterResetNeeded{false};
        std::atomic<float> level{0.0F};
        std::atomic<float> preEqPeak{0.0F};
        std::atomic<float> preFaderPeak{0.0F};
        std::atomic<double> cuePositionSeconds{0.0};

        // Pitch / Bend / Master Tempo / Beatgrid / Pro SYNC
        std::atomic<bool> pitchEnabled{false};
        std::atomic<float> pitchPercent{0.0F};
        std::atomic<float> pitchBendPercent{0.0F};
        std::atomic<bool> masterTempoEnabled{false};
        std::atomic<double> detectedBpm{0.0};
        std::atomic<double> activeBpm{0.0};
        std::atomic<double> firstBeatSeconds{0.0};
        std::atomic<double> bpmConfidence{0.0};
        std::atomic<bool> syncLocked{false};
        std::atomic<double> syncMultiplier{1.0};
        std::atomic<double> effectiveSpeedRatio{1.0};
        std::atomic<double> beatPhase{0.0};
        std::atomic<double> phaseErrorBeats{0.0};
        std::atomic<double> phaseErrorMs{0.0};
        double smoothedPllCorrection{0.0};

        // Hot Cues A/B/C (-1.0 = unset)
        std::array<std::atomic<double>, kNumHotCues> hotCuesSeconds;

        // Seamless Loop / Reloop
        std::atomic<double> loopInSeconds{0.0};
        std::atomic<double> loopOutSeconds{0.0};
        std::atomic<bool> loopActive{false};

        // Pre-Fader Listen (MON)
        std::atomic<bool> pflEnabled{false};

        DeckChannel();
    };

    struct SampleBufferSlot {
        juce::AudioBuffer<float> buffer;
        int numSamples{0};
        double sampleRate{44100.0};
    };

    struct SamplePadChannel {
        SampleBufferSlot slots[2];
        std::atomic<int> activeSlot{-1};
        std::atomic<int> audioReadingSlot{-1};
        std::atomic<float> volume{0.85F};
        std::atomic<int> triggerMode{static_cast<int>(SampleTriggerMode::OneShot)};
        std::atomic<int> pendingCommand{0}; // 1 = Trigger, 2 = Stop
        std::atomic<std::uint64_t> commandSeq{0};
        std::atomic<bool> playingState{false};
        std::atomic<double> durationSeconds{0.0};

        // Audio-thread-only state (zero locks, zero allocations)
        std::uint64_t appliedCommandSeq{0};
        bool playing{false};
        bool fadingOut{false};
        double readPosition{0.0};
        float envelopeGain{0.0F};
        float smoothedVolume{0.85F};
        int playingSlot{-1};
    };

    void ensureAudioOutput();
    DeckChannel& deckFor(int deckIndex) noexcept;
    const DeckChannel& deckFor(int deckIndex) const noexcept;
    static bool isValidPadIndex(int padIndex) noexcept;
    static bool isValidHotCueSlot(int slot) noexcept;
    static bool isAtEndOfTrack(const juce::AudioTransportSource& transport) noexcept;
    static double clampCuePosition(double candidateSeconds, double durationSeconds) noexcept;
    static BeatGridAnalysis analyzeBeatGridFromReader(juce::AudioFormatReader& reader);
    static double computeSyncMultiplier(double slaveBpm, double masterEffBpm, bool allowHalfDouble) noexcept;
    static double wrapPhaseHalf(double diff) noexcept;
    static double computeDeckPhaseAt(const DeckChannel& deck, double posSeconds) noexcept;
    void alignSlavePhaseNow(int slaveDeckIndex, int masterDeckIndex, double multiplier) noexcept;
    double computeDeckBaseSpeedRatio(const DeckChannel& deck) const noexcept;
    static void configureHighPass64(Biquad64& filter, double sampleRate, double cutoffHz, double q) noexcept;
    static void configureLowShelf64(Biquad64& filter, double sampleRate, double cutoffHz, double q, double gainDb) noexcept;
    static void configurePeak64(Biquad64& filter, double sampleRate, double centerHz, double q, double gainDb) noexcept;
    static void configureHighShelf64(Biquad64& filter, double sampleRate, double cutoffHz, double q, double gainDb) noexcept;
    void updateDeckFilters(DeckChannel& deck, double sampleRate, bool forceUpdate) noexcept;
    void processDeckChunk(
        int deckIndex,
        DeckChannel& deck,
        int numSamples,
        double sampleRate,
        float smoothAlpha,
        float& postFaderPeakOut,
        float& preEqPeakOut,
        float& postEqPeakOut
    ) noexcept;
    void mixSamplePadsIntoChunk(int numSamples, double outputSampleRate, float smoothAlpha, float& samplePeakOut) noexcept;

    void prepareToPlay(int samplesPerBlockExpected, double sampleRate) override;
    void releaseResources() override;
    void getNextAudioBlock(const juce::AudioSourceChannelInfo& bufferToFill) override;

    std::mutex lifecycleMutex;
    std::unique_ptr<juce::AudioDeviceManager> deviceManager;
    juce::AudioSourcePlayer sourcePlayer;
    juce::AudioFormatManager formatManager;
    juce::TimeSliceThread readAheadThread{"BPM-DSK Deck Read Ahead"};
    juce::TimeSliceThread recorderThread{"BPM-DSK Mix Recorder"};
    DeckChannel deckA;
    DeckChannel deckB;
    std::array<SamplePadChannel, kNumSamplePads> samplePads;
    juce::AudioBuffer<float> sampleMixBuffer;
    juce::AudioBuffer<float> recordScratchBuffer;
    MasterAgc masterAgc;
    StereoPeakLimiter masterLimiter;

    // Master WAV recorder state
    std::unique_ptr<juce::AudioFormatWriter::ThreadedWriter> threadedWriter;
    std::atomic<juce::AudioFormatWriter::ThreadedWriter*> activeWriter{nullptr};
    std::atomic<bool> recordingActive{false};
    std::atomic<std::int64_t> recordedSamples{0};

    std::atomic<double> currentSampleRate{44100.0};
    std::atomic<float> crossfader{0.5F};
    std::atomic<int> crossfaderCurve{static_cast<int>(FadeCurve::ConstantPower)};
    std::atomic<std::uint64_t> manualCrossfaderSeq{0};
    std::atomic<bool> autoFadeActive{false};
    std::atomic<float> autoFadeStartX{0.5F};
    std::atomic<float> autoFadeTargetX{1.0F};
    std::atomic<float> autoFadeDurationSeconds{8.0F};
    std::atomic<float> autoFadeProgress{0.0F};
    std::atomic<std::uint64_t> autoFadeStartSeq{0};
    std::atomic<float> lastFadeGainA{0.70710678F};
    std::atomic<float> lastFadeGainB{0.70710678F};

    // Audio-thread-only smoothed state (no locks, no allocations)
    std::uint64_t appliedAutoFadeSeq{0};
    double audioFadeElapsedSamples{0.0};
    double audioFadeTotalSamples{1.0};
    float audioFadeStartX{0.5F};
    float audioFadeTargetX{1.0F};
    float smoothedFadeGainA{0.70710678F};
    float smoothedFadeGainB{0.70710678F};
    float smoothedMasterGain{0.85F};
    float gainSmoothingAlpha{0.003F};

    std::atomic<int> masterDeckIndex{-1};
    std::atomic<float> syncMinRatio{0.50F};
    std::atomic<float> syncMaxRatio{1.50F};
    std::atomic<bool> syncAllowHalfDouble{true};

    std::atomic<float> masterVolume{0.85F};
    std::atomic<bool> masterAgcEnabled{false};
    std::atomic<bool> samplePflEnabled{false};
    std::atomic<float> masterPreLimiterPeak{0.0F};
    std::atomic<float> masterLevel{0.0F};
    std::atomic<float> sampleMixLevel{0.0F};
    std::atomic<float> masterLimiterGainReductionDb{0.0F};
    std::atomic<std::int64_t> dspNonFiniteCount{0};
    std::atomic<std::int64_t> dspClipCount{0};
    std::atomic<bool> juceInitialised{false};
    std::atomic<bool> audioRunning{false};
};

AudioEngine& getAudioEngine();
