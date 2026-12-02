cmake_minimum_required(VERSION 3.22.1)
project(phosphorwhisper)

# Pulls whisper.cpp from upstream at build time via FetchContent and links
# it into the app's JNI .so.

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# whisper.cpp/ggml are unusably slow without compiler optimization: an -O0
# build turns a few-second transcription into *minutes* on real hardware.
# The catch is that Android Gradle compiles native code for the *debug*
# APK with CMAKE_BUILD_TYPE=Debug (i.e. -O0), and the `-O3` cppFlags in
# build.gradle only reach our own JNI wrapper — NOT the ggml/whisper
# static libraries pulled in below via FetchContent. So on a debug build
# every transcription ran on unoptimized matmul kernels.
#
# Force release-grade optimization for ALL native code in this project
# (must come before FetchContent_MakeAvailable so the fetched whisper/ggml
# targets inherit it). NDEBUG also drops ggml's asserts, matching release.
add_compile_options(-O3 -DNDEBUG)

include(FetchContent)

# Trim whisper.cpp's optional features to the bare minimum needed on
# Android: no examples, no test/server binaries, no desktop GPU backends.
set(WHISPER_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
set(WHISPER_SDL2           OFF CACHE BOOL "" FORCE)
set(WHISPER_CURL           OFF CACHE BOOL "" FORCE)

set(GGML_OPENBLAS OFF CACHE BOOL "" FORCE)
set(GGML_CUDA     OFF CACHE BOOL "" FORCE)
set(GGML_METAL    OFF CACHE BOOL "" FORCE)
set(GGML_VULKAN   OFF CACHE BOOL "" FORCE)
set(GGML_HIP      OFF CACHE BOOL "" FORCE)
set(GGML_SYCL     OFF CACHE BOOL "" FORCE)
# Native CPU detection (-mcpu=native) trips up cross-compilation, so it
# stays off. But with GGML_NATIVE off and no explicit arch, ggml builds
# against the NDK's bare armv8-a baseline — which lacks the dotprod and
# fp16 extensions. The whisper models we download are quantized, and
# ggml's fast quantized matmul kernels (SDOT/UDOT, fp16 arithmetic) are
# only compiled when those extensions are enabled. Without them every
# transcription falls back to the slow generic NEON path (multiple times
# slower), which is why on-device Whisper crawled.
#
# armv8.2-a + dotprod + fp16 is supported by essentially every 64-bit
# Android phone shipped from ~2018 onward (Cortex-A55/A75 and later). We
# stop short of i8mm (armv8.6) so we don't risk SIGILL on the older
# devices that still meet the dotprod/fp16 bar.
set(GGML_NATIVE   OFF CACHE BOOL "" FORCE)
set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)

# Build whisper as static libs and bundle into our single .so so the APK
# only ships libphosphorwhisper.so.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

# whisper.cpp v1.7.4, pinned to its exact commit and patched with the
# repository's whisper-patches (see cmake/PhosphorWhisperSource.cmake).
include(cmake/PhosphorWhisperSource.cmake)
phosphor_declare_whisper()
FetchContent_MakeAvailable(whisper)

# libfvad: the standalone WebRTC voice-activity detector. Tiny, C-only, no
# external deps — provides the "webrtc" VAD option for hands-free Whisper.
# It exposes a `fvad` static library target with its include dir as PUBLIC.
FetchContent_Declare(
    fvad
    GIT_REPOSITORY https://github.com/dpirch/libfvad.git
    GIT_TAG        master
)
FetchContent_MakeAvailable(fvad)

add_library(phosphorwhisper SHARED
    phosphor_whisper_jni.cpp
    loaded_whisper_model.cpp
    webrtc_vad_jni.cpp)

target_include_directories(phosphorwhisper PRIVATE
    ${whisper_SOURCE_DIR}/include
    ${whisper_SOURCE_DIR}/ggml/include
    ${fvad_SOURCE_DIR}/include)

find_library(log-lib log)

target_link_libraries(phosphorwhisper
    whisper
    fvad
    ${log-lib})
