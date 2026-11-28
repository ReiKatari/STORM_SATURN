#include "storm_internal.hpp"
#include <algorithm>
#include <cmath>

namespace storm {

namespace {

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
    ring_read = 0;
    ring_write = 0;
    ring_count = 0;
}

void AudioDsp::flush_ring() {
    ring_read = 0;
    ring_write = 0;
    ring_count = 0;
}

void AudioDsp::ensure_capacity(size_t max_frames) {
    size_t needed = max_frames * 2;
    if (out_ring.size() < needed) {
        out_ring.assign(needed, 0);
        ring_read = 0;
        ring_write = 0;
        ring_count = 0;
    }
}

void AudioDsp::push_source_frames(const int16_t* src_interleaved, int src_frames,
                                  double src_rate, float master_volume,
                                  int interp_mode, float fast_forward_mult) {
    if (!src_interleaved || src_frames <= 0) return;

    // Prevent audio queue buildup when fast-forwarding > 2x
    if (fast_forward_mult > 2.0f) {
        if (ring_count > 4096) {
            flush_ring();
        }
        return;
    }

    const double safe_src_rate = (src_rate > 8000.0 && src_rate < 192000.0) ? src_rate : 44100.0;
    const double dst_rate = 48000.0;
    const float step = static_cast<float>((safe_src_rate * std::max(0.25f, fast_forward_mult)) / dst_rate);
    const float master = std::clamp(master_volume, 0.0f, 2.0f);

    ensure_capacity(48000);
    const size_t ring_cap_frames = out_ring.size() / 2;

    for (int i = 0; i < src_frames; ++i) {
        float sl = static_cast<float>(src_interleaved[i * 2 + 0]) * master;
        float sr = static_cast<float>(src_interleaved[i * 2 + 1]) * master;

        hist_l[0] = hist_l[1]; hist_l[1] = hist_l[2]; hist_l[2] = hist_l[3]; hist_l[3] = sl;
        hist_r[0] = hist_r[1]; hist_r[1] = hist_r[2]; hist_r[2] = hist_r[3]; hist_r[3] = sr;

        while (frac_pos < 1.0f) {
            float out_l = hist_l[2];
            float out_r = hist_r[2];
            if (interp_mode == 1) { // Linear
                out_l = hist_l[1] + (hist_l[2] - hist_l[1]) * frac_pos;
                out_r = hist_r[1] + (hist_r[2] - hist_r[1]) * frac_pos;
            } else if (interp_mode == 2) { // Hermite
                out_l = hermite4(hist_l[0], hist_l[1], hist_l[2], hist_l[3], frac_pos);
                out_r = hermite4(hist_r[0], hist_r[1], hist_r[2], hist_r[3], frac_pos);
            }

            if (ring_count < ring_cap_frames) {
                out_ring[ring_write * 2 + 0] = clamp_s16(out_l);
                out_ring[ring_write * 2 + 1] = clamp_s16(out_r);
                ring_write = (ring_write + 1) % ring_cap_frames;
                ++ring_count;
            } else {
                out_ring[ring_write * 2 + 0] = clamp_s16(out_l);
                out_ring[ring_write * 2 + 1] = clamp_s16(out_r);
                ring_write = (ring_write + 1) % ring_cap_frames;
                ring_read = (ring_read + 1) % ring_cap_frames;
            }
            frac_pos += step;
        }
        frac_pos -= 1.0f;
    }
}

int AudioDsp::read_frames(int16_t* dst_interleaved, int max_frames) {
    if (!dst_interleaved || max_frames <= 0 || out_ring.empty()) return 0;
    const size_t ring_cap_frames = out_ring.size() / 2;
    const size_t to_read = std::min(static_cast<size_t>(max_frames), ring_count);
    for (size_t i = 0; i < to_read; ++i) {
        dst_interleaved[i * 2 + 0] = out_ring[ring_read * 2 + 0];
        dst_interleaved[i * 2 + 1] = out_ring[ring_read * 2 + 1];
        ring_read = (ring_read + 1) % ring_cap_frames;
    }
    ring_count -= to_read;
    return static_cast<int>(to_read);
}

} // namespace storm
