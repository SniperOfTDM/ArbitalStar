// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include <atomic>
#include <cstdint>

/**
 * Real-Time Audio Safety Annotations & Thread-Local Audit Guards.
 *
 * - On Clang 20+ with RealtimeSanitizer (`-fsanitize=realtime`), `ARBITER_NONBLOCKING`
 *   expands to `[[clang::nonblocking]]` so RTSan traps any heap allocation, mutex lock,
 *   or blocking syscall inside the real-time audio callback.
 * - On GCC / older Clang / MSVC host tests, `ARBITER_NONBLOCKING` compiles cleanly to empty
 *   while `test_rt_callback_audit` enforces a strict thread-local `operator new`/`delete`
 *   trap across every audio-callback node.
 */
#if defined(__clang__) && defined(__has_cpp_attribute)
#if __has_cpp_attribute(clang::nonblocking)
#define ARBITER_NONBLOCKING [[clang::nonblocking]]
#else
#define ARBITER_NONBLOCKING
#endif
#else
#define ARBITER_NONBLOCKING
#endif

namespace arbiter {

/**
 * Compile-time lock-free verification helper for atomics touched on the real-time audio thread.
 */
template <typename T>
constexpr bool kAtomicAlwaysLockFree = std::atomic<T>::is_always_lock_free;

} // namespace arbiter
