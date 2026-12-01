#include "storm_internal.hpp"
#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstring>

namespace storm {

namespace {

// Wait-free per-AudioDsp flush write-position tracker so reset()/flush_ring()
// skips only pre-flush stale audio and never drops newly pushed frames.
struct FlushTargetSlot {
    std::atomic<uintptr_t> owner{0};
    std::atomic<uint32_t> flush_w{0};
};

constexpr size_t kMaxFlushSlots = 16;
std::array<FlushTargetSlot, kMaxFlushSlots> g_flush_slots{};

void record_flush_target(const AudioDsp* dsp, uint32_t w) {
    const uintptr_t key = reinterpret_cast<uintptr_t>(dsp);
    for (auto& slot : g_flush_slots) {
        if (slot.owner.load(std::memory_order_acquire) == key) {
            slot.flush_w.store(w, std::memory_order_release);
            return;
        }
    }
    for (auto& slot : g_flush_slots) {
        uintptr_t expected = 0;
        if (slot.owner.compare_exchange_strong(expected, key, std::memory_order_acq_rel)) {
            slot.flush_w.store(w, std::memory_order_release);
            return;
        }
    }
}

uint32_t load_flush_target(const AudioDsp* dsp, uint32_t fallback_w) {
    const uintptr_t key = reinterpret_cast<uintptr_t>(dsp);
    for (const auto& slot : g_flush_slots) {
        if (slot.owner.load(std::memory_order_acquire) == key) {
            return slot.flush_w.load(std::memory_order_acquire);
        }
    }
    return fallback_w;
}

inline float hermite4(float y0, float y1, float y2, float y3, float mu) {
    const float mu2 = mu * mu;
    const float a0 = -0.5f * y0 + 1.5f * y1 - 1.5f * y2 + 0.5f * y3;
    const float a1 = y0 - 2.5f * y1 + 2.0f * y2 - 0.5f * y3;
    const float a2 = -0.5f * y0 + 0.5f * y2;
    const float a3 = y1;
    return ((a0 * mu + a1) * mu2 + a2 * mu + a3);
}

inline int16_t clamp_s16(float v) {
    if (!std::isfinite(v)) return 0;
    if (v > 32767.0f) return 32767;
    if (v < -32768.0f) return -32768;
    return static_cast<int16_t>(std::lrintf(v));
}

} // namespace

void AudioDsp::reset() {
    for (int i = 0; i < 4; ++i) {
        hist_l[i] = 0.0f;
        hist_r[i] = 0.0f;
    }
    frac_pos = 0.0f;
    if (out_ring.size() != kRingCapFrames * 2) {
        out_ring.assign(kRingCapFrames * 2, 0);
    }
    const uint32_t w = ring_write.load(std::memory_order_acquire);
    record_flush_target(this, w);
    ring_flush_seq.fetch_add(1u, std::memory_order_release);
}

void AudioDsp::flush_ring() {
    const uint32_t w = ring_write.load(std::memory_order_acquire);
    record_flush_target(this, w);
    ring_flush_seq.fetch_add(1u, std::memory_order_release);
}

void AudioDsp::ensure_capacity(size_t max_frames) {
    (void)max_frames;
    if (out_ring.size() != kRingCapFrames * 2) {
        out_ring.assign(kRingCapFrames * 2, 0);
    }
}

void AudioDsp::push_source_frames(const int16_t* src_interleaved, int src_frames,
                                  double src_rate, float master_volume,
                                  int interp_mode, float fast_forward_mult) {
    if (!src_interleaved || src_frames <= 0) return;

    // Prevent audio queue buildup when fast-forwarding > 2x without spamming flush_seq
    if (fast_forward_mult > 2.0f) {
        const uint32_t w = ring_write.load(std::memory_order_relaxed);
        const uint32_t r = ring_read.load(std::memory_order_acquire);
        if ((w - r) > 4096u && load_flush_target(this, w + 1u) != w) {
            flush_ring();
        }
        return;
    }

    const double safe_src_rate = (src_rate > 8000.0 && src_rate < 192000.0) ? src_rate : 44100.0;
    const double dst_rate = 48000.0;
    const float step = static_cast<float>((safe_src_rate * std::max(0.25f, fast_forward_mult)) / dst_rate);
    const float master = std::clamp(master_volume, 0.0f, 2.0f);

    if (out_ring.size() != kRingCapFrames * 2) {
        out_ring.assign(kRingCapFrames * 2, 0);
    }

    uint32_t w = ring_write.load(std::memory_order_relaxed);
    const uint32_t r = ring_read.load(std::memory_order_acquire);

    for (int i = 0; i < src_frames; ++i) {
        float sl = static_cast<float>(src_interleaved[i * 2 + 0]) * master;
        float sr = static_cast<float>(src_interleaved[i * 2 + 1]) * master;

        hist_l[0] = hist_l[1]; hist_l[1] = hist_l[2]; hist_l[2] = hist_l[3]; hist_l[3] = sl;
        hist_r[0] = hist_r[1]; hist_r[1] = hist_r[2]; hist_r[2] = hist_r[3]; hist_r[3] = sr;

        while (frac_pos < 1.0f) {
            if ((w - r) < static_cast<uint32_t>(kRingCapFrames - 1)) {
                float out_l = hist_l[2];
                float out_r = hist_r[2];
                if (interp_mode == 1) { // Linear
                    out_l = hist_l[1] + (hist_l[2] - hist_l[1]) * frac_pos;
                    out_r = hist_r[1] + (hist_r[2] - hist_r[1]) * frac_pos;
                } else if (interp_mode == 2) { // Hermite
                    out_l = hermite4(hist_l[0], hist_l[1], hist_l[2], hist_l[3], frac_pos);
                    out_r = hermite4(hist_r[0], hist_r[1], hist_r[2], hist_r[3], frac_pos);
                }

                const size_t idx = (static_cast<size_t>(w) & kRingMask) * 2u;
                out_ring[idx + 0] = clamp_s16(out_l);
                out_ring[idx + 1] = clamp_s16(out_r);
                ++w;
            }
            frac_pos += step;
        }
        frac_pos -= 1.0f;
    }
    ring_write.store(w, std::memory_order_release);
}

int AudioDsp::read_frames(int16_t* dst_interleaved, int max_frames) {
    if (!dst_interleaved || max_frames <= 0 || out_ring.empty()) return 0;

    const uint32_t w = ring_write.load(std::memory_order_acquire);
    uint32_t r = ring_read.load(std::memory_order_relaxed);
    const uint32_t fseq = ring_flush_seq.load(std::memory_order_acquire);
    if (fseq != consumer_flush_seq) {
        consumer_flush_seq = fseq;
        const uint32_t target_w = load_flush_target(this, w);
        // Advance only past stale pre-flush audio; preserve frames pushed after flush/reset
        if (static_cast<int32_t>(target_w - r) > 0 && static_cast<uint32_t>(w - target_w) <= kRingCapFrames) {
            r = target_w;
        } else if (static_cast<uint32_t>(w - r) > kRingCapFrames) {
            r = w;
        }
        ring_read.store(r, std::memory_order_release);
    }

    const uint32_t avail = w - r;
    const size_t to_read = std::min<size_t>(static_cast<size_t>(max_frames), static_cast<size_t>(avail));
    if (to_read == 0) return 0;

    const size_t start = static_cast<size_t>(r) & kRingMask;
    const size_t first_chunk = std::min(to_read, kRingCapFrames - start);
    std::memcpy(dst_interleaved, out_ring.data() + start * 2u, first_chunk * 2u * sizeof(int16_t));
    if (to_read > first_chunk) {
        const size_t second_chunk = to_read - first_chunk;
        std::memcpy(dst_interleaved + first_chunk * 2u, out_ring.data(), second_chunk * 2u * sizeof(int16_t));
    }
    ring_read.store(r + static_cast<uint32_t>(to_read), std::memory_order_release);
    return static_cast<int>(to_read);
}

} // namespace storm
