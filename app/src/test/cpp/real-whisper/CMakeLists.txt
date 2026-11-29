# Runs the real, pinned and patched whisper.cpp on the host to compare the
# app's per-transcription working state (LoadedWhisperModel) with one state
# kept for the model's whole life, which is how the app worked before.
#
#   cmake -S app/src/test/cpp/real-whisper -B build/real-whisper -DCMAKE_BUILD_TYPE=Release
#   cmake --build build/real-whisper
#   build/real-whisper/whisper_continuity_equivalence_test <ggml model> <16 kHz mono wav>

cmake_minimum_required(VERSION 3.22.1)
project(phosphorwhisper_real_whisper_tests C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(WHISPER_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
set(WHISPER_SDL2           OFF CACHE BOOL "" FORCE)
set(WHISPER_CURL           OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE            OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS      OFF CACHE BOOL "" FORCE)

set(APP_CPP_DIR "${CMAKE_CURRENT_LIST_DIR}/../../../main/cpp")
include("${APP_CPP_DIR}/cmake/PhosphorWhisperSource.cmake")
phosphor_declare_whisper()
FetchContent_MakeAvailable(whisper)

add_executable(whisper_continuity_equivalence_test
    whisper_continuity_equivalence_test.cpp
    "${APP_CPP_DIR}/loaded_whisper_model.cpp")
target_include_directories(whisper_continuity_equivalence_test PRIVATE "${APP_CPP_DIR}")
target_compile_options(whisper_continuity_equivalence_test PRIVATE -Wall -Wextra -Werror -fno-exceptions)
target_link_libraries(whisper_continuity_equivalence_test PRIVATE whisper)
