// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

#pragma once

#include <cstdint>
#if defined(__x86_64__) || defined(__i386__) || defined(_M_X64) || defined(_M_IX86)
#include <xmmintrin.h>
#endif

namespace arbiter {

/**
 * Explicit hardware Flush-To-Zero (FTZ) / Denormals-Are-Zero (DAZ) RAII guard.
 *
 * Denormal policy across all shipped ABIs:
 * - arm64-v8a (`__aarch64__`): sets `FPCR` FZ (bit 24) and DN (bit 25).
 * - armeabi-v7a (`__arm__` + VFP): sets `FPSCR` FZ (bit 24) and DN (bit 25).
 * - x86 / x86_64 (SSE2): sets `MXCSR` FTZ (bit 15, 0x8000) and DAZ (bit 6, 0x0040).
 *
 * We intentionally keep IEEE NaN/Inf handling intact (no `-ffast-math`) so explicit
 * `std::isfinite()` guards in `SpatializerNode` and `Limiter` remain valid, while
 * hardware FTZ/DAZ prevents subnormal float CPU stalls in recursive IIR/FDN filters.
 */
struct ScopedFlushDenormals {
#if defined(__aarch64__)
    uint64_t prevFpcr = 0;
    ScopedFlushDenormals() noexcept {
        uint64_t fpcr = 0;
        asm volatile("mrs %0, fpcr" : "=r"(fpcr));
        prevFpcr = fpcr;
        const uint64_t next = fpcr | (1ULL << 24) | (1ULL << 25); // FZ | DN
        if (next != fpcr) {
            asm volatile("msr fpcr, %0" :: "r"(next));
        }
    }
    ~ScopedFlushDenormals() noexcept {
        asm volatile("msr fpcr, %0" :: "r"(prevFpcr));
    }
#elif defined(__x86_64__) || defined(__i386__) || defined(_M_X64) || defined(_M_IX86)
    unsigned int prevCsr = 0;
    ScopedFlushDenormals() noexcept {
        prevCsr = _mm_getcsr();
        const unsigned int next = prevCsr | 0x8040U; // FTZ (bit 15) | DAZ (bit 6)
        if (next != prevCsr) {
            _mm_setcsr(next);
        }
    }
    ~ScopedFlushDenormals() noexcept {
        _mm_setcsr(prevCsr);
    }
#elif defined(__arm__) && defined(__VFP_FP__) && !defined(__SOFTFP__)
    uint32_t prevFpscr = 0;
    ScopedFlushDenormals() noexcept {
        uint32_t fpscr = 0;
        asm volatile("vmrs %0, fpscr" : "=r"(fpscr));
        prevFpscr = fpscr;
        const uint32_t next = fpscr | (1U << 24) | (1U << 25); // FZ | DN
        if (next != fpscr) {
            asm volatile("vmsr fpscr, %0" :: "r"(next));
        }
    }
    ~ScopedFlushDenormals() noexcept {
        asm volatile("vmsr fpscr, %0" :: "r"(prevFpscr));
    }
#else
    ScopedFlushDenormals() noexcept = default;
    ~ScopedFlushDenormals() noexcept = default;
#endif

    ScopedFlushDenormals(const ScopedFlushDenormals&) = delete;
    ScopedFlushDenormals& operator=(const ScopedFlushDenormals&) = delete;
};

} // namespace arbiter
