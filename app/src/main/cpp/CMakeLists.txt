cmake_minimum_required(VERSION 3.22.1)

project("arbiter-spatial-engine")

find_package(oboe REQUIRED CONFIG)

add_library(
        arbiter-spatial-engine
        SHARED
        jni/SpatialEngineBridge.cpp
        player/OboeAudioPlayer.cpp
        player/MediaCodecDecoder.cpp
        player/RingAudioBuffer.cpp
        dsp/eq/BiquadFilter.cpp
        dsp/eq/EqualizerNode.cpp
        dsp/spatial/HrtfDatabase.cpp
        dsp/spatial/HrtfPackValidator.cpp
        dsp/spatial/HrirInterpolator.cpp
        dsp/spatial/HrirRenderWorker.cpp
        dsp/spatial/RoomEngine.cpp
        dsp/spatial/SpatializerNode.cpp
        export/OfflineExportEngine.cpp
)

find_library(mediandk-lib mediandk)
find_library(log-lib log)
find_library(android-lib android)

# Explicit floating-point & denormal policy per ABI:
# - Keep IEEE NaN/Inf semantics intact (no -ffast-math) so std::isfinite() guards remain exact.
# - Hardware FTZ/DAZ is enforced on every audio callback and offline DSP loop via
#   dsp/DenormalGuard.h (arm64 FPCR FZ|DN, armv7 VFP FPSCR FZ|DN, x86/x86_64 MXCSR FTZ|DAZ).
target_compile_options(
        arbiter-spatial-engine
        PRIVATE
        -O2
        -fno-math-errno
        -fno-trapping-math
        -fno-signed-zeros
        -Wall
        -Wextra
)
if(ANDROID_ABI STREQUAL "x86" OR ANDROID_ABI STREQUAL "x86_64")
    target_compile_options(arbiter-spatial-engine PRIVATE -msse2 -mfpmath=sse)
elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
    target_compile_options(arbiter-spatial-engine PRIVATE -mfpu=neon)
endif()

target_link_options(
        arbiter-spatial-engine
        PRIVATE
        -Wl,-z,max-page-size=16384
)

target_link_libraries(
        arbiter-spatial-engine
        oboe::oboe
        ${mediandk-lib}
        ${log-lib}
        ${android-lib}
)

target_include_directories(
        arbiter-spatial-engine
        PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}
        ${CMAKE_CURRENT_SOURCE_DIR}/player
        ${CMAKE_CURRENT_SOURCE_DIR}/dsp
        ${CMAKE_CURRENT_SOURCE_DIR}/dsp/spatial
        ${CMAKE_CURRENT_SOURCE_DIR}/export
)
