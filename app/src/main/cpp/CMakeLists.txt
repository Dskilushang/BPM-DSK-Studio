cmake_minimum_required(VERSION 3.22.1)
project(bpmdsk_engine LANGUAGES C CXX)

include(FetchContent)
set(JUCE_MODULES_ONLY ON CACHE BOOL "" FORCE)
set(JUCE_BUILD_EXTRAS OFF CACHE BOOL "" FORCE)
set(JUCE_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)

FetchContent_Declare(
    JUCE
    URL https://github.com/juce-framework/JUCE/archive/refs/tags/9.0.6.tar.gz
    DOWNLOAD_EXTRACT_TIMESTAMP TRUE
)
FetchContent_MakeAvailable(JUCE)

juce_add_modules(
    "${JUCE_SOURCE_DIR}/modules/juce_core"
    "${JUCE_SOURCE_DIR}/modules/juce_events"
    "${JUCE_SOURCE_DIR}/modules/juce_audio_basics"
    "${JUCE_SOURCE_DIR}/modules/juce_audio_devices"
)

add_library(bpmengine SHARED
    native-lib.cpp
    AudioEngine.cpp
)
target_compile_features(bpmengine PRIVATE cxx_std_17)
target_compile_options(bpmengine PRIVATE -Wall -Wextra -Wpedantic)
target_compile_definitions(bpmengine PRIVATE
    JUCE_GLOBAL_MODULE_SETTINGS_INCLUDED=1
    JUCE_USE_ANDROID_OBOE=1
    JUCE_STANDALONE_APPLICATION=1
)

find_library(android-log log REQUIRED)
find_library(android-lib android REQUIRED)

target_link_libraries(bpmengine PRIVATE
    juce::juce_audio_devices
    juce::juce_audio_basics
    juce::juce_events
    juce::juce_core
    ${android-log}
    ${android-lib}
)
