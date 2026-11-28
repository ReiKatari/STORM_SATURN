#pragma once

#include <algorithm>
#include <atomic>
#include <cstdint>

namespace storm {

inline std::atomic<uint64_t> g_real_frame_seq{0};

inline void pp_bump_frame_seq() {
    g_real_frame_seq.fetch_add(1, std::memory_order_release);
}

inline uint64_t pp_get_frame_seq() {
    return g_real_frame_seq.load(std::memory_order_acquire);
}

struct PostProcessParams {
    int   fsr_mode = 0;            // 0=off, 1=FSR1, 2=FSR3
    float rcas_sharpness = 0.50f;  // 0.0..1.0
    int   fsr_quality = 0;         // 0=Quality, 1=Balanced, 2=Performance, 3=Ultra Performance
    bool  frame_gen_enabled = false;
    float frame_gen_alpha = 0.0f;  // 0.0=real frame, 0.5=midpoint interpolated frame
    int   depth_3d_mode = 0;       // STORM_3D_MODE_* (0..7)
    float depth_3d_factor = 0.0f;  // 0.0..1.0
    float depth_3d_convergence = 0.0f; // -0.5..0.5 focal plane offset
    float gyro_3d_sensitivity = 1.0f;  // 0.5..2.5
    float gyro_tilt_x = 0.0f;      // -1.0..1.0
    float gyro_tilt_y = 0.0f;      // -1.0..1.0
    bool  storm_compiler_enabled = true;
};

struct PostProcessState {
    std::atomic<int>   fsr_mode{0};
    std::atomic<float> rcas_sharpness{0.50f};
    std::atomic<int>   fsr_quality{0};
    std::atomic<bool>  frame_gen_enabled{false};
    std::atomic<float> frame_gen_alpha{0.0f};
    std::atomic<int>   depth_3d_mode{0};
    std::atomic<float> depth_3d_factor{0.0f};
    std::atomic<float> depth_3d_convergence{0.0f};
    std::atomic<float> gyro_3d_sensitivity{1.0f};
    std::atomic<float> gyro_tilt_x{0.0f};
    std::atomic<float> gyro_tilt_y{0.0f};
    std::atomic<bool>  storm_compiler_enabled{true};
};

inline PostProcessState& post_process_state() {
    static PostProcessState state;
    return state;
}

inline PostProcessParams get_post_process_params() {
    auto& s = post_process_state();
    PostProcessParams p;
    p.fsr_mode = std::clamp(s.fsr_mode.load(std::memory_order_relaxed), 0, 2);
    p.rcas_sharpness = std::clamp(s.rcas_sharpness.load(std::memory_order_relaxed), 0.0f, 1.0f);
    p.fsr_quality = std::clamp(s.fsr_quality.load(std::memory_order_relaxed), 0, 3);
    p.frame_gen_enabled = s.frame_gen_enabled.load(std::memory_order_relaxed);
    p.frame_gen_alpha = std::clamp(s.frame_gen_alpha.load(std::memory_order_relaxed), 0.0f, 1.0f);
    p.depth_3d_mode = std::clamp(s.depth_3d_mode.load(std::memory_order_relaxed), 0, 7);
    p.depth_3d_factor = std::clamp(s.depth_3d_factor.load(std::memory_order_relaxed), 0.0f, 1.0f);
    p.depth_3d_convergence = std::clamp(s.depth_3d_convergence.load(std::memory_order_relaxed), -0.5f, 0.5f);
    p.gyro_3d_sensitivity = std::clamp(s.gyro_3d_sensitivity.load(std::memory_order_relaxed), 0.5f, 2.5f);
    p.gyro_tilt_x = std::clamp(s.gyro_tilt_x.load(std::memory_order_relaxed), -1.0f, 1.0f);
    p.gyro_tilt_y = std::clamp(s.gyro_tilt_y.load(std::memory_order_relaxed), -1.0f, 1.0f);
    p.storm_compiler_enabled = s.storm_compiler_enabled.load(std::memory_order_relaxed);
    return p;
}

inline int pp_get_fsr_mode() {
    return std::clamp(post_process_state().fsr_mode.load(std::memory_order_relaxed), 0, 2);
}

inline bool pp_get_frame_gen() {
    return post_process_state().frame_gen_enabled.load(std::memory_order_relaxed);
}

inline float fsr_quality_scale(int quality) {
    switch (quality) {
        case 0: return 0.67f;
        case 1: return 0.59f;
        case 2: return 0.50f;
        case 3: return 0.33f;
        default: return 0.67f;
    }
}

inline float fsr_quality_sharpness_bias(int quality) {
    switch (quality) {
        case 0: return 0.00f;
        case 1: return 0.08f;
        case 2: return 0.16f;
        case 3: return 0.24f;
        default: return 0.00f;
    }
}

} // namespace storm
