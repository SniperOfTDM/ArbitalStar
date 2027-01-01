cmake_minimum_required(VERSION 3.16)
project(arbitalstar_dsp_tests LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

# Hardening #13: Opt-in strict warning gate (-Wall -Wextra -Wconversion -Werror) enabled in CI
option(ARBITALSTAR_STRICT_WARNINGS "Enable strict -Wall -Wextra -Wconversion -Werror on host targets" OFF)
if (ARBITALSTAR_STRICT_WARNINGS)
    if (MSVC)
        add_compile_options(/W4 /WX)
    else()
        add_compile_options(-Wall -Wextra -Wconversion -Wno-sign-conversion -Werror)
    endif()
endif()

set(CPP_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/cpp")
set(KEMAR_BIN "${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/assets/hrtf/kemar_full.bin")

find_package(Threads REQUIRED)

add_executable(dsp_unit_tests
    test_dsp.cpp
    "${CPP_ROOT}/dsp/eq/BiquadFilter.cpp"
    "${CPP_ROOT}/dsp/eq/EqualizerNode.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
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
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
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
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
)
target_include_directories(test_hrtf_continuity PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_hrtf_continuity PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_hrtf_continuity COMMAND test_hrtf_continuity)

add_executable(test_hrir_time_alignment
    test_hrir_time_alignment.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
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
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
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
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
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
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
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
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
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

# Q7 Stage 1: 6 HRTF Quality Improvement test suites
add_executable(test_min_phase_hrir
    test_min_phase_hrir.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
)
target_include_directories(test_min_phase_hrir PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_min_phase_hrir PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_min_phase_hrir COMMAND test_min_phase_hrir)

add_executable(test_magnitude_interpolation
    test_magnitude_interpolation.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
)
target_include_directories(test_magnitude_interpolation PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_magnitude_interpolation PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_magnitude_interpolation COMMAND test_magnitude_interpolation)

add_executable(test_near_field_blend
    test_near_field_blend.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_near_field_blend PRIVATE Threads::Threads)
target_include_directories(test_near_field_blend PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_near_field_blend PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_near_field_blend COMMAND test_near_field_blend)

add_executable(test_pack_validation
    test_pack_validation.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
)
target_include_directories(test_pack_validation PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_pack_validation PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_pack_validation COMMAND test_pack_validation)

add_executable(test_pinna_notch
    test_pinna_notch.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_pinna_notch PRIVATE Threads::Threads)
target_include_directories(test_pinna_notch PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_pinna_notch PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_pinna_notch COMMAND test_pinna_notch)

add_executable(test_elevation_eq
    test_elevation_eq.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_elevation_eq PRIVATE Threads::Threads)
target_include_directories(test_elevation_eq PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_elevation_eq PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_elevation_eq COMMAND test_elevation_eq)

# Q7 Stage 2: Air absorption, 1/r distance rolloff, Doppler shift, and 3-band wall materials
add_executable(test_air_absorption
    test_air_absorption.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
)
target_include_directories(test_air_absorption PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
add_test(NAME test_air_absorption COMMAND test_air_absorption)

add_executable(test_distance_rolloff
    test_distance_rolloff.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_distance_rolloff PRIVATE Threads::Threads)
target_include_directories(test_distance_rolloff PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
add_test(NAME test_distance_rolloff COMMAND test_distance_rolloff)

add_executable(test_doppler_shift
    test_doppler_shift.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_doppler_shift PRIVATE Threads::Threads)
target_include_directories(test_doppler_shift PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
add_test(NAME test_doppler_shift COMMAND test_doppler_shift)

add_executable(test_wall_materials
    test_wall_materials.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
)
target_include_directories(test_wall_materials PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
add_test(NAME test_wall_materials COMMAND test_wall_materials)

# Q7 Stage 3: Magnetometer yaw drift correction & sensor-age-aware prediction horizon
add_executable(test_magnetometer_drift
    test_magnetometer_drift.cpp
)
target_include_directories(test_magnetometer_drift PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
add_test(NAME test_magnetometer_drift COMMAND test_magnetometer_drift)

add_executable(test_sensor_age_prediction
    test_sensor_age_prediction.cpp
)
target_include_directories(test_sensor_age_prediction PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
add_test(NAME test_sensor_age_prediction COMMAND test_sensor_age_prediction)

# Q7 Stage 4: True-peak lookahead limiter, ITU-R BS.1770-4 LUFS, ISO 226 dynamic loudness/EQ, WSOLA stretch
add_executable(test_true_peak_limiter
    test_true_peak_limiter.cpp
)
target_include_directories(test_true_peak_limiter PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/dynamics")
add_test(NAME test_true_peak_limiter COMMAND test_true_peak_limiter)

add_executable(test_lufs_measurement
    test_lufs_measurement.cpp
)
target_include_directories(test_lufs_measurement PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/dynamics")
add_test(NAME test_lufs_measurement COMMAND test_lufs_measurement)

add_executable(test_dynamic_loudness
    test_dynamic_loudness.cpp
)
target_include_directories(test_dynamic_loudness PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/eq")
add_test(NAME test_dynamic_loudness COMMAND test_dynamic_loudness)

add_executable(test_wsola_stretch
    test_wsola_stretch.cpp
)
target_include_directories(test_wsola_stretch PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp")
add_test(NAME test_wsola_stretch COMMAND test_wsola_stretch)

# Q7 Stage 5: Sample-accurate gapless transition/crossfade & ITD-aligned HRTF pack crossfade
add_executable(test_gapless_transition
    test_gapless_transition.cpp
    "${CPP_ROOT}/player/RingAudioBuffer.cpp"
)
target_include_directories(test_gapless_transition PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/player")
add_test(NAME test_gapless_transition COMMAND test_gapless_transition)

add_executable(test_hrtf_crossfade_alignment
    test_hrtf_crossfade_alignment.cpp
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_hrtf_crossfade_alignment PRIVATE Threads::Threads)
target_include_directories(test_hrtf_crossfade_alignment PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_hrtf_crossfade_alignment PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_hrtf_crossfade_alignment COMMAND test_hrtf_crossfade_alignment)

# Q8 Stage 1: Offline export driver CLI + parity & driver CTest suites
add_executable(spatial_export_cli
    "${CMAKE_CURRENT_SOURCE_DIR}/../host/export/spatial_export_cli.cpp"
    "${CPP_ROOT}/export/OfflineExportEngine.cpp"
    "${CPP_ROOT}/dsp/eq/BiquadFilter.cpp"
    "${CPP_ROOT}/dsp/eq/EqualizerNode.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(spatial_export_cli PRIVATE Threads::Threads)
target_include_directories(spatial_export_cli PRIVATE
    "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/eq" "${CPP_ROOT}/dsp/dynamics" "${CPP_ROOT}/dsp/spatial" "${CPP_ROOT}/player" "${CPP_ROOT}/export")
target_compile_definitions(spatial_export_cli PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
if (NOT MSVC)
    target_compile_options(spatial_export_cli PRIVATE -O3 -fno-math-errno -fno-trapping-math -fno-signed-zeros)
endif()

add_executable(test_export_parity
    test_export_parity.cpp
    "${CPP_ROOT}/export/OfflineExportEngine.cpp"
    "${CPP_ROOT}/dsp/eq/BiquadFilter.cpp"
    "${CPP_ROOT}/dsp/eq/EqualizerNode.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_export_parity PRIVATE Threads::Threads)
target_include_directories(test_export_parity PRIVATE
    "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/eq" "${CPP_ROOT}/dsp/dynamics" "${CPP_ROOT}/dsp/spatial" "${CPP_ROOT}/player" "${CPP_ROOT}/export")
target_compile_definitions(test_export_parity PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
if (NOT MSVC)
    target_compile_options(test_export_parity PRIVATE -O3 -fno-math-errno -fno-trapping-math -fno-signed-zeros)
endif()
add_test(NAME test_export_parity COMMAND test_export_parity)

add_executable(test_export_driver
    test_export_driver.cpp
    "${CPP_ROOT}/export/OfflineExportEngine.cpp"
    "${CPP_ROOT}/dsp/eq/BiquadFilter.cpp"
    "${CPP_ROOT}/dsp/eq/EqualizerNode.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_export_driver PRIVATE Threads::Threads)
target_include_directories(test_export_driver PRIVATE
    "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/eq" "${CPP_ROOT}/dsp/dynamics" "${CPP_ROOT}/dsp/spatial" "${CPP_ROOT}/player" "${CPP_ROOT}/export")
target_compile_definitions(test_export_driver PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
if (NOT MSVC)
    target_compile_options(test_export_driver PRIVATE -O3 -fno-math-errno -fno-trapping-math -fno-signed-zeros)
endif()
add_test(NAME test_export_driver COMMAND test_export_driver)

# Q8 Stage 3: Creative controls (Manual path SLERP + Pitch-Speed decoupling + Formant preserve)
add_executable(test_creative_controls
    test_creative_controls.cpp
    "${CPP_ROOT}/export/OfflineExportEngine.cpp"
    "${CPP_ROOT}/dsp/eq/BiquadFilter.cpp"
    "${CPP_ROOT}/dsp/eq/EqualizerNode.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_creative_controls PRIVATE Threads::Threads)
target_include_directories(test_creative_controls PRIVATE
    "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/eq" "${CPP_ROOT}/dsp/dynamics" "${CPP_ROOT}/dsp/spatial" "${CPP_ROOT}/player" "${CPP_ROOT}/export")
target_compile_definitions(test_creative_controls PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
if (NOT MSVC)
    target_compile_options(test_creative_controls PRIVATE -O3 -fno-math-errno -fno-trapping-math -fno-signed-zeros)
endif()
add_test(NAME test_creative_controls COMMAND test_creative_controls)

# Hardening #7/#9: Real-time audio callback audit (zero alloc, zero free, lock-free, RTSan-ready)
add_executable(test_rt_callback_audit
    test_rt_callback_audit.cpp
    "${CPP_ROOT}/dsp/eq/BiquadFilter.cpp"
    "${CPP_ROOT}/dsp/eq/EqualizerNode.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
    "${CPP_ROOT}/player/RingAudioBuffer.cpp"
)
target_link_libraries(test_rt_callback_audit PRIVATE Threads::Threads)
target_include_directories(test_rt_callback_audit PRIVATE
    "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/eq" "${CPP_ROOT}/dsp/dynamics" "${CPP_ROOT}/dsp/spatial" "${CPP_ROOT}/player")
target_compile_definitions(test_rt_callback_audit PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_rt_callback_audit COMMAND test_rt_callback_audit)

# Hardening #8: Explicit hardware FTZ/DAZ denormal test across full DSP + RoomEngine FDN chain
add_executable(test_denormals
    test_denormals.cpp
    "${CPP_ROOT}/dsp/eq/BiquadFilter.cpp"
    "${CPP_ROOT}/dsp/eq/EqualizerNode.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_denormals PRIVATE Threads::Threads)
target_include_directories(test_denormals PRIVATE
    "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/eq" "${CPP_ROOT}/dsp/dynamics" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_denormals PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_denormals COMMAND test_denormals)

# Hardening #16: Property-based & UINT32_MAX wraparound + concurrent SPSC RingAudioBuffer tests
add_executable(test_ring_buffer_property
    test_ring_buffer_property.cpp
    "${CPP_ROOT}/player/RingAudioBuffer.cpp"
)
target_link_libraries(test_ring_buffer_property PRIVATE Threads::Threads)
target_include_directories(test_ring_buffer_property PRIVATE "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/player")
add_test(NAME test_ring_buffer_property COMMAND test_ring_buffer_property)

# Hardening #17: Pinned bit-identical live DSP determinism hash gate (0xb8ae2f2159019f1d)
add_executable(test_determinism_hash
    test_determinism_hash.cpp
    "${CPP_ROOT}/dsp/eq/BiquadFilter.cpp"
    "${CPP_ROOT}/dsp/eq/EqualizerNode.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_determinism_hash PRIVATE Threads::Threads)
target_include_directories(test_determinism_hash PRIVATE
    "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/eq" "${CPP_ROOT}/dsp/dynamics" "${CPP_ROOT}/dsp/spatial")
target_compile_definitions(test_determinism_hash PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
add_test(NAME test_determinism_hash COMMAND test_determinism_hash)

# Hardening #18: PartitionedFftConvolver & OfflineExportEngine non-pow2 boundary & tap-length fuzz tests
add_executable(test_fft_convolver_fuzz
    test_fft_convolver_fuzz.cpp
    "${CPP_ROOT}/export/OfflineExportEngine.cpp"
    "${CPP_ROOT}/dsp/eq/BiquadFilter.cpp"
    "${CPP_ROOT}/dsp/eq/EqualizerNode.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_fft_convolver_fuzz PRIVATE Threads::Threads)
target_include_directories(test_fft_convolver_fuzz PRIVATE
    "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/eq" "${CPP_ROOT}/dsp/dynamics" "${CPP_ROOT}/dsp/spatial" "${CPP_ROOT}/player" "${CPP_ROOT}/export")
target_compile_definitions(test_fft_convolver_fuzz PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
if (NOT MSVC)
    target_compile_options(test_fft_convolver_fuzz PRIVATE -O3 -fno-math-errno -fno-trapping-math -fno-signed-zeros)
endif()
add_test(NAME test_fft_convolver_fuzz COMMAND test_fft_convolver_fuzz)

# Hardening #12: Adversarial fuzz corpus regression test (HrtfDatabase, HrtfPackValidator, WAV decode, OfflineExport)
add_executable(test_fuzz_corpus
    test_fuzz_corpus.cpp
    "${CPP_ROOT}/export/OfflineExportEngine.cpp"
    "${CPP_ROOT}/dsp/eq/BiquadFilter.cpp"
    "${CPP_ROOT}/dsp/eq/EqualizerNode.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfDatabase.cpp"
    "${CPP_ROOT}/dsp/spatial/HrtfPackValidator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirInterpolator.cpp"
    "${CPP_ROOT}/dsp/spatial/HrirRenderWorker.cpp"
    "${CPP_ROOT}/dsp/spatial/RoomEngine.cpp"
    "${CPP_ROOT}/dsp/spatial/SpatializerNode.cpp"
)
target_link_libraries(test_fuzz_corpus PRIVATE Threads::Threads)
target_include_directories(test_fuzz_corpus PRIVATE
    "${CPP_ROOT}" "${CPP_ROOT}/dsp" "${CPP_ROOT}/dsp/eq" "${CPP_ROOT}/dsp/dynamics" "${CPP_ROOT}/dsp/spatial" "${CPP_ROOT}/player" "${CPP_ROOT}/export")
target_compile_definitions(test_fuzz_corpus PRIVATE KEMAR_BIN_PATH="${KEMAR_BIN}")
if (NOT MSVC)
    target_compile_options(test_fuzz_corpus PRIVATE -O3 -fno-math-errno -fno-trapping-math -fno-signed-zeros)
endif()
add_test(NAME test_fuzz_corpus COMMAND test_fuzz_corpus)
