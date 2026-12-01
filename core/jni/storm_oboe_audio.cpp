#ifdef ANDROID

#include <oboe/Oboe.h>
#include "storm_saturn_core.h"
#include "storm_internal.hpp"
#include <algorithm>
#include <atomic>
#include <mutex>
#include <thread>

namespace storm {

class OboeAudioEngine : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
public:
    bool start(StormSaturnContext* ctx, int sample_rate = 48000) {
        std::lock_guard<std::mutex> lock(mu_);
        stop_locked();
        ctx_.store(ctx, std::memory_order_release);
        sample_rate_ = sample_rate;
        return open_and_start_locked();
    }

    void stop() {
        std::lock_guard<std::mutex> lock(mu_);
        stop_locked();
    }

    void set_paused(bool paused) {
        paused_.store(paused, std::memory_order_release);
    }

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) override {
        (void)stream;
        auto* dst = static_cast<int16_t*>(audioData);
        struct CallbackGuard {
            std::atomic<int>& cnt;
            explicit CallbackGuard(std::atomic<int>& c) : cnt(c) {
                cnt.fetch_add(1, std::memory_order_acq_rel);
            }
            ~CallbackGuard() {
                cnt.fetch_sub(1, std::memory_order_release);
            }
        } cb_guard(active_callbacks_);

        if (stopping_.load(std::memory_order_acquire) ||
            !running_.load(std::memory_order_acquire) ||
            paused_.load(std::memory_order_acquire)) {
            std::fill_n(dst, numFrames * 2, int16_t(0));
            return oboe::DataCallbackResult::Continue;
        }
        StormSaturnContext* ctx = ctx_.load(std::memory_order_acquire);
        if (!ctx) {
            std::fill_n(dst, numFrames * 2, int16_t(0));
            return oboe::DataCallbackResult::Continue;
        }
        const int got = ctx->audio.read_frames(dst, numFrames);
        if (got < numFrames) {
            std::fill(dst + got * 2, dst + numFrames * 2, int16_t(0));
        }
        return oboe::DataCallbackResult::Continue;
    }

    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override {
        (void)stream;
        (void)error;
        std::lock_guard<std::mutex> lock(mu_);
        if (stopping_.load(std::memory_order_acquire) ||
            !running_.load(std::memory_order_acquire) ||
            !ctx_.load(std::memory_order_acquire)) {
            return;
        }
        stream_.reset();
        if (!open_and_start_locked()) {
            running_.store(false, std::memory_order_release);
        }
    }

private:
    bool open_and_start_locked() {
        oboe::AudioStreamBuilder builder;
        builder.setDirection(oboe::Direction::Output)
               ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
               ->setSharingMode(oboe::SharingMode::Shared)
               ->setFormat(oboe::AudioFormat::I16)
               ->setChannelCount(oboe::ChannelCount::Stereo)
               ->setSampleRate(sample_rate_)
               ->setDataCallback(this)
               ->setErrorCallback(this);

        oboe::Result res = builder.openStream(stream_);
        if (res != oboe::Result::OK || !stream_) {
            builder.setPerformanceMode(oboe::PerformanceMode::None);
            res = builder.openStream(stream_);
            if (res != oboe::Result::OK || !stream_) return false;
        }
        const int32_t burst = stream_->getFramesPerBurst();
        if (burst > 0) {
            stream_->setBufferSizeInFrames(burst * 2);
        }
        stopping_.store(false, std::memory_order_release);
        paused_.store(false, std::memory_order_release);
        running_.store(true, std::memory_order_release);
        res = stream_->requestStart();
        if (res != oboe::Result::OK) {
            running_.store(false, std::memory_order_release);
            stopping_.store(true, std::memory_order_release);
            stream_->close();
            stream_.reset();
            return false;
        }
        return true;
    }

    void stop_locked() {
        stopping_.store(true, std::memory_order_release);
        running_.store(false, std::memory_order_release);
        if (stream_) {
            stream_->stop();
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
    std::atomic<bool> running_{false};
    std::atomic<bool> paused_{false};
    std::atomic<bool> stopping_{false};
    std::atomic<int> active_callbacks_{0};
};

static OboeAudioEngine g_oboe;

bool android_audio_start(StormSaturnContext* ctx) { return g_oboe.start(ctx, 48000); }
void android_audio_stop() { g_oboe.stop(); }
void android_audio_pause(bool paused) { g_oboe.set_paused(paused); }

} // namespace storm

#endif // ANDROID
