#ifdef ANDROID

#include <oboe/Oboe.h>
#include <android/log.h>
#include <sys/system_properties.h>
#include "storm_saturn_core.h"
#include "storm_internal.hpp"
#include "StormAudioStereoPanorama.hpp"
#include <algorithm>
#include <atomic>
#include <cctype>
#include <chrono>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#define LOGI_AUDIO(...) __android_log_print(ANDROID_LOG_INFO, "StormSaturnAudio", __VA_ARGS__)
#define LOGW_AUDIO(...) __android_log_print(ANDROID_LOG_WARN, "StormSaturnAudio", __VA_ARGS__)

namespace storm {

namespace {

std::string read_sys_prop(const char* name) {
    char buf[PROP_VALUE_MAX] = {};
    int len = __system_property_get(name, buf);
    if (len <= 0) return {};
    return std::string(buf, static_cast<size_t>(len));
}

bool contains_ci_audio(const std::string& haystack, const char* needle) {
    if (!needle || !needle[0]) return false;
    std::string h = haystack;
    std::string n(needle);
    for (char& c : h) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    for (char& c : n) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return h.find(n) != std::string::npos;
}

bool is_mediatek_device() {
    static const bool mtk = []() {
        const char* props[] = {
            "ro.board.platform",
            "ro.hardware",
            "ro.soc.manufacturer",
            "ro.mediatek.platform",
        };
        for (const char* prop : props) {
            const std::string val = read_sys_prop(prop);
            if (contains_ci_audio(val, "mt6") ||
                contains_ci_audio(val, "mt8") ||
                contains_ci_audio(val, "mediatek") ||
                contains_ci_audio(val, "dimensity") ||
                contains_ci_audio(val, "helio")) {
                return true;
            }
        }
        return false;
    }();
    return mtk;
}

bool is_mali_or_low_end_device() {
    static const bool mali_or_low = []() {
        const std::string egl = read_sys_prop("ro.hardware.egl");
        const std::string gpu = read_sys_prop("ro.board.platform");
        return contains_ci_audio(egl, "mali") ||
               contains_ci_audio(gpu, "mali") ||
               is_mediatek_device();
    }();
    return mali_or_low;
}

int latency_mode_to_ms(int latency_mode) {
    switch (latency_mode) {
        case 3: return 6;   // ULTRA_LOW_6MS
        case 4: return 12;  // SUPER_LOW_12MS
        case 0: return 12;  // LOW
        case 2: return 48;  // HIGH
        case 1:
        default: return 24; // MEDIUM
    }
}

int64_t steady_now_ms() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now().time_since_epoch()).count();
}

} // namespace

class OboeAudioEngine : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    bool start(StormSaturnContext* ctx, int sample_rate = 48000, int latency_mode = 1) {
        std::lock_guard<std::mutex> lock(mu_);
        stop_locked();
        ctx_.store(ctx, std::memory_order_release);
        sample_rate_ = (sample_rate > 8000 && sample_rate < 192000) ? sample_rate : 48000;
        latency_mode_ = std::clamp(latency_mode, 0, 4);
        underrun_guard_ = storm::audio::StormOboeUnderrunGuard{};
        callback_count_.store(0, std::memory_order_relaxed);
        if (float_scratch_.size() < 16384u * 2u) {
            float_scratch_.resize(16384u * 2u);
        }
        return open_and_start_locked();
    }

    void stop() {
        std::lock_guard<std::mutex> lock(mu_);
        stop_locked();
    }

    void set_paused(bool paused) {
        paused_.store(paused, std::memory_order_release);
    }

    void check_health() {
        const int32_t pending = pending_buf_frames_.exchange(0, std::memory_order_acq_rel);
        if (pending > 0) {
            std::lock_guard<std::mutex> lock(mu_);
            if (stream_ && running_.load(std::memory_order_acquire) && !stopping_.load(std::memory_order_acquire)) {
                const int32_t cap = stream_->getBufferCapacityInFrames();
                if (cap > 0) {
                    stream_->setBufferSizeInFrames(std::min(cap, pending));
                }
            }
        }
        if (stopping_.load(std::memory_order_acquire) ||
            !running_.load(std::memory_order_acquire) ||
            paused_.load(std::memory_order_acquire) ||
            force_opensles_.load(std::memory_order_acquire)) {
            return;
        }
        if (callback_count_.load(std::memory_order_relaxed) > 0) {
            return;
        }
        const int64_t start_ms = started_at_ms_.load(std::memory_order_relaxed);
        if (start_ms <= 0 || (steady_now_ms() - start_ms) < 450) {
            return;
        }

        std::lock_guard<std::mutex> lock(mu_);
        if (stopping_.load(std::memory_order_acquire) ||
            !running_.load(std::memory_order_acquire) ||
            paused_.load(std::memory_order_acquire) ||
            force_opensles_.load(std::memory_order_acquire) ||
            callback_count_.load(std::memory_order_relaxed) > 0 ||
            !ctx_.load(std::memory_order_acquire)) {
            return;
        }
        LOGW_AUDIO("AAudio delivered 0 callbacks in 450ms; falling back to OpenSL ES");
        force_opensles_.store(true, std::memory_order_release);
        if (stream_) {
            stream_->requestStop();
            stream_->close();
            stream_.reset();
        }
        if (!open_and_start_locked()) {
            running_.store(false, std::memory_order_release);
        }
    }

    std::atomic<int32_t> pending_buf_frames_{0};

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) override {
        callback_count_.fetch_add(1, std::memory_order_relaxed);
        if (!audioData || numFrames <= 0) {
            return oboe::DataCallbackResult::Continue;
        }
        struct CallbackGuard {
            std::atomic<int>& cnt;
            explicit CallbackGuard(std::atomic<int>& c) : cnt(c) {
                cnt.fetch_add(1, std::memory_order_acq_rel);
            }
            ~CallbackGuard() {
                cnt.fetch_sub(1, std::memory_order_release);
            }
        } cb_guard(active_callbacks_);

        const bool is_float = stream && (stream->getFormat() == oboe::AudioFormat::Float);
        const bool is_stopped = stopping_.load(std::memory_order_acquire) ||
                                !running_.load(std::memory_order_acquire) ||
                                !ctx_.load(std::memory_order_acquire);
        const bool is_paused = paused_.load(std::memory_order_acquire);
        StormSaturnContext* ctx = ctx_.load(std::memory_order_acquire);
        constexpr int kFadeFrames = 128;
        constexpr float kFadeStep = 1.0f / static_cast<float>(kFadeFrames);
        const float target_gain = is_paused ? 0.0f : 1.0f;

        if (is_float) {
            auto* fdst = static_cast<float*>(audioData);
            if (is_stopped || !ctx || (is_paused && output_gain_ <= 0.0001f)) {
                if (is_paused) output_gain_ = 0.0f;
                std::fill_n(fdst, numFrames * 2, 0.0f);
                return oboe::DataCallbackResult::Continue;
            }
            const int max_frames = static_cast<int>(float_scratch_.size() / 2u);
            const int active_frames = std::min(numFrames, max_frames);
            const int got = (active_frames > 0) ? ctx->audio.read_frames(float_scratch_.data(), active_frames) : 0;
            constexpr float kScale = 1.0f / 32768.0f;
            for (int i = 0; i < got; ++i) {
                if (output_gain_ < target_gain) {
                    output_gain_ = std::min(target_gain, output_gain_ + kFadeStep);
                } else if (output_gain_ > target_gain) {
                    output_gain_ = std::max(target_gain, output_gain_ - kFadeStep);
                }
                const float g = kScale * output_gain_;
                fdst[i * 2 + 0] = static_cast<float>(float_scratch_[static_cast<size_t>(i) * 2u + 0]) * g;
                fdst[i * 2 + 1] = static_cast<float>(float_scratch_[static_cast<size_t>(i) * 2u + 1]) * g;
            }
            if (got < numFrames) {
                if (is_paused) output_gain_ = 0.0f;
                std::fill(fdst + got * 2, fdst + numFrames * 2, 0.0f);
            }
            return oboe::DataCallbackResult::Continue;
        }

        auto* dst = static_cast<int16_t*>(audioData);
        if (is_stopped || !ctx || (is_paused && output_gain_ <= 0.0001f)) {
            if (is_paused) output_gain_ = 0.0f;
            std::fill_n(dst, numFrames * 2, int16_t(0));
            return oboe::DataCallbackResult::Continue;
        }
        const int got = ctx->audio.read_frames(dst, numFrames);
        if (output_gain_ != target_gain) {
            for (int i = 0; i < got; ++i) {
                if (output_gain_ < target_gain) {
                    output_gain_ = std::min(target_gain, output_gain_ + kFadeStep);
                } else if (output_gain_ > target_gain) {
                    output_gain_ = std::max(target_gain, output_gain_ - kFadeStep);
                }
                dst[i * 2 + 0] = static_cast<int16_t>(static_cast<float>(dst[i * 2 + 0]) * output_gain_);
                dst[i * 2 + 1] = static_cast<int16_t>(static_cast<float>(dst[i * 2 + 1]) * output_gain_);
            }
        }
        if (got < numFrames) {
            if (is_paused) output_gain_ = 0.0f;
            std::fill(dst + got * 2, dst + numFrames * 2, int16_t(0));
        }
        if (stream && (callback_count_.load(std::memory_order_relaxed) & 63ULL) == 0ULL && stream->isXRunCountSupported()) {
            const auto xruns = stream->getXRunCount();
            if (xruns) {
                const int32_t prev_bump = underrun_guard_.active_bump_bursts;
                const int32_t safe_frames = underrun_guard_.update_and_compute_frames(
                    latency_mode_to_ms(latency_mode_),
                    stream->getSampleRate(),
                    stream->getFramesPerBurst(),
                    is_mali_or_low_end_device(),
                    xruns.value()
                );
                if (underrun_guard_.active_bump_bursts > prev_bump) {
                    const int32_t cap = stream->getBufferCapacityInFrames();
                    if (cap > 0) {
                        pending_buf_frames_.store(std::min(cap, safe_frames), std::memory_order_release);
                    }
                }
            }
        }
        return oboe::DataCallbackResult::Continue;
    }

    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override {
        (void)stream;
        LOGW_AUDIO("Oboe stream error after close: %s", oboe::convertToText(error));
        std::lock_guard<std::mutex> lock(mu_);
        if (stopping_.load(std::memory_order_acquire) ||
            !running_.load(std::memory_order_acquire) ||
            !ctx_.load(std::memory_order_acquire)) {
            return;
        }
        stream_.reset();
        if (!open_and_start_locked()) {
            force_opensles_.store(true, std::memory_order_release);
            if (!open_and_start_locked()) {
                running_.store(false, std::memory_order_release);
            }
        }
    }

private:
    struct StreamAttempt {
        oboe::AudioApi api;
        oboe::PerformanceMode perf;
        int32_t sample_rate;
    };

    bool open_and_start_locked() {
        const bool mtk = is_mediatek_device();
        if (mtk) {
            // MTK AAudio MMAP paths frequently output silence; prefer standard shared path
            oboe::OboeExtensions::setMMapEnabled(false);
        }

        oboe::PerformanceMode preferred_perf = oboe::PerformanceMode::None;
        const bool want_low_latency = (latency_mode_ == 0 || latency_mode_ == 3 || latency_mode_ == 4);
        if (want_low_latency && !mtk) {
            preferred_perf = oboe::PerformanceMode::LowLatency;
        } else if (latency_mode_ == 2) {
            preferred_perf = oboe::PerformanceMode::PowerSaving;
        }

        std::vector<StreamAttempt> attempts;
        if (!force_opensles_.load(std::memory_order_acquire)) {
            attempts.push_back({ oboe::AudioApi::Unspecified, preferred_perf, sample_rate_ });
            if (preferred_perf != oboe::PerformanceMode::None) {
                attempts.push_back({ oboe::AudioApi::Unspecified, oboe::PerformanceMode::None, sample_rate_ });
            }
        }
        attempts.push_back({ oboe::AudioApi::OpenSLES, oboe::PerformanceMode::None, sample_rate_ });
        attempts.push_back({ oboe::AudioApi::OpenSLES, oboe::PerformanceMode::None, oboe::kUnspecified });

        for (const auto& att : attempts) {
            const oboe::SharingMode sharing_modes[2] = {
                (want_low_latency && att.perf == oboe::PerformanceMode::LowLatency)
                    ? oboe::SharingMode::Exclusive
                    : oboe::SharingMode::Shared,
                oboe::SharingMode::Shared
            };
            const int sharing_tries = (sharing_modes[0] != sharing_modes[1]) ? 2 : 1;
            for (int st = 0; st < sharing_tries; ++st) {
            oboe::AudioStreamBuilder builder;
            builder.setDirection(oboe::Direction::Output)
                   ->setAudioApi(att.api)
                   ->setPerformanceMode(att.perf)
                   ->setSharingMode(sharing_modes[st])
                   ->setFormat(oboe::AudioFormat::I16)
                   ->setFormatConversionAllowed(true)
                   ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
                   ->setChannelCount(oboe::ChannelCount::Stereo)
                   ->setSampleRate(att.sample_rate)
                   ->setUsage(oboe::Usage::Media)
                   ->setContentType(oboe::ContentType::Music)
                   ->setDataCallback(this)
                   ->setErrorCallback(this);

            oboe::Result res = builder.openStream(stream_);
            if (res != oboe::Result::OK || !stream_) {
                stream_.reset();
                continue;
            }
            break;
            }
            if (!stream_) continue;

            const int32_t actual_sr = stream_->getSampleRate();
            const int32_t sr_safe = (actual_sr > 0) ? actual_sr : 48000;
            const int32_t burst = std::max<int32_t>(1, stream_->getFramesPerBurst());
            const int32_t target_buf = storm::audio::storm_compute_safe_oboe_buffer_frames(
                latency_mode_to_ms(latency_mode_),
                sr_safe,
                burst,
                mtk || is_mali_or_low_end_device(),
                0
            );
            const int32_t cap = stream_->getBufferCapacityInFrames();
            if (cap > 0) {
                stream_->setBufferSizeInFrames(std::min(cap, target_buf));
            }
            if (StormSaturnContext* ctx = ctx_.load(std::memory_order_acquire)) {
                ctx->audio.set_output_sample_rate(sr_safe);
            }
            if (float_scratch_.size() < 4096u * 2u) {
                float_scratch_.resize(4096u * 2u, 0);
            }

            stopping_.store(false, std::memory_order_release);
            paused_.store(false, std::memory_order_release);
            output_gain_ = 1.0f;
            running_.store(true, std::memory_order_release);
            callback_count_.store(0, std::memory_order_relaxed);
            started_at_ms_.store(steady_now_ms(), std::memory_order_relaxed);

            const oboe::Result res = stream_->requestStart();
            if (res != oboe::Result::OK) {
                running_.store(false, std::memory_order_release);
                stopping_.store(true, std::memory_order_release);
                stream_->close();
                stream_.reset();
                continue;
            }

            LOGI_AUDIO("Started api=%s mmap=%d sr=%d fmt=%d burst=%d buf=%d/%d perf=%s mtk=%d latency=%d",
                       oboe::convertToText(stream_->getAudioApi()),
                       oboe::OboeExtensions::isMMapUsed(stream_.get()) ? 1 : 0,
                       stream_->getSampleRate(),
                       static_cast<int>(stream_->getFormat()),
                       stream_->getFramesPerBurst(),
                       stream_->getBufferSizeInFrames(),
                       stream_->getBufferCapacityInFrames(),
                       oboe::convertToText(stream_->getPerformanceMode()),
                       mtk ? 1 : 0,
                       latency_mode_);
            return true;
        }
        LOGW_AUDIO("All Oboe audio stream attempts failed");
        return false;
    }

    void stop_locked() {
        stopping_.store(true, std::memory_order_release);
        running_.store(false, std::memory_order_release);
        started_at_ms_.store(0, std::memory_order_relaxed);
        if (stream_) {
            stream_->requestStop();
            stream_->close();
            stream_.reset();
        }
        while (active_callbacks_.load(std::memory_order_acquire) > 0) {
            std::this_thread::yield();
        }
        ctx_.store(nullptr, std::memory_order_release);
    }

    std::mutex mu_;
    std::shared_ptr<oboe::AudioStream> stream_;
    std::atomic<StormSaturnContext*> ctx_{nullptr};
    int sample_rate_ = 48000;
    int latency_mode_ = 1;
    std::atomic<bool> force_opensles_{false};
    std::atomic<bool> running_{false};
    std::atomic<bool> paused_{false};
    std::atomic<bool> stopping_{false};
    std::atomic<int> active_callbacks_{0};
    std::atomic<uint64_t> callback_count_{0};
    std::atomic<int64_t> started_at_ms_{0};
    float output_gain_ = 1.0f;
    storm::audio::StormOboeUnderrunGuard underrun_guard_{};
    std::vector<int16_t> float_scratch_;
};

static OboeAudioEngine g_oboe;

bool android_audio_start(StormSaturnContext* ctx) { return g_oboe.start(ctx, 48000, 1); }
bool android_audio_start_with_latency(StormSaturnContext* ctx, int latency_mode) { return g_oboe.start(ctx, 48000, latency_mode); }
void android_audio_stop() { g_oboe.stop(); }
void android_audio_pause(bool paused) { g_oboe.set_paused(paused); }
void android_audio_check_health() { g_oboe.check_health(); }

} // namespace storm

#endif // ANDROID
