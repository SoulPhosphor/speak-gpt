# Host-side tests for the app's native Whisper ownership code. Builds the
# production loaded_whisper_model.cpp against a fake whisper backend, with the
# headers of the same pinned, patched whisper.cpp the app builds.
#
#   cmake -S app/src/test/cpp -B build/native-tests
#   cmake --build build/native-tests
#   ctest --test-dir build/native-tests --output-on-failure --no-tests=error

cmake_minimum_required(VERSION 3.22.1)
project(phosphorwhisper_native_tests CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(APP_CPP_DIR "${CMAKE_CURRENT_LIST_DIR}/../../main/cpp")
include("${APP_CPP_DIR}/cmake/PhosphorWhisperSource.cmake")
phosphor_declare_whisper(SOURCE_ONLY)
FetchContent_MakeAvailable(whisper)

add_executable(loaded_whisper_model_test
    loaded_whisper_model_test.cpp
    "${APP_CPP_DIR}/loaded_whisper_model.cpp")
target_include_directories(loaded_whisper_model_test PRIVATE
    "${APP_CPP_DIR}"
    "${whisper_SOURCE_DIR}/include"
    "${whisper_SOURCE_DIR}/ggml/include")
# The app compiles its JNI code without exceptions; so does this test.
target_compile_options(loaded_whisper_model_test PRIVATE
    -Wall -Wextra -Werror -fno-exceptions -fsanitize=address,undefined -fno-omit-frame-pointer)
target_link_options(loaded_whisper_model_test PRIVATE -fsanitize=address,undefined)

enable_testing()
add_test(NAME loaded_whisper_model_test COMMAND loaded_whisper_model_test)
