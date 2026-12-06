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
    void setCrossfader(float value) noexcept;
    bool isDeckLoaded(int deckIndex) const noexcept;
    double getDeckPositionSeconds(int deckIndex) const noexcept;
    double getDeckDurationSeconds(int deckIndex) const noexcept;
    void seekDeck(int deckIndex, double positionSeconds);
    bool isDeckPlaying(int deckIndex) const noexcept;
    bool isAudioRunning() const noexcept;
    void shutdown();

private:
    void ensureAudioOutput();
    juce::AudioTransportSource& transportFor(int deckIndex);
    const juce::AudioTransportSource& transportFor(int deckIndex) const;

    void prepareToPlay(int samplesPerBlockExpected, double sampleRate) override;
    void releaseResources() override;
    void getNextAudioBlock(const juce::AudioSourceChannelInfo& bufferToFill) override;

    std::mutex lifecycleMutex;
    std::unique_ptr<juce::AudioDeviceManager> deviceManager;
    juce::AudioSourcePlayer sourcePlayer;
    juce::AudioFormatManager formatManager;
    juce::TimeSliceThread readAheadThread{"BPM-DSK Deck Read Ahead"};
    juce::AudioTransportSource deckA;
    juce::AudioTransportSource deckB;
    juce::AudioBuffer<float> deckABuffer;
    juce::AudioBuffer<float> deckBBuffer;
    std::atomic<float> crossfader{0.5F};
    std::atomic<bool> deckALoaded{false};
    std::atomic<bool> deckBLoaded{false};
    std::atomic<bool> juceInitialised{false};
    std::atomic<bool> audioRunning{false};
    std::atomic<int> testToneSamplesRemaining{0};
    double testTonePhase = 0.0;
    double activeSampleRate = 44100.0;
};

AudioEngine& getAudioEngine();
