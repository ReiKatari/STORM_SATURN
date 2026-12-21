#ifndef STORM_SATURN_INTERNAL_HPP
#define STORM_SATURN_INTERNAL_HPP

#include "storm_saturn_core.h"
#include "StormAudioStereoPanorama.hpp"
#include "storm_netplay_transport.hpp"
#include "libretro.h"

#include <atomic>
#include <condition_variable>
#include <cstddef>
#include <cstdint>
#include <cstdio>
#include <deque>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>

namespace storm {

// UTF-8 safe file I/O helpers (handles Cyrillic/Unicode paths on Windows via _wfopen)
FILE* storm_fopen_utf8(const char* path, const char* mode);
bool storm_file_exists_utf8(const char* path);
uint64_t storm_file_size_utf8(const char* path);
bool storm_read_file_bytes(const char* path, std::vector<uint8_t>& out);
bool storm_write_file_bytes(const char* path, const void* data, size_t size);
bool storm_mkdir_utf8(const char* path);
std::string storm_to_lower(const std::string& s);
std::string storm_ext_lower(const char* path);
std::string storm_join_path(const std::string& dir, const std::string& name);

// CHD / CUE / BIN / ISO / CCD / M3U inspection & RetroAchievements hashing
bool compute_file_md5_hex(const char* path, char out_hex33[33], uint64_t* out_size = nullptr);
bool inspect_saturn_disc(const char* disc_path, StormSaturnDiscInfo* out_info, bool compute_hash = true);
bool compute_saturn_ra_hash(const char* disc_path, char out_hash33[33]);
std::vector<std::string> parse_m3u_playlist(const char* m3u_path);

// Audio DSP (4-tap Hermite / Linear / Nearest resampler + stereo WSOLA time-scaler + lock-free SPSC stereo ring buffer)
struct AudioDsp {
    static constexpr size_t kRingCapFrames = 16384;
    static constexpr size_t kRingMask = kRingCapFrames - 1;
    static constexpr size_t kMaxBufferedFrames = 4608;
    static constexpr size_t kWsolaWindow = 1024;
    static constexpr size_t kWsolaHopSyn = kWsolaWindow / 2;
    static constexpr size_t kWsolaSearch = 192;
    static constexpr int kFadeFrames = 128;

    float hist_l[4] = {0.0f, 0.0f, 0.0f, 0.0f};
    float hist_r[4] = {0.0f, 0.0f, 0.0f, 0.0f};
    double frac_pos = 0.0;

    std::vector<float> resampled_scratch;
    std::vector<float> wsola_in;
    std::vector<float> wsola_prev_tail = std::vector<float>(kWsolaHopSyn * 2, 0.0f);
    std::vector<float> wsola_hann_in;
    double wsola_ana_pos = 0.0;
    bool wsola_primed = false;
    bool wsola_active = false;
    int exit_fade_pos = 0;
    int exit_fade_len = 0;
    float current_gain = 1.0f;
    float read_gain = 1.0f;

    std::vector<int16_t> out_ring = std::vector<int16_t>(kRingCapFrames * 2, 0);
    std::atomic<uint32_t> ring_read{0};
    std::atomic<uint32_t> ring_write{0};
    std::atomic<uint32_t> ring_flush_seq{0};
    std::atomic<uint32_t> clear_seq{0};
    std::atomic<bool> rewind_active{false};
    std::atomic<int> output_sample_rate{48000};
    std::atomic<int> stereo_panorama_level{0};
    storm::audio::StormStereoPanoramaState stereo_panorama_state{};
    uint32_t consumer_flush_seq = 0;
    uint32_t consumer_clear_seq = 0;

    void set_output_sample_rate(int rate) {
        if (rate > 8000 && rate < 192000) {
            output_sample_rate.store(rate, std::memory_order_relaxed);
            stereo_panorama_state.set_sample_rate(static_cast<float>(rate));
        }
    }
    void set_stereo_panorama(int level) {
        stereo_panorama_level.store(std::clamp(level, 0, 12), std::memory_order_relaxed);
    }
    void set_rewind_active(bool active) {
        rewind_active.store(active, std::memory_order_release);
    }
    bool is_rewind_active() const {
        return rewind_active.load(std::memory_order_acquire);
    }
    void reset();
    void flush_ring();
    void flush_on_ff_exit();
    void clear_ring();
    void ensure_capacity(size_t max_frames);
    void wsola(const float* src_stereo, int frames, float speed, uint32_t& w, uint32_t r, float target_gain);
    void push_source_frames(const int16_t* src_interleaved, int src_frames,
                            double src_rate, float master_volume,
                            int interp_mode, float fast_forward_mult);
    int read_frames(int16_t* dst_interleaved, int max_frames);
};

// Zstd compressed snapshot ring buffer for Saturn Rewind (off-thread compression)
class RewindRingBuffer {
public:
    struct CompressedSnapshot {
        size_t raw_size = 0;
        std::vector<uint8_t> zstd_data;
    };

    RewindRingBuffer() = default;
    ~RewindRingBuffer();
    RewindRingBuffer(const RewindRingBuffer&) = delete;
    RewindRingBuffer& operator=(const RewindRingBuffer&) = delete;

    void configure(bool enabled, int buffer_mb, int interval);
    void reset();
    bool should_capture_frame();
    void push_state(const uint8_t* state, size_t size);
    void push_state(std::vector<uint8_t>& state_buf);
    bool pop_state(std::vector<uint8_t>& out_state);
    int available_frames() const;
    bool enabled() const { return enabled_.load(std::memory_order_relaxed); }
    int interval() const { return interval_.load(std::memory_order_relaxed); }

private:
    void ensure_worker_started_locked();
    void stop_worker();
    void worker_loop();
    void recycle_zstd_locked(std::vector<uint8_t>& buf);

    std::atomic<bool> enabled_{false};
    std::atomic<int> interval_{30};
    int frame_divider_ = 0;
    size_t max_bytes_ = 64u * 1024u * 1024u;
    size_t total_bytes_ = 0;
    std::deque<CompressedSnapshot> snapshots_;
    std::vector<std::vector<uint8_t>> free_zstd_pool_;

    void* cctx_ = nullptr;
    void* dctx_ = nullptr;
    std::vector<uint8_t> compress_scratch_;
    std::vector<uint8_t> pending_raw_;
    bool has_pending_ = false;
    bool stop_worker_ = false;
    bool worker_started_ = false;
    mutable std::mutex mu_;
    std::condition_variable cv_;
    std::thread worker_;
};

// Live RAM Cheat Finder session
class MemSearchSession {
public:
    struct Candidate {
        uint32_t offset = 0;
        uint32_t last_val = 0;
    };

    void reset(int region, int value_size, const uint8_t* mem, size_t mem_len);
    int filter(int op, uint32_t target, const uint8_t* mem, size_t mem_len);
    int get_results(uint32_t* out_addrs, uint32_t* out_vals, int max_count,
                    const uint8_t* mem, size_t mem_len) const;
    int region() const { return region_; }
    int value_size() const { return value_size_; }
    int count() const { return static_cast<int>(candidates_.size()); }
    bool initialized() const { return initialized_; }

private:
    int region_ = STORM_MEM_WORK_RAM_HIGH;
    int value_size_ = 2;
    bool initialized_ = false;
    std::vector<uint8_t> prev_snapshot_;
    std::vector<Candidate> candidates_;
};

// Saturn Action Replay / Raw Cheat normalization
struct NormalizedCheatLine {
    std::string code;
    int format = 0; // 0=raw string, 1=Action Replay 12/16-hex, 2=Raw ADDR:VAL
    uint32_t addr = 0;
    uint32_t val = 0;
    int val_bytes = 2;
};

struct CheatEntry {
    std::string name;
    std::string raw_code;
    bool enabled = true;
    std::vector<NormalizedCheatLine> lines;
};

std::vector<NormalizedCheatLine> parse_and_normalize_cheat_lines(const char* raw_code);

// Libretro dynamic core API pointers
struct LibretroCoreApi {
    void* lib_handle = nullptr;
    int core_id = -1;
    std::string lib_path;

    unsigned (*retro_api_version)(void) = nullptr;
    void (*retro_init)(void) = nullptr;
    void (*retro_deinit)(void) = nullptr;
    void (*retro_set_environment)(retro_environment_t) = nullptr;
    void (*retro_set_video_refresh)(retro_video_refresh_t) = nullptr;
    void (*retro_set_audio_sample)(retro_audio_sample_t) = nullptr;
    void (*retro_set_audio_sample_batch)(retro_audio_sample_batch_t) = nullptr;
    void (*retro_set_input_poll)(retro_input_poll_t) = nullptr;
    void (*retro_set_input_state)(retro_input_state_t) = nullptr;
    void (*retro_get_system_info)(struct retro_system_info*) = nullptr;
    void (*retro_get_system_av_info)(struct retro_system_av_info*) = nullptr;
    void (*retro_set_controller_port_device)(unsigned, unsigned) = nullptr;
    void (*retro_reset)(void) = nullptr;
    void (*retro_run)(void) = nullptr;
    size_t (*retro_serialize_size)(void) = nullptr;
    bool (*retro_serialize)(void*, size_t) = nullptr;
    bool (*retro_unserialize)(const void*, size_t) = nullptr;
    void (*retro_cheat_reset)(void) = nullptr;
    void (*retro_cheat_set)(unsigned, bool, const char*) = nullptr;
    bool (*retro_load_game)(const struct retro_game_info*) = nullptr;
    void (*retro_unload_game)(void) = nullptr;
    void* (*retro_get_memory_data)(unsigned) = nullptr;
    size_t (*retro_get_memory_size)(unsigned) = nullptr;
};

// Offscreen OpenGL / GLES3 Hardware Render Context (EGL on Android, WGL on Windows)
struct HwGlContext {
    bool active = false;
    bool is_gles = false;
    int width = 0;
    int height = 0;
    uint32_t fbo = 0;
    uint32_t color_tex = 0;
    uint32_t depth_rbo = 0;
    uint32_t pbo[2] = {0, 0};
    int pbo_index = 0;
    bool pbo_primed = false;
    size_t pbo_bytes = 0;
    bool pbo_supported = false;
    void* native_display = nullptr;
    void* native_surface = nullptr;
    void* native_context = nullptr;
    void* native_window = nullptr;
    void* gl_module = nullptr;
    std::thread::id bound_thread_id{};
    std::vector<uint8_t> readback_scratch;
};

// RetroAchievements Runtime & Hardcore helpers
struct StormRaState;
struct YmirRuntime;
StormRaState* ra_create();
void ra_destroy(StormRaState* st);
void ra_do_frame(StormRaState* st, StormSaturnContext* ctx);

StormRaState* ra_state_from_ctx(const StormSaturnContext* ctx);
std::recursive_mutex& core_mutex_from_ctx(const StormSaturnContext* ctx);
bool is_hardcore_from_ctx(const StormSaturnContext* ctx);
uint32_t ra_peek_core_memory(const StormSaturnContext* ctx, uint32_t address, uint8_t* buffer, uint32_t num_bytes);

} // namespace storm

struct StormSaturnContext {
    std::recursive_mutex core_mu;
    StormSaturnConfig cfg{};
    storm::LibretroCoreApi api{};
    storm::HwGlContext hw_gl{};
    retro_hw_render_callback hw_cb{};
    bool hw_render_requested = false;
    bool hw_context_initialized = false;

    std::mutex frame_mu;
    std::vector<uint32_t> frame_back_rgba;
    std::vector<uint32_t> frame_front_rgba;
    int frame_w = 320;
    int frame_h = 224;
    int front_w = 320;
    int front_h = 224;
    float frame_fps = 59.826f;
    float front_fps = 59.826f;
    float frame_aspect = 4.0f / 3.0f;
    float front_aspect = 4.0f / 3.0f;
    int rotation_deg = 0;
    unsigned pixel_format = RETRO_PIXEL_FORMAT_XRGB8888;
    bool frame_duped = false;
    bool suppress_video_frame = false;
    std::atomic<bool> suppress_audio_frame{false};
    std::string temp_generated_cue_path;

    storm::AudioDsp audio{};
    std::mutex audio_producer_mu;
    std::atomic<double> audio_sample_rate_atomic{44100.0};
    std::atomic<float> audio_ff_mult_atomic{1.0f};
    std::atomic<float> audio_master_vol_atomic{1.0f};
    std::atomic<int> audio_interp_mode_atomic{2};
    std::atomic<uint64_t> audio_batch_cb_count{0};
    double source_sample_rate = 44100.0;
    float fast_forward_mult = 1.0f;
    std::vector<int16_t> audio_batch_scratch;

    uint32_t pad_mask[2] = {0, 0};
    int16_t analog_lx[2] = {0, 0};
    int16_t analog_ly[2] = {0, 0};
    uint16_t analog_ltrig[2] = {0, 0};
    uint16_t analog_rtrig[2] = {0, 0};

    StormSaturnDiscInfo disc_info{};
    bool game_loaded = false;
    std::string loaded_disc_path;
    std::vector<std::string> disc_playlist;
    int disc_index = 0;
    bool support_no_game = false;
    std::string core_name;
    std::string core_version;

    retro_disk_control_callback disk_cb{};
    retro_disk_control_ext_callback disk_ext_cb{};
    bool has_disk_cb = false;
    bool has_disk_ext_cb = false;

    std::vector<retro_memory_descriptor> mem_descs;
    std::vector<std::string> advertised_var_keys;
    std::unordered_map<std::string, std::vector<std::string>> advertised_var_values;
    std::unordered_map<std::string, std::string> core_vars;
    std::string active_system_dir;
    bool vars_dirty = true;

    bool hardcore_mode = false;
    bool storm_compiler_enabled = true;
    int perf_mode = STORM_PERF_AUTO;
    int sh2_overclock_pct = 100;
    storm::StormRaState* ra = nullptr;
    storm::RewindRingBuffer rewind{};
    std::vector<uint8_t> rewind_scratch;
    storm::MemSearchSession mem_search{};
    std::vector<storm::CheatEntry> cheats;

    storm::YmirRuntime* ymir_rt = nullptr;
    bool hle_bios_active = false;
    bool wx_jit_capable = false;
    storm::StormNetplayTransport netplay{};
    storm::StormTripleBuffer<std::vector<uint32_t>> b2_triple_buf{};
};

#endif // STORM_SATURN_INTERNAL_HPP
