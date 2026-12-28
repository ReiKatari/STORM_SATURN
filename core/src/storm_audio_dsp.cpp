#include "storm_internal.hpp"
#include "StormAudioStereoPanorama.hpp"
#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstring>

namespace storm {

namespace {

constexpr float kPiF = 3.14159265358979323846f;
constexpr size_t kWsolaCorrLen = 256;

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
    // Branchless float-to-int16 clamp + round-to-nearest (NaN -> 0)
    const float clamped = (v > -32768.0f)
        ? ((v < 32767.0f) ? v : 32767.0f)
        : ((v <= -32768.0f) ? -32768.0f : 0.0f);
    const float rounded = clamped + (clamped >= 0.0f ? 0.5f : -0.5f);
    return static_cast<int16_t>(rounded);
}

inline float step_gain(float cur, float target, float step) {
    if (cur < target) {
        cur += step;
        return (cur > target) ? target : cur;
    }
    if (cur > target) {
        cur -= step;
        return (cur < target) ? target : cur;
    }
    return cur;
}

} // namespace

void AudioDsp::reset() {
    for (int i = 0; i < 4; ++i) {
        hist_l[i] = 0.0f;
        hist_r[i] = 0.0f;
    }
    frac_pos = 0.0;
    wsola_in.clear();
    if (wsola_prev_tail.size() != kWsolaHopSyn * 2u) {
        wsola_prev_tail.assign(kWsolaHopSyn * 2u, 0.0f);
    } else {
        std::fill(wsola_prev_tail.begin(), wsola_prev_tail.end(), 0.0f);
    }
    wsola_ana_pos = 0.0;
    wsola_primed = false;
    wsola_active = false;
    exit_fade_pos = 0;
    exit_fade_len = 0;
    current_gain = 1.0f;
    stereo_panorama_state.reset();
    rewind_active.store(false, std::memory_order_release);
    if (out_ring.size() != kRingCapFrames * 2) {
        out_ring.assign(kRingCapFrames * 2, 0);
    }
    const uint32_t w = ring_write.load(std::memory_order_acquire);
    record_flush_target(this, w);
    ring_flush_seq.fetch_add(1u, std::memory_order_release);
    clear_seq.fetch_add(1u, std::memory_order_release);
}

void AudioDsp::flush_ring() {
    const uint32_t w = ring_write.load(std::memory_order_acquire);
    record_flush_target(this, w);
    ring_flush_seq.fetch_add(1u, std::memory_order_release);
}

void AudioDsp::flush_on_ff_exit() {
    wsola_in.clear();
    wsola_primed = false;
    wsola_active = false;
    wsola_ana_pos = 0.0;
    exit_fade_pos = 0;
    exit_fade_len = 0;
    const uint32_t w = ring_write.load(std::memory_order_acquire);
    const uint32_t r = ring_read.load(std::memory_order_acquire);
    const uint32_t avail = w - r;
    const int sr = output_sample_rate.load(std::memory_order_relaxed);
    if (avail <= kRingCapFrames) {
        const size_t drop = storm::audio::storm_compute_ring_overrun_drop_frames(avail, sr, 60, 24);
        if (drop > 0 && drop <= avail) {
            const uint32_t keep_target = r + static_cast<uint32_t>(drop);
            record_flush_target(this, keep_target);
            ring_flush_seq.fetch_add(1u, std::memory_order_release);
        }
    } else {
        flush_ring();
    }
}

void AudioDsp::clear_ring() {
    for (int i = 0; i < 4; ++i) {
        hist_l[i] = 0.0f;
        hist_r[i] = 0.0f;
    }
    frac_pos = 0.0;
    wsola_in.clear();
    if (wsola_prev_tail.size() != kWsolaHopSyn * 2u) {
        wsola_prev_tail.assign(kWsolaHopSyn * 2u, 0.0f);
    } else {
        std::fill(wsola_prev_tail.begin(), wsola_prev_tail.end(), 0.0f);
    }
    wsola_ana_pos = 0.0;
    wsola_primed = false;
    wsola_active = false;
    exit_fade_pos = 0;
    exit_fade_len = 0;
    current_gain = 0.0f;
    flush_ring();
    clear_seq.fetch_add(1u, std::memory_order_release);
}

void AudioDsp::ensure_capacity(size_t max_frames) {
    (void)max_frames;
    if (out_ring.size() != kRingCapFrames * 2) {
        out_ring.assign(kRingCapFrames * 2, 0);
    }
}

void AudioDsp::wsola(const float* src_stereo, int frames, float speed,
                     uint32_t& w, uint32_t r, float target_gain) {
    if (!src_stereo || frames <= 0) return;

    if (wsola_hann_in.size() != kWsolaHopSyn) {
        wsola_hann_in.resize(kWsolaHopSyn);
        for (size_t i = 0; i < kWsolaHopSyn; ++i) {
            wsola_hann_in[i] = 0.5f * (1.0f - std::cos(kPiF * static_cast<float>(i) / static_cast<float>(kWsolaHopSyn)));
        }
    }
    if (wsola_prev_tail.size() != kWsolaHopSyn * 2u) {
        wsola_prev_tail.assign(kWsolaHopSyn * 2u, 0.0f);
    }

    wsola_active = true;
    exit_fade_pos = 0;
    exit_fade_len = 0;
    wsola_in.insert(wsola_in.end(), src_stereo, src_stereo + static_cast<size_t>(frames) * 2u);

    const float fade_step = std::max(std::max(target_gain, current_gain), 1.0f) / static_cast<float>(kFadeFrames);

    auto emit_frame = [&](float l, float r_ch) {
        current_gain = step_gain(current_gain, target_gain, fade_step);
        if ((w - r) < static_cast<uint32_t>(kRingCapFrames - 1)) {
            const size_t idx = (static_cast<size_t>(w) & kRingMask) * 2u;
            out_ring[idx + 0] = clamp_s16(l * current_gain);
            out_ring[idx + 1] = clamp_s16(r_ch * current_gain);
            ++w;
        }
    };

    if (!wsola_primed) {
        if (wsola_in.size() / 2u < kWsolaWindow) {
            return;
        }
        for (size_t i = 0; i < kWsolaHopSyn; ++i) {
            emit_frame(wsola_in[i * 2u + 0], wsola_in[i * 2u + 1]);
        }
        std::memcpy(wsola_prev_tail.data(),
                    wsola_in.data() + kWsolaHopSyn * 2u,
                    kWsolaHopSyn * 2u * sizeof(float));
        wsola_ana_pos = static_cast<double>(kWsolaHopSyn) * static_cast<double>(speed);
        wsola_primed = true;
    }

    for (;;) {
        const size_t avail_in = wsola_in.size() / 2u;
        ptrdiff_t nominal = static_cast<ptrdiff_t>(std::llround(wsola_ana_pos));
        if (nominal < 0) nominal = 0;
        const size_t need = static_cast<size_t>(nominal) + kWsolaSearch + kWsolaWindow;
        if (avail_in < need) {
            break;
        }

        // Phase correlation search (normalized stereo cross-correlation against natural continuation)
        float ref_energy = 0.0f;
        for (size_t j = 0; j < kWsolaCorrLen; ++j) {
            const float rl = wsola_prev_tail[j * 2u + 0];
            const float rr = wsola_prev_tail[j * 2u + 1];
            ref_energy += rl * rl + rr * rr;
        }

        ptrdiff_t best_delta = 0;
        if (ref_energy > 1e-3f) {
            const ptrdiff_t min_delta = -std::min<ptrdiff_t>(static_cast<ptrdiff_t>(kWsolaSearch), nominal);
            const ptrdiff_t max_delta = static_cast<ptrdiff_t>(kWsolaSearch);

            auto eval_corr = [&](ptrdiff_t delta, size_t stride) -> float {
                const float* cand = wsola_in.data() + static_cast<size_t>(nominal + delta) * 2u;
                float dot = 0.0f;
                float cand_e = 0.0f;
                for (size_t j = 0; j < kWsolaCorrLen; j += stride) {
                    const float rl = wsola_prev_tail[j * 2u + 0];
                    const float rr = wsola_prev_tail[j * 2u + 1];
                    const float cl = cand[j * 2u + 0];
                    const float cr = cand[j * 2u + 1];
                    dot += rl * cl + rr * cr;
                    cand_e += cl * cl + cr * cr;
                }
                return dot / std::sqrt(cand_e + 1e-6f);
            };

            ptrdiff_t coarse_best = 0;
            float best_score = -1e30f;
            for (ptrdiff_t d = min_delta; d <= max_delta; d += 4) {
                const float s = eval_corr(d, 2);
                if (s > best_score) {
                    best_score = s;
                    coarse_best = d;
                }
            }

            best_delta = coarse_best;
            best_score = -1e30f;
            const ptrdiff_t f_lo = std::max(min_delta, coarse_best - 3);
            const ptrdiff_t f_hi = std::min(max_delta, coarse_best + 3);
            for (ptrdiff_t d = f_lo; d <= f_hi; ++d) {
                const float s = eval_corr(d, 1);
                if (s > best_score) {
                    best_score = s;
                    best_delta = d;
                }
            }
        }

        const size_t best_idx = static_cast<size_t>(std::max<ptrdiff_t>(0, nominal + best_delta));
        if (best_idx + kWsolaWindow > avail_in) {
            break;
        }
        const float* grain = wsola_in.data() + best_idx * 2u;

        // Hann 50% overlap-add synthesis
        for (size_t j = 0; j < kWsolaHopSyn; ++j) {
            const float win_in = wsola_hann_in[j];
            const float win_out = 1.0f - win_in;
            const float out_l = wsola_prev_tail[j * 2u + 0] * win_out + grain[j * 2u + 0] * win_in;
            const float out_r = wsola_prev_tail[j * 2u + 1] * win_out + grain[j * 2u + 1] * win_in;
            emit_frame(out_l, out_r);
        }

        std::memcpy(wsola_prev_tail.data(),
                    grain + kWsolaHopSyn * 2u,
                    kWsolaHopSyn * 2u * sizeof(float));

        float eff_speed = speed;
        const uint32_t avail_out = w - r;
        if (avail_out > 6144u && avail_out <= kRingCapFrames) {
            const float excess = std::clamp(static_cast<float>(avail_out - 4096u) / 4096.0f, 0.0f, 1.0f);
            eff_speed = std::min(7.0f, speed * (1.0f + 0.15f * excess));
        }
        wsola_ana_pos += static_cast<double>(kWsolaHopSyn) * static_cast<double>(eff_speed);

        if (wsola_ana_pos > static_cast<double>(kWsolaSearch + 1024u)) {
            const size_t drop = static_cast<size_t>(std::floor(wsola_ana_pos)) - kWsolaSearch;
            if (drop > 0 && drop * 2u <= wsola_in.size()) {
                wsola_in.erase(wsola_in.begin(), wsola_in.begin() + static_cast<ptrdiff_t>(drop * 2u));
                wsola_ana_pos -= static_cast<double>(drop);
            }
        }
    }

    // Hard safety cap against unbounded input growth
    constexpr size_t kMaxWsolaInFrames = 32768;
    if (wsola_in.size() / 2u > kMaxWsolaInFrames) {
        const size_t trim = (wsola_in.size() / 2u) - (kWsolaWindow + kWsolaSearch * 2u);
        wsola_in.erase(wsola_in.begin(), wsola_in.begin() + static_cast<ptrdiff_t>(trim * 2u));
        wsola_ana_pos = std::max(0.0, wsola_ana_pos - static_cast<double>(trim));
    }
}

void AudioDsp::push_source_frames(const int16_t* src_interleaved, int src_frames,
                                  double src_rate, float master_volume,
                                  int interp_mode, float fast_forward_mult) {
    if (!src_interleaved || src_frames <= 0) return;

    const double safe_src_rate = (src_rate > 8000.0 && src_rate < 192000.0) ? src_rate : 44100.0;
    const int out_sr = output_sample_rate.load(std::memory_order_relaxed);
    const double dst_rate = (out_sr > 8000 && out_sr < 192000) ? static_cast<double>(out_sr) : 48000.0;
    const float master = std::clamp(master_volume, 0.0f, 2.0f);

    if (out_ring.size() != kRingCapFrames * 2) {
        out_ring.assign(kRingCapFrames * 2, 0);
    }

    uint32_t w = ring_write.load(std::memory_order_relaxed);
    const uint32_t r = ring_read.load(std::memory_order_acquire);
    const uint32_t avail = w - r;

    const bool rewind = rewind_active.load(std::memory_order_acquire);
    const bool should_mute = rewind || (fast_forward_mult <= 0.0f) || (fast_forward_mult > 6.5f) || (master <= 0.0001f);
    const float target_gain = should_mute ? 0.0f : master;

    if (should_mute) {
        if (current_gain <= 0.0001f) {
            current_gain = 0.0f;
            wsola_in.clear();
            wsola_primed = false;
            wsola_active = false;
            wsola_ana_pos = 0.0;
            exit_fade_pos = 0;
            exit_fade_len = 0;
            if (avail > 4096u && load_flush_target(this, w + 1u) != w) {
                flush_ring();
            }
            return;
        }

        // Smooth 128-frame fade-out to 0 when muted or ff_mult > 4.0f
        const double mute_step = safe_src_rate / dst_rate;
        const float fade_step = std::max(current_gain, 1.0f) / static_cast<float>(kFadeFrames);
        for (int i = 0; i < src_frames && current_gain > 0.0001f; ++i) {
            const float sl = static_cast<float>(src_interleaved[i * 2 + 0]);
            const float sr = static_cast<float>(src_interleaved[i * 2 + 1]);

            hist_l[0] = hist_l[1]; hist_l[1] = hist_l[2]; hist_l[2] = hist_l[3]; hist_l[3] = sl;
            hist_r[0] = hist_r[1]; hist_r[1] = hist_r[2]; hist_r[2] = hist_r[3]; hist_r[3] = sr;

            while (frac_pos < 1.0 && current_gain > 0.0001f) {
                current_gain = step_gain(current_gain, 0.0f, fade_step);
                if ((w - r) < static_cast<uint32_t>(kRingCapFrames - 1)) {
                    const float mu = static_cast<float>(frac_pos);
                    float out_l = hist_l[2];
                    float out_r = hist_r[2];
                    if (interp_mode == 1) {
                        out_l = hist_l[1] + (hist_l[2] - hist_l[1]) * mu;
                        out_r = hist_r[1] + (hist_r[2] - hist_r[1]) * mu;
                    } else if (interp_mode == 2) {
                        out_l = hermite4(hist_l[0], hist_l[1], hist_l[2], hist_l[3], mu);
                        out_r = hermite4(hist_r[0], hist_r[1], hist_r[2], hist_r[3], mu);
                    }
                    const size_t idx = (static_cast<size_t>(w) & kRingMask) * 2u;
                    out_ring[idx + 0] = clamp_s16(out_l * current_gain);
                    out_ring[idx + 1] = clamp_s16(out_r * current_gain);
                    ++w;
                }
                frac_pos += mute_step;
            }
            frac_pos -= 1.0;
        }
        if (current_gain <= 0.0001f) {
            current_gain = 0.0f;
            wsola_in.clear();
            wsola_primed = false;
            wsola_active = false;
            wsola_ana_pos = 0.0;
            exit_fade_pos = 0;
            exit_fade_len = 0;
        }
        ring_write.store(w, std::memory_order_release);
        return;
    }

    const bool use_wsola =
        (fast_forward_mult >= 0.25f && fast_forward_mult <= 0.97f) ||
        (fast_forward_mult >= 1.03f && fast_forward_mult <= 6.5f);

    // Resample to device output rate first (pitch-accurate); WSOLA handles time compression/expansion across 0.25x..6.5x
    double step = use_wsola
        ? (safe_src_rate / dst_rate)
        : (safe_src_rate / dst_rate);
    if (!use_wsola && fast_forward_mult >= 0.95f && fast_forward_mult <= 1.03f && avail <= kRingCapFrames) {
        // Mild +-0.5% dynamic rate control around adaptive target watermark for 25-65ms latency
        const double drc_span = std::max(1.0, dst_rate * 0.064);
        const double err = std::clamp((static_cast<double>(avail) - 2400.0) / drc_span, -1.0, 1.0);
        step *= (1.0 + 0.005 * err);
    }

    resampled_scratch.clear();
    const size_t est_out = static_cast<size_t>(std::ceil(static_cast<double>(src_frames) / std::max(0.1, step))) + 16u;
    resampled_scratch.reserve(est_out * 2u);

    for (int i = 0; i < src_frames; ++i) {
        const float sl = static_cast<float>(src_interleaved[i * 2 + 0]);
        const float sr = static_cast<float>(src_interleaved[i * 2 + 1]);

        hist_l[0] = hist_l[1]; hist_l[1] = hist_l[2]; hist_l[2] = hist_l[3]; hist_l[3] = sl;
        hist_r[0] = hist_r[1]; hist_r[1] = hist_r[2]; hist_r[2] = hist_r[3]; hist_r[3] = sr;

        while (frac_pos < 1.0) {
            const float mu = static_cast<float>(frac_pos);
            float out_l = hist_l[2];
            float out_r = hist_r[2];
            if (interp_mode == 1) { // Linear
                out_l = hist_l[1] + (hist_l[2] - hist_l[1]) * mu;
                out_r = hist_r[1] + (hist_r[2] - hist_r[1]) * mu;
            } else if (interp_mode == 2) { // Hermite
                out_l = hermite4(hist_l[0], hist_l[1], hist_l[2], hist_l[3], mu);
                out_r = hermite4(hist_r[0], hist_r[1], hist_r[2], hist_r[3], mu);
            }
            resampled_scratch.push_back(out_l);
            resampled_scratch.push_back(out_r);
            frac_pos += step;
        }
        frac_pos -= 1.0;
    }

    const int resampled_frames = static_cast<int>(resampled_scratch.size() / 2u);
    if (resampled_frames <= 0) {
        return;
    }

    if (use_wsola) {
        wsola(resampled_scratch.data(), resampled_frames, fast_forward_mult, w, r, target_gain);
        if ((w - r) > 12288u && (w - r) <= kRingCapFrames) {
            const uint32_t keep_target = w - 2048u;
            if (load_flush_target(this, w + 1u) != keep_target) {
                record_flush_target(this, keep_target);
                ring_flush_seq.fetch_add(1u, std::memory_order_release);
            }
        }
    } else {
        if (wsola_active) {
            if (wsola_primed && wsola_prev_tail.size() == kWsolaHopSyn * 2u) {
                exit_fade_pos = 0;
                exit_fade_len = std::min<int>(kFadeFrames, static_cast<int>(kWsolaHopSyn));
            }
            wsola_in.clear();
            wsola_primed = false;
            wsola_active = false;
            wsola_ana_pos = 0.0;
        }

        // Smoothly drop stale excess > kMaxBufferedFrames while keeping ~48ms queued
        if (avail > static_cast<uint32_t>(kMaxBufferedFrames) && avail <= kRingCapFrames) {
            const size_t drop = storm::audio::storm_trim_ring_overrun(
                static_cast<size_t>(avail),
                static_cast<int>(dst_rate),
                96,
                48,
                [&](size_t dropped) {
                    const uint32_t keep_target = r + static_cast<uint32_t>(dropped);
                    if (load_flush_target(this, w + 1u) != keep_target) {
                        record_flush_target(this, keep_target);
                        ring_flush_seq.fetch_add(1u, std::memory_order_release);
                    }
                }
            );
            (void)drop;
        }

        const float fade_step = std::max(std::max(target_gain, current_gain), 1.0f) / static_cast<float>(kFadeFrames);
        for (int i = 0; i < resampled_frames; ++i) {
            float out_l = resampled_scratch[static_cast<size_t>(i) * 2u + 0];
            float out_r = resampled_scratch[static_cast<size_t>(i) * 2u + 1];

            if (exit_fade_pos < exit_fade_len) {
                const float alpha = static_cast<float>(exit_fade_pos + 1) / static_cast<float>(exit_fade_len);
                const float tl = wsola_prev_tail[static_cast<size_t>(exit_fade_pos) * 2u + 0];
                const float tr = wsola_prev_tail[static_cast<size_t>(exit_fade_pos) * 2u + 1];
                out_l = tl * (1.0f - alpha) + out_l * alpha;
                out_r = tr * (1.0f - alpha) + out_r * alpha;
                ++exit_fade_pos;
            }

            current_gain = step_gain(current_gain, target_gain, fade_step);
            if ((w - r) < static_cast<uint32_t>(kRingCapFrames - 1)) {
                const size_t idx = (static_cast<size_t>(w) & kRingMask) * 2u;
                out_ring[idx + 0] = clamp_s16(out_l * current_gain);
                out_ring[idx + 1] = clamp_s16(out_r * current_gain);
                ++w;
            }
        }
    }

    ring_write.store(w, std::memory_order_release);
}

int AudioDsp::read_frames(int16_t* dst_interleaved, int max_frames) {
    if (!dst_interleaved || max_frames <= 0 || out_ring.empty()) return 0;

    const uint32_t cseq = clear_seq.load(std::memory_order_acquire);
    if (cseq != consumer_clear_seq) {
        consumer_clear_seq = cseq;
        read_gain = 0.0f;
    }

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

    const bool rew = rewind_active.load(std::memory_order_acquire);
    const float target_rg = rew ? 0.0f : 1.0f;
    const uint32_t avail = w - r;
    if (avail == 0) {
        if (rew) {
            read_gain = 0.0f;
        }
        return 0;
    }

    const size_t to_read = std::min<size_t>(static_cast<size_t>(max_frames), static_cast<size_t>(avail));
    const size_t start = static_cast<size_t>(r) & kRingMask;
    const size_t first_chunk = std::min(to_read, kRingCapFrames - start);
    std::memcpy(dst_interleaved, out_ring.data() + start * 2u, first_chunk * 2u * sizeof(int16_t));
    if (to_read > first_chunk) {
        const size_t second_chunk = to_read - first_chunk;
        std::memcpy(dst_interleaved + first_chunk * 2u, out_ring.data(), second_chunk * 2u * sizeof(int16_t));
    }
    ring_read.store(r + static_cast<uint32_t>(to_read), std::memory_order_release);

    if (read_gain != target_rg) {
        constexpr float kReadFadeStep = 1.0f / static_cast<float>(kFadeFrames);
        for (size_t i = 0; i < to_read; ++i) {
            read_gain = step_gain(read_gain, target_rg, kReadFadeStep);
            dst_interleaved[i * 2u + 0] = clamp_s16(static_cast<float>(dst_interleaved[i * 2u + 0]) * read_gain);
            dst_interleaved[i * 2u + 1] = clamp_s16(static_cast<float>(dst_interleaved[i * 2u + 1]) * read_gain);
        }
    }

    const int pano_level = stereo_panorama_level.load(std::memory_order_relaxed);
    if (pano_level > 0 && to_read > 0) {
        const float sr_hz = static_cast<float>(output_sample_rate.load(std::memory_order_relaxed));
        storm::audio::storm_apply_stereo_panorama_s16(
            dst_interleaved,
            to_read,
            pano_level,
            stereo_panorama_state,
            sr_hz,
            true
        );
    }

    return static_cast<int>(to_read);
}

} // namespace storm
