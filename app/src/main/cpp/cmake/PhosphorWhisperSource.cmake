# The one declaration of the whisper.cpp source the app builds: an exact
# commit (v1.7.4) plus the patches in ../whisper-patches. Used by the app's
# native build and by the host-side native tests, so both see the same
# patched source.

include(FetchContent)

set(_PHOSPHOR_WHISPER_CMAKE_DIR "${CMAKE_CURRENT_LIST_DIR}")
set(PHOSPHOR_WHISPER_COMMIT 8a9ad7844d6e2a10cddf4b92de4089d7ac2b14a9)
set(PHOSPHOR_WHISPER_PATCH_DIR "${CMAKE_CURRENT_LIST_DIR}/../whisper-patches")
get_filename_component(PHOSPHOR_WHISPER_PATCH_DIR "${PHOSPHOR_WHISPER_PATCH_DIR}" ABSOLUTE)

# The patch step's command includes a hash of the patches, so changing a
# patch re-runs it on an existing build directory.
file(GLOB _phosphor_whisper_patches "${PHOSPHOR_WHISPER_PATCH_DIR}/*.patch")
list(SORT _phosphor_whisper_patches)
set(_phosphor_whisper_patch_text "")
foreach(_patch IN LISTS _phosphor_whisper_patches)
    file(READ "${_patch}" _content)
    string(APPEND _phosphor_whisper_patch_text "${_content}")
endforeach()
string(SHA256 PHOSPHOR_WHISPER_PATCH_HASH "${_phosphor_whisper_patch_text}")

# SOURCE_ONLY: fetch and patch without adding whisper.cpp's build (the
# host tests only need its headers).
macro(phosphor_declare_whisper)
    cmake_parse_arguments(_pdw "SOURCE_ONLY" "" "" ${ARGN})
    if(_pdw_SOURCE_ONLY)
        set(_pdw_subdir SOURCE_SUBDIR phosphor-no-build)
    else()
        set(_pdw_subdir)
    endif()
    FetchContent_Declare(
        whisper
        GIT_REPOSITORY https://github.com/ggerganov/whisper.cpp.git
        GIT_TAG        ${PHOSPHOR_WHISPER_COMMIT}
        PATCH_COMMAND  ${CMAKE_COMMAND}
                       -DEXPECTED_COMMIT=${PHOSPHOR_WHISPER_COMMIT}
                       -DPATCH_DIR=${PHOSPHOR_WHISPER_PATCH_DIR}
                       -DPATCH_HASH=${PHOSPHOR_WHISPER_PATCH_HASH}
                       -P ${_PHOSPHOR_WHISPER_CMAKE_DIR}/ApplyWhisperPatch.cmake
        ${_pdw_subdir}
    )
endmacro()
