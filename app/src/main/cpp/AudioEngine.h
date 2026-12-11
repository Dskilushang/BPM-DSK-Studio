#pragma once

#include <juce_audio_devices/juce_audio_devices.h>
#include <juce_audio_formats/juce_audio_formats.h>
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
    void triggerAutoFade(float targetValue, float durationSeconds) noexcept;
    bool isAutoFadeActive() const noexcept;

    void setDeckVolume(int deckIndex, float volume) noexcept;
    void setDeckGainDb(int deckIndex, float gainDb) noexcept;
    void setMasterVolume(float volume) noexcept;
    void setDeckEq(int deckIndex, int band, float gainDb) noexcept;

    float getDeckLevel(int deckIndex) const noexcept;
    float getMasterLevel() const noexcept;

    bool isDeckLoaded(int deckIndex) const noexcept;
    double getDeckPositionSeconds(int deckIndex) const noexcept;
    double getDeckDurationSeconds(int deckIndex) const noexcept;
    void seekDeck(int deckIndex, double positionSeconds);
    bool isDeckPlaying(int deckIndex) const noexcept;
    bool isAudioRunning() const noexcept;
    void shutdown();

private:
    struct DeckChannel {
        juce::AudioTransportSource transport;
        std::unique_ptr<juce::AudioFormatReaderSource> readerSource;
        juce::AudioBuffer<float> buffer;
        juce::SingleThreadedIIRFilter lowFilter[2];
        juce::SingleThreadedIIRFilter midFilter[2];
        juce::SingleThreadedIIRFilter highFilter[2];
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

    void ensureAudioOutput();
    DeckChannel& deckFor(int deckIndex) noexcept;
    const DeckChannel& deckFor(int deckIndex) const noexcept;
    static bool isAtEndOfTrack(const juce::AudioTransportSource& transport) noexcept;
    static double clampCuePosition(double candidateSeconds, double durationSeconds) noexcept;
    void updateDeckEqIfNeeded(DeckChannel& deck, double sampleRate) noexcept;
    void processDeckChunk(DeckChannel& deck, int numSamples, double sampleRate, float& peakOut) noexcept;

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

    std::atomic<double> currentSampleRate{44100.0};
    std::atomic<float> crossfader{0.5F};
    std::atomic<bool> autoFadeActive{false};
    std::atomic<float> autoFadeTarget{0.5F};
    std::atomic<float> autoFadeRatePerSecond{0.3333F};
    std::atomic<float> masterVolume{0.85F};
    std::atomic<float> masterLevel{0.0F};
    std::atomic<bool> juceInitialised{false};
    std::atomic<bool> audioRunning{false};
};

AudioEngine& getAudioEngine();
