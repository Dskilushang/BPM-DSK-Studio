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

    AudioEngine() = default;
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
    float getMasterLevel() const noexcept;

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
    struct DeckChannel {
        juce::AudioTransportSource transport;
        std::unique_ptr<juce::AudioFormatReaderSource> readerSource;
        juce::AudioBuffer<float> buffer;
        juce::SingleThreadedIIRFilter lowFilter[2];
        juce::SingleThreadedIIRFilter midFilter[2];
        juce::SingleThreadedIIRFilter highFilter[2];
        float smoothedChannelGain{0.85F};
        std::atomic<bool> loaded{false};
        std::atomic<float> volume{0.85F};
        std::atomic<float> gainDb{0.0F};
        std::atomic<float> eqLowDb{0.0F};
        std::atomic<float> eqMidDb{0.0F};
        std::atomic<float> eqHighDb{0.0F};
        std::atomic<bool> eqDirty{true};
        std::atomic<bool> filterResetNeeded{false};
        std::atomic<float> level{0.0F};
        std::atomic<double> cuePositionSeconds{0.0};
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
    static bool isAtEndOfTrack(const juce::AudioTransportSource& transport) noexcept;
    static double clampCuePosition(double candidateSeconds, double durationSeconds) noexcept;
    void updateDeckEqIfNeeded(DeckChannel& deck, double sampleRate) noexcept;
    void processDeckChunk(DeckChannel& deck, int numSamples, double sampleRate, float smoothAlpha, float& peakOut) noexcept;
    void mixSamplePadsIntoChunk(int numSamples, double outputSampleRate, float smoothAlpha) noexcept;

    void prepareToPlay(int samplesPerBlockExpected, double sampleRate) override;
    void releaseResources() override;
    void getNextAudioBlock(const juce::AudioSourceChannelInfo& bufferToFill) override;

    std::mutex lifecycleMutex;
    std::unique_ptr<juce::AudioDeviceManager> deviceManager;
    juce::AudioSourcePlayer sourcePlayer;
    juce::AudioFormatManager formatManager;
    juce::TimeSliceThread readAheadThread{"BPM-DSK Deck Read Ahead"};
    DeckChannel deckA;
    DeckChannel deckB;
    std::array<SamplePadChannel, kNumSamplePads> samplePads;
    juce::AudioBuffer<float> sampleMixBuffer;

    std::atomic<double> currentSampleRate{44100.0};
    std::atomic<float> crossfader{0.5F};
    std::atomic<int> crossfaderCurve{static_cast<int>(FadeCurve::ConstantPower)};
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

    std::atomic<float> masterVolume{0.85F};
    std::atomic<float> masterLevel{0.0F};
    std::atomic<bool> juceInitialised{false};
    std::atomic<bool> audioRunning{false};
};

AudioEngine& getAudioEngine();
