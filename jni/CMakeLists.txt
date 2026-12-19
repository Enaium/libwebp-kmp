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

# Builds the libwebp_jni shared library for the JVM / Android-JVM targets.
# libwebp and the flat bridge (bridge/webp_kmp_bridge.c) are compiled
# statically into the shared library, so the resulting artifact is
# self-contained (only libc/libm are referenced at runtime).
cmake_minimum_required(VERSION 3.16)

project(libwebp-kmp-jni C)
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
set(WEBP_USE_THREAD ON CACHE BOOL "" FORCE)

add_subdirectory(${LIBWEBP_SOURCE_DIR} libwebp_build)

add_library(webp_jni SHARED
    webp_jni.c
    ${WEBP_KMP_BRIDGE_DIR}/webp_kmp_bridge.c
)
set_target_properties(webp_jni PROPERTIES OUTPUT_NAME webp_jni)
target_include_directories(webp_jni PRIVATE
    ${LIBWEBP_SOURCE_DIR}/src
    ${WEBP_KMP_BRIDGE_DIR}
)

if(ANDROID_JNI)
    # Android NDK: the sysroot ships a self-contained jni.h on the default
    # include path; the host JDK's headers are wrong for cross-compilation.
elseif(JNI_INCLUDE_DIR)
    target_include_directories(webp_jni PRIVATE ${JNI_INCLUDE_DIR})
else()
    find_package(JNI REQUIRED)
    target_include_directories(webp_jni PRIVATE ${JNI_INCLUDE_DIRS})
endif()
if(JNI_INCLUDE_DIR_PLATFORM)
    target_include_directories(webp_jni PRIVATE ${JNI_INCLUDE_DIR_PLATFORM})
endif()

# libwebp's static targets propagate threads/system libraries they need.
target_link_libraries(webp_jni PRIVATE libwebpmux webpdemux webp sharpyuv)

if(WIN32)
    set_target_properties(webp_jni PROPERTIES PREFIX "")
endif()
