#if defined(__ARM_NEON) || defined(__aarch64__)
#include <arm_neon.h>
#define STORM_REWIND_NEON 1
#elif defined(_M_X64) || defined(__x86_64__) || defined(__SSE2__)
#include <emmintrin.h>
#define STORM_REWIND_SSE2 1
#endif
#include "storm_internal.hpp"
#include "zstd.h"

#include <algorithm>
#include <cstring>


namespace {
// E314: SIMD-accelerated 64-byte rewind segment XOR/diff check
bool diff_segment_64(const uint8_t* a, const uint8_t* b, size_t n, uint8_t* dst, bool use_simd) {
    bool changed = false;
    size_t i = 0;
#if defined(STORM_REWIND_NEON)
    if (use_simd) {
        for (; i + 16 <= n; i += 16) {
            const uint8x16_t d = veorq_u8(vld1q_u8(a + i), vld1q_u8(b + i));
            if (dst) vst1q_u8(dst + i, d);
            uint64x2_t d64 = vreinterpretq_u64_u8(d);
            if ((vgetq_lane_u64(d64, 0) | vgetq_lane_u64(d64, 1)) != 0) changed = true;
        }
    }
#elif defined(STORM_REWIND_SSE2)
    if (use_simd) {
        for (; i + 16 <= n; i += 16) {
            const __m128i d = _mm_xor_si128(
                _mm_loadu_si128(reinterpret_cast<const __m128i*>(a + i)),
                _mm_loadu_si128(reinterpret_cast<const __m128i*>(b + i))
            );
            if (dst) _mm_storeu_si128(reinterpret_cast<__m128i*>(dst + i), d);
            if (_mm_movemask_epi8(_mm_cmpeq_epi8(d, _mm_setzero_si128())) != 0xFFFF) changed = true;
        }
    }
#else
    (void)use_simd;
#endif
    for (; i < n; ++i) {
        const uint8_t d = static_cast<uint8_t>(a[i] ^ b[i]);
        if (dst) dst[i] = d;
        if (d != 0) changed = true;
    }
    return changed;
}
} // namespace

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

void RewindRingBuffer::recycle_zstd_locked(std::vector<uint8_t>& buf) {
    buf.clear();
    if (buf.capacity() > 0 && free_zstd_pool_.size() < 32u) {
        free_zstd_pool_.push_back(std::move(buf));
    }
}

void RewindRingBuffer::worker_loop() {
    std::vector<uint8_t> raw_local;
    std::vector<uint8_t> zstd_buf;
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
            if (zstd_buf.capacity() == 0 && !free_zstd_pool_.empty()) {
                zstd_buf = std::move(free_zstd_pool_.back());
                free_zstd_pool_.pop_back();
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

        zstd_buf.assign(compress_scratch_.data(), compress_scratch_.data() + csize);
        CompressedSnapshot snap;
        snap.raw_size = raw_local.size();
        snap.zstd_data.swap(zstd_buf);

        std::lock_guard<std::mutex> lk(mu_);
        if (!enabled_.load(std::memory_order_relaxed) || stop_worker_) {
            recycle_zstd_locked(snap.zstd_data);
            continue;
        }
        while (total_bytes_ + csize > max_bytes_ && !snapshots_.empty()) {
            total_bytes_ -= snapshots_.front().zstd_data.size();
            recycle_zstd_locked(snapshots_.front().zstd_data);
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
        recycle_zstd_locked(snapshots_.front().zstd_data);
        snapshots_.pop_front();
    }
    if (!enabled) {
        for (auto& s : snapshots_) {
            recycle_zstd_locked(s.zstd_data);
        }
        snapshots_.clear();
        total_bytes_ = 0;
        has_pending_ = false;
        frame_divider_ = 0;
    }
}

void RewindRingBuffer::reset() {
    std::lock_guard<std::mutex> lk(mu_);
    for (auto& s : snapshots_) {
        recycle_zstd_locked(s.zstd_data);
    }
    snapshots_.clear();
    total_bytes_ = 0;
    has_pending_ = false;
    frame_divider_ = 0;
}

bool RewindRingBuffer::should_capture_frame() {
    if (!enabled_.load(std::memory_order_relaxed)) return false;
    const int iv = interval_.load(std::memory_order_relaxed);
    if (++frame_divider_ < iv) return false;
    std::unique_lock<std::mutex> lk(mu_, std::try_to_lock);
    if (!lk.owns_lock() || has_pending_) {
        // Worker still compressing previous snapshot: avoid wasting 3.5 MiB serialization on emuThread (SAT-024)
        return false;
    }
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

void RewindRingBuffer::push_state(std::vector<uint8_t>& state_buf) {
    if (!enabled_.load(std::memory_order_relaxed) || state_buf.empty()) return;
    std::unique_lock<std::mutex> lk(mu_, std::try_to_lock);
    if (!lk.owns_lock() || has_pending_) {
        return;
    }
    if (max_bytes_ == 0) {
        max_bytes_ = 64u * 1024u * 1024u;
    }
    ensure_worker_started_locked();
    pending_raw_.swap(state_buf);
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
    {
        std::lock_guard<std::mutex> lk(mu_);
        recycle_zstd_locked(snap.zstd_data);
    }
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
