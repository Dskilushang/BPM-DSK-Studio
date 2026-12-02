cmake_minimum_required(VERSION 3.22.1)
project(bpmdsk_engine LANGUAGES CXX)

add_library(bpmengine SHARED native-lib.cpp)
target_compile_features(bpmengine PRIVATE cxx_std_17)
target_compile_options(bpmengine PRIVATE -Wall -Wextra -Wpedantic)

find_library(android-log log REQUIRED)
target_link_libraries(bpmengine PRIVATE ${android-log})
