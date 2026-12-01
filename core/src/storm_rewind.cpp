#include "storm_internal.hpp"
#include "zstd.h"

#include <algorithm>
#include <cstring>

namespace storm {

RewindRingBuffer::~RewindRingBuffer() {
    stop_worker();
    if (cctx_) {
        ZSTD_freeCCtx(static_cast<ZSTD_CCtx*>(cctx_));
        cctx_ = nullptr;
    }
    if (dctx_) {
        ZSTD_freeDCtx(static_cast<ZSTD_DCtx*>(dctx_));
        dctx_ = nullptr;
    }
}

void RewindRingBuffer::ensure_worker_started_locked() {
    if (worker_started_) return;
    stop_worker_ = false;
    worker_started_ = true;
    worker_ = std::thread([this]() { worker_loop(); });
}

void RewindRingBuffer::stop_worker() {
    std::thread to_join;
    {
        std::lock_guard<std::mutex> lk(mu_);
        if (!worker_started_) return;
        stop_worker_ = true;
        has_pending_ = false;
        cv_.notify_all();
        to_join = std::move(worker_);
        worker_started_ = false;
    }
    if (to_join.joinable()) {
        to_join.join();
    }
}

void RewindRingBuffer::worker_loop() {
    std::vector<uint8_t> raw_local;
    while (true) {
        size_t max_b = 0;
        {
            std::unique_lock<std::mutex> lk(mu_);
            cv_.wait(lk, [this]() { return stop_worker_ || has_pending_; });
            if (stop_worker_) break;
            raw_local.swap(pending_raw_);
            has_pending_ = false;
            max_b = max_bytes_;
            if (!cctx_) {
                cctx_ = ZSTD_createCCtx();
            }
        }
        if (raw_local.empty()) continue;

        const size_t bound = ZSTD_compressBound(raw_local.size());
        compress_scratch_.resize(bound);
        auto* cctx = static_cast<ZSTD_CCtx*>(cctx_);
        const size_t csize = cctx
            ? ZSTD_compressCCtx(cctx, compress_scratch_.data(), bound, raw_local.data(), raw_local.size(), -2)
            : ZSTD_compress(compress_scratch_.data(), bound, raw_local.data(), raw_local.size(), 1);
        if (ZSTD_isError(csize) || csize == 0 || csize > max_b) {
            continue;
        }

        CompressedSnapshot snap;
        snap.raw_size = raw_local.size();
        snap.zstd_data.assign(compress_scratch_.data(), compress_scratch_.data() + csize);

        std::lock_guard<std::mutex> lk(mu_);
        if (!enabled_.load(std::memory_order_relaxed) || stop_worker_) continue;
        while (total_bytes_ + csize > max_bytes_ && !snapshots_.empty()) {
            total_bytes_ -= snapshots_.front().zstd_data.size();
            snapshots_.pop_front();
        }
        total_bytes_ += csize;
        snapshots_.push_back(std::move(snap));
    }
}

void RewindRingBuffer::configure(bool enabled, int buffer_mb, int interval) {
    enabled_.store(enabled, std::memory_order_relaxed);
    interval_.store(std::max(1, interval), std::memory_order_relaxed);
    const int mb = std::clamp(buffer_mb, 16, 256);
    std::lock_guard<std::mutex> lk(mu_);
    max_bytes_ = static_cast<size_t>(mb) * 1024u * 1024u;
    while (total_bytes_ > max_bytes_ && !snapshots_.empty()) {
        total_bytes_ -= snapshots_.front().zstd_data.size();
        snapshots_.pop_front();
    }
    if (!enabled) {
        snapshots_.clear();
        total_bytes_ = 0;
        has_pending_ = false;
        frame_divider_ = 0;
    }
}

void RewindRingBuffer::reset() {
    std::lock_guard<std::mutex> lk(mu_);
    snapshots_.clear();
    total_bytes_ = 0;
    has_pending_ = false;
    frame_divider_ = 0;
}

bool RewindRingBuffer::should_capture_frame() {
    if (!enabled_.load(std::memory_order_relaxed)) return false;
    const int iv = interval_.load(std::memory_order_relaxed);
    if (++frame_divider_ < iv) return false;
    frame_divider_ = 0;
    return true;
}

void RewindRingBuffer::push_state(const uint8_t* state, size_t size) {
    if (!enabled_.load(std::memory_order_relaxed) || !state || size == 0) return;
    std::unique_lock<std::mutex> lk(mu_, std::try_to_lock);
    if (!lk.owns_lock() || has_pending_) {
        return;
    }
    if (max_bytes_ == 0) {
        max_bytes_ = 64u * 1024u * 1024u;
    }
    ensure_worker_started_locked();
    pending_raw_.assign(state, state + size);
    has_pending_ = true;
    cv_.notify_one();
}

bool RewindRingBuffer::pop_state(std::vector<uint8_t>& out_state) {
    if (!enabled_.load(std::memory_order_relaxed)) return false;
    CompressedSnapshot snap;
    ZSTD_DCtx* dctx_local = nullptr;
    {
        std::lock_guard<std::mutex> lk(mu_);
        if (snapshots_.empty()) return false;
        snap = std::move(snapshots_.back());
        snapshots_.pop_back();
        total_bytes_ -= snap.zstd_data.size();
        if (!dctx_) {
            dctx_ = ZSTD_createDCtx();
        }
        dctx_local = static_cast<ZSTD_DCtx*>(dctx_);
    }

    out_state.resize(snap.raw_size);
    const size_t dsize = dctx_local
        ? ZSTD_decompressDCtx(dctx_local, out_state.data(), snap.raw_size, snap.zstd_data.data(), snap.zstd_data.size())
        : ZSTD_decompress(out_state.data(), snap.raw_size, snap.zstd_data.data(), snap.zstd_data.size());
    if (ZSTD_isError(dsize) || dsize != snap.raw_size) {
        out_state.clear();
        return false;
    }
    return true;
}

int RewindRingBuffer::available_frames() const {
    std::lock_guard<std::mutex> lk(mu_);
    return static_cast<int>(snapshots_.size());
}

} // namespace storm
