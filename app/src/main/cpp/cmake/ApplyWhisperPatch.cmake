# Applies the repository's whisper.cpp patches to a fresh checkout of the
# pinned commit. Run by FetchContent's patch step (working directory: the
# whisper.cpp source) as:
#   cmake -DEXPECTED_COMMIT=<sha> -DPATCH_DIR=<dir> -P ApplyWhisperPatch.cmake
#
# The patches are written against exactly one commit. The build stops with a
# clear error if the checkout is a different commit or a patch does not apply
# cleanly, instead of building an unpatched or half-patched whisper.cpp.

find_package(Git REQUIRED)

foreach(var EXPECTED_COMMIT PATCH_DIR)
    if(NOT DEFINED ${var})
        message(FATAL_ERROR "ApplyWhisperPatch.cmake: ${var} was not given")
    endif()
endforeach()

execute_process(
    COMMAND "${GIT_EXECUTABLE}" rev-parse HEAD
    OUTPUT_VARIABLE actual_commit
    OUTPUT_STRIP_TRAILING_WHITESPACE
    RESULT_VARIABLE rc)
if(NOT rc EQUAL 0 OR NOT actual_commit STREQUAL EXPECTED_COMMIT)
    message(FATAL_ERROR
        "whisper.cpp checkout is at '${actual_commit}', but the patches in "
        "${PATCH_DIR} are written for ${EXPECTED_COMMIT}. Update the pin and "
        "the patches together.")
endif()

# Start from the pristine commit, so a patch changed since the last build is
# applied to the original source rather than on top of its older version.
execute_process(
    COMMAND "${GIT_EXECUTABLE}" checkout --quiet --force "${EXPECTED_COMMIT}" -- .
    RESULT_VARIABLE rc)
if(NOT rc EQUAL 0)
    message(FATAL_ERROR "Could not restore the whisper.cpp source to ${EXPECTED_COMMIT}")
endif()

file(GLOB patches "${PATCH_DIR}/*.patch")
list(SORT patches)
if(NOT patches)
    message(FATAL_ERROR "No whisper.cpp patches found in ${PATCH_DIR}")
endif()

foreach(patch IN LISTS patches)
    execute_process(
        COMMAND "${GIT_EXECUTABLE}" apply --check --whitespace=nowarn "${patch}"
        ERROR_VARIABLE check_error
        RESULT_VARIABLE rc)
    if(NOT rc EQUAL 0)
        message(FATAL_ERROR
            "whisper.cpp patch ${patch} does not apply to ${EXPECTED_COMMIT}; "
            "the expected source no longer matches.\n${check_error}")
    endif()
    execute_process(
        COMMAND "${GIT_EXECUTABLE}" apply --whitespace=nowarn "${patch}"
        ERROR_VARIABLE apply_error
        RESULT_VARIABLE rc)
    if(NOT rc EQUAL 0)
        message(FATAL_ERROR "Applying whisper.cpp patch ${patch} failed:\n${apply_error}")
    endif()
    message(STATUS "Applied whisper.cpp patch ${patch}")
endforeach()
