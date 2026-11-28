#include "storm_internal.hpp"
#include "zstd.h"

#include <algorithm>
#include <cstring>

namespace storm {

void RewindRingBuffer::configure(bool enabled, int buffer_mb, int interval) {
    enabled_ = enabled;
    interval_ = std::max(1, interval);
    int mb = std::clamp(buffer_mb, 16, 256);
    max_bytes_ = static_cast<size_t>(mb) * 1024u * 1024u;
    while (total_bytes_ > max_bytes_ && !snapshots_.empty()) {
        total_bytes_ -= snapshots_.front().zstd_data.size();
        snapshots_.pop_front();
    }
    if (!enabled_) {
        reset();
    }
}

void RewindRingBuffer::reset() {
    snapshots_.clear();
    total_bytes_ = 0;
    frame_divider_ = 0;
}

bool RewindRingBuffer::should_capture_frame() {
    if (!enabled_) return false;
    if (++frame_divider_ < interval_) return false;
    frame_divider_ = 0;
    return true;
}

void RewindRingBuffer::push_state(const uint8_t* state, size_t size) {
    if (!enabled_ || !state || size == 0) return;
    if (max_bytes_ == 0) configure(true, 64, interval_);

    size_t bound = ZSTD_compressBound(size);
    CompressedSnapshot snap;
    snap.raw_size = size;
    snap.zstd_data.resize(bound);

    size_t csize = ZSTD_compress(snap.zstd_data.data(), bound, state, size, 1);
    if (ZSTD_isError(csize) || csize == 0) {
        return;
    }
    snap.zstd_data.resize(csize);
    snap.zstd_data.shrink_to_fit();

    if (csize > max_bytes_) {
        return;
    }

    while (total_bytes_ + csize > max_bytes_ && !snapshots_.empty()) {
        total_bytes_ -= snapshots_.front().zstd_data.size();
        snapshots_.pop_front();
    }

    total_bytes_ += csize;
    snapshots_.push_back(std::move(snap));
}

bool RewindRingBuffer::pop_state(std::vector<uint8_t>& out_state) {
    if (!enabled_ || snapshots_.empty()) return false;

    CompressedSnapshot snap = std::move(snapshots_.back());
    snapshots_.pop_back();
    total_bytes_ -= snap.zstd_data.size();

    out_state.resize(snap.raw_size);
    size_t dsize = ZSTD_decompress(out_state.data(), snap.raw_size,
                                   snap.zstd_data.data(), snap.zstd_data.size());
    if (ZSTD_isError(dsize) || dsize != snap.raw_size) {
        out_state.clear();
        return false;
    }
    return true;
}

} // namespace storm
