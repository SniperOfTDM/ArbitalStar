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

target_compile_options(
        arbiter-spatial-engine
        PRIVATE
        -O2
        -fno-math-errno
        -fno-trapping-math
        -fno-signed-zeros
)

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
