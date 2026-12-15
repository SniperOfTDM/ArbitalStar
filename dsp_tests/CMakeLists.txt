cmake_minimum_required(VERSION 3.16)
project(arbitalstar_dsp_tests LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

set(CPP_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/cpp")
set(KEMAR_BIN "${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/assets/hrtf/kemar_full.bin")
set(KU100_BIN "${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/assets/hrtf/ku100_df.bin")

find_package(Threads REQUIRED)

add_executable(dsp_unit_tests
    test_dsp.cpp
    "${CPP_ROOT}/dsp/eq/BiquadFilter.cpp"
    "${CPP_ROOT}/dsp/eq/EqualizerNode.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
    "${CPP_ROOT}/player/RingAudioBuffer.cpp"
)

target_link_libraries(dsp_unit_tests PRIVATE Threads::Threads)

target_include_directories(dsp_unit_tests PRIVATE
    "${CPP_ROOT}"
    "${CPP_ROOT}/dsp"
    "${CPP_ROOT}/dsp/eq"
    "${CPP_ROOT}/dsp/dynamics"
    "${CPP_ROOT}/dsp/spatial"
    "${CPP_ROOT}/player"
)

target_compile_definitions(dsp_unit_tests PRIVATE
    KEMAR_BIN_PATH="${KEMAR_BIN}"
    KU100_BIN_PATH="${KU100_BIN}"
)

if (MSVC)
    target_compile_options(dsp_unit_tests PRIVATE /W4)
else()
    target_compile_options(dsp_unit_tests PRIVATE -Wall -Wextra -Wpedantic)
endif()

enable_testing()
add_test(NAME dsp_unit_tests COMMAND dsp_unit_tests)

add_executable(dsp_bench
    bench_dsp.cpp
    "${CPP_ROOT}/dsp/eq/BiquadFilter.cpp"
    "${CPP_ROOT}/dsp/eq/EqualizerNode.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)

target_include_directories(dsp_bench PRIVATE
    "${CPP_ROOT}"
    "${CPP_ROOT}/dsp"
    "${CPP_ROOT}/dsp/eq"
    "${CPP_ROOT}/dsp/dynamics"
    "${CPP_ROOT}/dsp/spatial"
)

target_compile_definitions(dsp_bench PRIVATE
    KEMAR_BIN_PATH="${KEMAR_BIN}"
)

if (MSVC)
    target_compile_options(dsp_bench PRIVATE /W4)
else()
    target_compile_options(dsp_bench PRIVATE -Wall -Wextra -Wpedantic)
endif()
