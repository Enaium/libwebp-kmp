# Copyright (c) 2026 Enaium
#
# Permission is hereby granted, free of charge, to any person obtaining a copy
# of this software and associated documentation files (the "Software"), to deal
# in the Software without restriction, including without limitation the rights
# to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
# copies of the Software, and to permit persons to whom the Software is
# furnished to do so, subject to the following conditions:
#
# The above copyright notice and this permission notice shall be included in all
# copies or substantial portions of the Software.
#
# THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
# IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
# FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
# AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
# LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
# OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
# SOFTWARE.

# Builds libwebp (webp + sharpyuv + webpdemux + libwebpmux) plus the Kotlin
# bridge, merged into a single static archive at
# WEBP_KMP_OUTPUT_DIR/libwebp_kmp.a. That archive is embedded into the
# cinterop klib for native targets, linked into the JNI shared library, and
# linked into the standalone wasm module.
cmake_minimum_required(VERSION 3.21)
project(libwebp-kmp C)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)

if(NOT DEFINED LIBWEBP_SOURCE_DIR)
    get_filename_component(LIBWEBP_SOURCE_DIR
        "${CMAKE_CURRENT_SOURCE_DIR}/../libwebp" ABSOLUTE)
endif()
if(NOT DEFINED WEBP_KMP_BRIDGE_DIR)
    get_filename_component(WEBP_KMP_BRIDGE_DIR
        "${CMAKE_CURRENT_SOURCE_DIR}/../bridge" ABSOLUTE)
endif()
if(NOT DEFINED WEBP_KMP_OUTPUT_DIR)
    set(WEBP_KMP_OUTPUT_DIR "${CMAKE_CURRENT_BINARY_DIR}/out")
endif()
if(NOT DEFINED WEBP_KMP_USE_THREAD)
    set(WEBP_KMP_USE_THREAD ON)
endif()

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

set(WEBP_BUILD_ANIM_UTILS OFF CACHE BOOL "" FORCE)
set(WEBP_BUILD_CWEBP OFF CACHE BOOL "" FORCE)
set(WEBP_BUILD_DWEBP OFF CACHE BOOL "" FORCE)
set(WEBP_BUILD_GIF2WEBP OFF CACHE BOOL "" FORCE)
set(WEBP_BUILD_IMG2WEBP OFF CACHE BOOL "" FORCE)
set(WEBP_BUILD_VWEBP OFF CACHE BOOL "" FORCE)
set(WEBP_BUILD_WEBPINFO OFF CACHE BOOL "" FORCE)
set(WEBP_BUILD_WEBPMUX OFF CACHE BOOL "" FORCE)
set(WEBP_BUILD_EXTRAS OFF CACHE BOOL "" FORCE)
set(WEBP_BUILD_WEBP_JS OFF CACHE BOOL "" FORCE)
set(WEBP_BUILD_FUZZTEST OFF CACHE BOOL "" FORCE)
set(WEBP_BUILD_LIBWEBPMUX ON CACHE BOOL "" FORCE)
set(WEBP_USE_THREAD ${WEBP_KMP_USE_THREAD} CACHE BOOL "" FORCE)
if(DEFINED WEBP_KMP_ENABLE_SIMD)
    set(WEBP_ENABLE_SIMD ${WEBP_KMP_ENABLE_SIMD} CACHE BOOL "" FORCE)
endif()

add_subdirectory(${LIBWEBP_SOURCE_DIR} libwebp_build)

add_library(webp_kmp_bridge OBJECT
    ${WEBP_KMP_BRIDGE_DIR}/webp_kmp_bridge.c)
target_include_directories(webp_kmp_bridge PRIVATE
    ${LIBWEBP_SOURCE_DIR}/src
    ${WEBP_KMP_BRIDGE_DIR}
)

# Merge the static libraries and the bridge object into one archive so
# cinterop's -staticLibrary embeds a single self-contained library.
add_custom_command(
    OUTPUT ${WEBP_KMP_OUTPUT_DIR}/libwebp_kmp.a
    COMMAND ${CMAKE_COMMAND}
        -DAR=${CMAKE_AR}
        -DOUTPUT=${WEBP_KMP_OUTPUT_DIR}/libwebp_kmp.a
        -DWORK_DIR=${CMAKE_CURRENT_BINARY_DIR}/archive-merge
        "-DARCHIVES=$<TARGET_FILE:libwebpmux>;$<TARGET_FILE:webpdemux>;$<TARGET_FILE:webp>;$<TARGET_FILE:sharpyuv>"
        "-DOBJECTS=$<TARGET_OBJECTS:webp_kmp_bridge>"
        -P ${CMAKE_CURRENT_SOURCE_DIR}/merge_archives.cmake
    DEPENDS
        libwebpmux
        webpdemux
        webp
        sharpyuv
        webp_kmp_bridge
        ${CMAKE_CURRENT_SOURCE_DIR}/merge_archives.cmake
    COMMENT "Merging libwebp and bridge into libwebp_kmp.a"
    VERBATIM
)
add_custom_target(webp_kmp_archive ALL
    DEPENDS ${WEBP_KMP_OUTPUT_DIR}/libwebp_kmp.a)
