cmake_minimum_required(VERSION 3.16)
project(arbitalstar_dsp_tests LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

set(CPP_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/cpp")
set(KEMAR_BIN "${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/assets/hrtf/kemar_full.bin")

find_package(Threads REQUIRED)

add_executable(dsp_unit_tests
    test_dsp.cpp
    "${CPP_ROOT}/dsp/eq/BiquadFilter.cpp"
    "${CPP_ROOT}/dsp/eq/EqualizerNode.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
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
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)

target_link_libraries(dsp_bench PRIVATE Threads::Threads)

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

# Q0.6 Quality Pass host tests (added without altering existing dsp_unit_tests)
add_executable(test_hrtf_continuity
    test_hrtf_continuity.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
)
target_include_directories(test_hrtf_continuity PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_hrtf_continuity PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_hrtf_continuity COMMAND test_hrtf_continuity)

add_executable(test_hrir_time_alignment
    test_hrir_time_alignment.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
)
target_include_directories(test_hrir_time_alignment PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_hrir_time_alignment PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_hrir_time_alignment COMMAND test_hrir_time_alignment)

add_executable(test_src_aliasing
    test_src_aliasing.cpp
)
target_include_directories(test_src_aliasing PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/player")
add_test(NAME test_src_aliasing COMMAND test_src_aliasing)

add_executable(test_hrir_tap_lengths
    test_hrir_tap_lengths.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_hrir_tap_lengths PRIVATE Threads::Threads)
target_include_directories(test_hrir_tap_lengths PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_hrir_tap_lengths PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_hrir_tap_lengths COMMAND test_hrir_tap_lengths)

add_executable(test_head_tracking
    test_head_tracking.cpp
)
target_include_directories(test_head_tracking PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
add_test(NAME test_head_tracking COMMAND test_head_tracking)

add_executable(test_zero_alloc_worker_path
    test_zero_alloc_worker_path.cpp
    "${CPP_ROOT}/dsp/eq/BiquadFilter.cpp"
    "${CPP_ROOT}/dsp/eq/EqualizerNode.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_zero_alloc_worker_path PRIVATE Threads::Threads)
target_include_directories(test_zero_alloc_worker_path PRIVATE
    "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/eq" "${CPP_ROOT}/dsp/dynamics" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_zero_alloc_worker_path PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_zero_alloc_worker_path COMMAND test_zero_alloc_worker_path)

add_executable(test_acoustic_polish
    test_acoustic_polish.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_acoustic_polish PRIVATE Threads::Threads)
target_include_directories(test_acoustic_polish PRIVATE
    "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/dynamics" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_acoustic_polish PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_acoustic_polish COMMAND test_acoustic_polish)

# Q7 Stage 0: Full Room Acoustics Engine (6-wall IS + 16-line Hadamard FDN + ISO 9613-1 air absorption)
add_executable(test_room_engine
    test_room_engine.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_room_engine PRIVATE Threads::Threads)
target_include_directories(test_room_engine PRIVATE
    "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/dynamics" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_room_engine PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_room_engine COMMAND test_room_engine)
