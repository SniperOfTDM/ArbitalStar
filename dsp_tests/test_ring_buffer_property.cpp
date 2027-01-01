// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

/**
 * Property-Based & Concurrency Tests for RingAudioBuffer (Hardening #16).
 *
 * Covers:
 * 1. Deterministic randomized property test (50,000+ ops) across capacities {1, 7, 64, 512, 4096}
 *    against an exact std::deque oracle: FIFO integrity, wraparound, full/overflow clamping,
 *    empty reads, and randomized producer clear() seek-discard.
 * 2. Explicit UINT32_MAX index wraparound test (0xFFFFFFF0 -> 0x00000080) with interleaved
 *    writes, reads, and clear() seek-discard.
 * 3. Multi-threaded concurrent SPSC stress test (TSan-verified) with randomized bursts and clears.
 */

#include "player/RingAudioBuffer.h"

#include <atomic>
#include <cmath>
#include <cstdint>
#include <deque>
#include <iostream>
#include <limits>
#include <thread>
#include <vector>

namespace {

struct SplitMix64 {
    uint64_t state;
    explicit SplitMix64(uint64_t seed) : state(seed) {}
    uint64_t next() {
        uint64_t z = (state += 0x9e3779b97f4a7c15ULL);
        z = (z ^ (z >> 30)) * 0xbf58476d1ce4e5b9ULL;
        z = (z ^ (z >> 27)) * 0x94d049bb133111ebULL;
        return z ^ (z >> 31);
    }
    size_t range(size_t lo, size_t hi) {
        return lo + static_cast<size_t>(next() % (hi - lo + 1));
    }
};

bool runOraclePropertyForCapacity(size_t requestedCap, uint64_t seed, int iterations) {
    arbiter::RingAudioBuffer ring(requestedCap);
    const size_t cap = ring.getCapacityFrames();
    std::deque<std::pair<float, float>> oracle;
    SplitMix64 rng(seed);
    uint64_t seq = 1;

    std::vector<float> tmp;
    for (int iter = 0; iter < iterations; ++iter) {
        const size_t action = rng.range(0, 99);
        if (action < 46) {
            // Randomized write (including oversized writes to stress overflow clamping)
            const size_t n = rng.range(0, cap + 37);
            tmp.resize(n * 2);
            for (size_t i = 0; i < n; ++i) {
                tmp[i * 2] = static_cast<float>((seq + i) & 0xFFFFu);
                tmp[i * 2 + 1] = -static_cast<float>(((seq + i) * 3u) & 0xFFFFu);
            }
            const size_t expectedFree = cap - oracle.size();
            const size_t expectedWrite = std::min(n, expectedFree);
            const size_t written = ring.write(tmp.data(), n, 2);
            if (written != expectedWrite) {
                std::cerr << "[FAIL] cap=" << cap << " iter=" << iter
                          << " written=" << written << " expected=" << expectedWrite << "\n";
                return false;
            }
            for (size_t i = 0; i < written; ++i) {
                oracle.emplace_back(tmp[i * 2], tmp[i * 2 + 1]);
            }
            seq += written;
        } else if (action < 90) {
            // Randomized read (including oversized reads to stress underflow clamping)
            const size_t n = rng.range(0, cap + 37);
            tmp.assign(n * 2, -99999.0f);
            const size_t expectedRead = std::min(n, oracle.size());
            const size_t got = ring.read(tmp.data(), n, 2);
            if (got != expectedRead) {
                std::cerr << "[FAIL] cap=" << cap << " iter=" << iter
                          << " read=" << got << " expected=" << expectedRead << "\n";
                return false;
            }
            for (size_t i = 0; i < got; ++i) {
                const auto exp = oracle.front();
                oracle.pop_front();
                if (tmp[i * 2] != exp.first || tmp[i * 2 + 1] != exp.second) {
                    std::cerr << "[FAIL] FIFO mismatch cap=" << cap << " iter=" << iter << " frame=" << i << "\n";
                    return false;
                }
            }
        } else {
            // Producer seek-discard clear()
            ring.clear();
            oracle.clear();
            if (ring.getAvailableFrames() != 0) {
                std::cerr << "[FAIL] getAvailableFrames() != 0 immediately after clear()\n";
                return false;
            }
            // Subsequent read must drain 0 frames and advance consumer mReadPos cleanly
            float dummy[8]{};
            if (ring.read(dummy, 4, 2) != 0) {
                std::cerr << "[FAIL] read() returned non-zero immediately after clear()\n";
                return false;
            }
        }

        if (ring.getAvailableFrames() != oracle.size()) {
            std::cerr << "[FAIL] available mismatch cap=" << cap << " iter=" << iter
                      << " got=" << ring.getAvailableFrames() << " exp=" << oracle.size() << "\n";
            return false;
        }
    }
    return true;
}

bool runUint32WraparoundTest() {
    arbiter::RingAudioBuffer ring(64);
    const uint32_t nearMax = std::numeric_limits<uint32_t>::max() - 19u; // 0xFFFFFFEC
    ring.setPositionsForTest(nearMax, nearMax, nearMax);

    // 1. Write 40 frames across the 0xFFFFFFFF -> 0x00000000 boundary
    std::vector<float> in(40 * 2);
    for (int i = 0; i < 40; ++i) {
        in[static_cast<size_t>(i) * 2] = static_cast<float>(100 + i);
        in[static_cast<size_t>(i) * 2 + 1] = static_cast<float>(-(100 + i));
    }
    if (ring.write(in.data(), 40, 2) != 40 || ring.getAvailableFrames() != 40) {
        std::cerr << "[FAIL] UINT32_MAX wrap write failed\n";
        return false;
    }

    // Read 25 frames (crosses wrap boundary on readPos too)
    std::vector<float> out(25 * 2, 0.0f);
    if (ring.read(out.data(), 25, 2) != 25) {
        std::cerr << "[FAIL] UINT32_MAX wrap read failed\n";
        return false;
    }
    for (int i = 0; i < 25; ++i) {
        if (out[static_cast<size_t>(i) * 2] != static_cast<float>(100 + i) ||
            out[static_cast<size_t>(i) * 2 + 1] != static_cast<float>(-(100 + i))) {
            std::cerr << "[FAIL] UINT32_MAX wrap sample mismatch at " << i << "\n";
            return false;
        }
    }

    // 2. Test clear() right across UINT32_MAX wrap boundary
    ring.setPositionsForTest(nearMax, nearMax, nearMax);
    if (ring.write(in.data(), 30, 2) != 30) return false;
    ring.clear(); // discardUpTo wraps past 0xFFFFFFFF to 10!
    if (ring.getAvailableFrames() != 0) {
        std::cerr << "[FAIL] UINT32_MAX wrap clear() left available=" << ring.getAvailableFrames() << "\n";
        return false;
    }
    // Write fresh post-seek audio after clear() across wrap
    std::vector<float> fresh(12 * 2);
    for (int i = 0; i < 12; ++i) {
        fresh[static_cast<size_t>(i) * 2] = static_cast<float>(500 + i);
        fresh[static_cast<size_t>(i) * 2 + 1] = static_cast<float>(-(500 + i));
    }
    if (ring.write(fresh.data(), 12, 2) != 12) {
        std::cerr << "[FAIL] Post-clear write across UINT32_MAX failed\n";
        return false;
    }
    std::vector<float> outFresh(12 * 2, 0.0f);
    if (ring.read(outFresh.data(), 12, 2) != 12) {
        std::cerr << "[FAIL] Post-clear read across UINT32_MAX failed\n";
        return false;
    }
    for (int i = 0; i < 12; ++i) {
        if (outFresh[static_cast<size_t>(i) * 2] != static_cast<float>(500 + i)) {
            std::cerr << "[FAIL] Post-clear sample mismatch across UINT32_MAX at " << i << "\n";
            return false;
        }
    }
    return true;
}

bool runConcurrentSpscStress() {
    arbiter::RingAudioBuffer ring(1024);
    std::atomic<bool> done{false};
    std::atomic<bool> monotonicFail{false};
    std::atomic<uint64_t> totalReadFrames{0};
    std::atomic<int> clearCount{0};

    std::thread producer([&]() {
        SplitMix64 rng(0x1337C0DECAFEULL);
        uint32_t seq = 1;
        std::vector<float> chunk(512 * 2);
        for (int burst = 0; burst < 4000; ++burst) {
            if ((rng.next() % 53u) == 0) {
                ring.clear();
                clearCount.fetch_add(1, std::memory_order_relaxed);
            }
            const size_t n = rng.range(1, 256);
            for (size_t i = 0; i < n; ++i) {
                const float v = static_cast<float>(seq + static_cast<uint32_t>(i));
                chunk[i * 2] = v;
                chunk[i * 2 + 1] = -v;
            }
            const size_t w = ring.write(chunk.data(), n, 2);
            seq += static_cast<uint32_t>(w);
            if (w == 0) std::this_thread::yield();
        }
        done.store(true, std::memory_order_release);
    });

    std::thread consumer([&]() {
        SplitMix64 rng(0xFEEDFACE1234ULL);
        float lastVal = 0.0f;
        std::vector<float> out(256 * 2);
        while (!done.load(std::memory_order_acquire) || ring.getAvailableFrames() > 0) {
            const size_t n = rng.range(1, 192);
            const size_t got = ring.read(out.data(), n, 2);
            for (size_t i = 0; i < got; ++i) {
                const float l = out[i * 2];
                const float r = out[i * 2 + 1];
                if (l <= lastVal || r != -l) {
                    monotonicFail.store(true, std::memory_order_relaxed);
                }
                lastVal = l;
            }
            totalReadFrames.fetch_add(got, std::memory_order_relaxed);
            if (got == 0) std::this_thread::yield();
        }
    });

    producer.join();
    consumer.join();
    if (monotonicFail.load()) {
        std::cerr << "[FAIL] Concurrent SPSC monotonic ordering violation!\n";
        return false;
    }
    if (totalReadFrames.load() == 0) {
        std::cerr << "[FAIL] Concurrent SPSC read 0 frames!\n";
        return false;
    }
    std::cout << "[PASS] Concurrent SPSC stress: frames=" << totalReadFrames.load()
              << ", clears=" << clearCount.load() << "\n";
    return true;
}

} // namespace

int main() {
    const size_t caps[] = {1, 7, 64, 512, 4096};
    uint64_t seed = 0xA1B2C3D4E5F60708ULL;
    for (size_t c : caps) {
        if (!runOraclePropertyForCapacity(c, seed, 10000)) return 1;
        seed ^= (c * 0x9e3779b97f4a7c15ULL);
    }
    std::cout << "[PASS] Randomized RingAudioBuffer oracle property tests (50,000 ops across 5 capacities)\n";

    if (!runUint32WraparoundTest()) return 1;
    std::cout << "[PASS] Explicit UINT32_MAX counter wraparound & clear() seek-discard test\n";

    if (!runConcurrentSpscStress()) return 1;
    return 0;
}
