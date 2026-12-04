#pragma once

#include <algorithm>
#include <atomic>
#include <bitset>
#include <cerrno>
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <limits>
#include <mutex>
#include <vector>

#if defined(__ANDROID__) || defined(__linux__)
#include <cctype>
#include <cstring>
#include <dlfcn.h>
#include <sched.h>
#include <sys/syscall.h>
#include <unistd.h>
#endif
#ifdef __ANDROID__
#include <android/log.h>
#include <sys/system_properties.h>
#endif

namespace storm {

#if defined(__ANDROID__)

struct APerformanceHintManagerOpaque;
struct APerformanceHintSessionOpaque;

class StormAdpfAndAffinityPolicy {
public:
    static StormAdpfAndAffinityPolicy& instance() {
        static StormAdpfAndAffinityPolicy inst;
        return inst;
    }

    void update_mode(bool pin_big_cores, int64_t target_duration_ns = 16666667LL) {
        if (initialized_fast_.load(std::memory_order_acquire) &&
            big_core_active_ == pin_big_cores &&
            target_ns_ == target_duration_ns) {
            return;
        }
        std::lock_guard<std::mutex> lock(mu_);
        ensure_adpf_loaded();
        pid_t tid = static_cast<pid_t>(syscall(SYS_gettid));
        if (tid != bound_tid_ || target_duration_ns != target_ns_) {
            if (session_ && fn_closeSession_) {
                fn_closeSession_(session_);
                session_ = nullptr;
            }
            bound_tid_ = tid;
            target_ns_ = target_duration_ns;
            if (pin_big_cores && manager_ && fn_createSession_) {
                int32_t tids[1] = { static_cast<int32_t>(tid) };
                session_ = fn_createSession_(manager_, tids, 1, target_duration_ns);
            }
            apply_big_core_affinity_locked(pin_big_cores && (session_ == nullptr));
            big_core_active_ = pin_big_cores;
        } else if (big_core_active_ != pin_big_cores) {
            if (pin_big_cores && !session_ && manager_ && fn_createSession_) {
                int32_t tids[1] = { static_cast<int32_t>(tid) };
                session_ = fn_createSession_(manager_, tids, 1, target_duration_ns);
            } else if (!pin_big_cores && session_ && fn_closeSession_) {
                fn_closeSession_(session_);
                session_ = nullptr;
            }
            apply_big_core_affinity_locked(pin_big_cores && (session_ == nullptr));
            big_core_active_ = pin_big_cores;
        }
        initialized_fast_.store(true, std::memory_order_release);
    }

    void report_work_duration(int64_t actual_ns) {
        if (actual_ns <= 0) return;
        std::lock_guard<std::mutex> lock(mu_);
        if (session_ && fn_reportActualWorkDuration_) {
            fn_reportActualWorkDuration_(session_, actual_ns);
        }
    }

    void shutdown() {
        std::lock_guard<std::mutex> lock(mu_);
        initialized_fast_.store(false, std::memory_order_release);
        if (session_ && fn_closeSession_) {
            fn_closeSession_(session_);
            session_ = nullptr;
        }
        if (affinity_changed_ && has_baseline_) {
            sched_setaffinity(0, sizeof(baseline_set_), &baseline_set_);
            affinity_changed_ = false;
        }
        bound_tid_ = 0;
        big_core_active_ = false;
    }

private:
    static bool is_mediatek_soc() {
        static const bool mtk = []() {
            const char* props[] = {
                "ro.board.platform",
                "ro.hardware",
                "ro.soc.manufacturer",
                "ro.mediatek.platform",
            };
            for (const char* prop : props) {
                char buf[PROP_VALUE_MAX] = {};
                if (__system_property_get(prop, buf) <= 0) continue;
                for (char* p = buf; *p; ++p) {
                    *p = static_cast<char>(std::tolower(static_cast<unsigned char>(*p)));
                }
                if (std::strstr(buf, "mt6") ||
                    std::strstr(buf, "mt8") ||
                    std::strstr(buf, "mediatek") ||
                    std::strstr(buf, "dimensity") ||
                    std::strstr(buf, "helio")) {
                    return true;
                }
            }
            return false;
        }();
        return mtk;
    }
    using PFN_getManager = APerformanceHintManagerOpaque* (*)();
    using PFN_createSession = APerformanceHintSessionOpaque* (*)(APerformanceHintManagerOpaque*, const int32_t*, size_t, int64_t);
    using PFN_closeSession = void (*)(APerformanceHintSessionOpaque*);
    using PFN_reportActualWorkDuration = int (*)(APerformanceHintSessionOpaque*, int64_t);
    using PFN_updateTargetWorkDuration = int (*)(APerformanceHintSessionOpaque*, int64_t);

    void ensure_adpf_loaded() {
        if (adpf_probed_) return;
        adpf_probed_ = true;
        void* lib = dlopen("libandroid.so", RTLD_NOW | RTLD_LOCAL);
        if (!lib) return;
        fn_getManager_ = reinterpret_cast<PFN_getManager>(dlsym(lib, "APerformanceHint_getManager"));
        fn_createSession_ = reinterpret_cast<PFN_createSession>(dlsym(lib, "APerformanceHint_createSession"));
        fn_closeSession_ = reinterpret_cast<PFN_closeSession>(dlsym(lib, "APerformanceHint_closeSession"));
        fn_reportActualWorkDuration_ = reinterpret_cast<PFN_reportActualWorkDuration>(dlsym(lib, "APerformanceHint_reportActualWorkDuration"));
        fn_updateTargetWorkDuration_ = reinterpret_cast<PFN_updateTargetWorkDuration>(dlsym(lib, "APerformanceHint_updateTargetWorkDuration"));
        if (!fn_getManager_ || !fn_createSession_ || !fn_closeSession_ || !fn_reportActualWorkDuration_) {
            fn_getManager_ = nullptr;
            return;
        }
        manager_ = fn_getManager_();
    }

    static bool read_cpu_capacity(size_t cpu, uint32_t& out_cap) {
        static constexpr const char* kPaths[] = {
            "/sys/devices/system/cpu/cpu%zu/cpu_capacity",
            "/sys/devices/system/cpu/cpu%zu/cpufreq/cpuinfo_max_freq",
            "/sys/devices/system/cpu/cpu%zu/cpufreq/scaling_max_freq",
        };
        for (const char* fmt : kPaths) {
            char path[128];
            std::snprintf(path, sizeof(path), fmt, cpu);
            FILE* f = std::fopen(path, "r");
            if (!f) continue;
            unsigned long val = 0;
            int n = std::fscanf(f, "%lu", &val);
            std::fclose(f);
            if (n == 1 && val > 0 && val <= std::numeric_limits<uint32_t>::max()) {
                out_cap = static_cast<uint32_t>(val);
                return true;
            }
        }
        return false;
    }

    void apply_big_core_affinity_locked(bool pin_big) {
        if (!pin_big || is_mediatek_soc()) {
            if (affinity_changed_ && has_baseline_) {
                sched_setaffinity(0, sizeof(baseline_set_), &baseline_set_);
                affinity_changed_ = false;
            }
            return;
        }
        if (!has_baseline_) {
            CPU_ZERO(&baseline_set_);
            if (sched_getaffinity(0, sizeof(baseline_set_), &baseline_set_) != 0) {
                return;
            }
            has_baseline_ = true;
        }
        uint32_t caps[CPU_SETSIZE]{};
        uint32_t min_cap = std::numeric_limits<uint32_t>::max();
        int valid_count = 0;
        for (size_t cpu = 0; cpu < CPU_SETSIZE; ++cpu) {
            if (!CPU_ISSET(cpu, &baseline_set_)) continue;
            if (!read_cpu_capacity(cpu, caps[cpu])) return;
            min_cap = std::min(min_cap, caps[cpu]);
            ++valid_count;
        }
        if (valid_count <= 1) return;

        cpu_set_t big_set;
        CPU_ZERO(&big_set);
        int big_count = 0;
        for (size_t cpu = 0; cpu < CPU_SETSIZE; ++cpu) {
            if (CPU_ISSET(cpu, &baseline_set_) && caps[cpu] > min_cap) {
                CPU_SET(cpu, &big_set);
                ++big_count;
            }
        }
        // Never trap emu + child VDP/SCSP worker threads on 2-big-core clusters
        if (big_count <= 2) {
            if (affinity_changed_ && has_baseline_) {
                sched_setaffinity(0, sizeof(baseline_set_), &baseline_set_);
                affinity_changed_ = false;
            }
            return;
        }
        if (sched_setaffinity(0, sizeof(big_set), &big_set) == 0) {
            affinity_changed_ = true;
        }
    }

    std::mutex mu_;
    std::atomic<bool> initialized_fast_{false};
    bool adpf_probed_ = false;
    PFN_getManager fn_getManager_ = nullptr;
    PFN_createSession fn_createSession_ = nullptr;
    PFN_closeSession fn_closeSession_ = nullptr;
    PFN_reportActualWorkDuration fn_reportActualWorkDuration_ = nullptr;
    PFN_updateTargetWorkDuration fn_updateTargetWorkDuration_ = nullptr;
    APerformanceHintManagerOpaque* manager_ = nullptr;
    APerformanceHintSessionOpaque* session_ = nullptr;
    pid_t bound_tid_ = 0;
    int64_t target_ns_ = 16666667LL;
    bool big_core_active_ = false;
    bool has_baseline_ = false;
    bool affinity_changed_ = false;
    cpu_set_t baseline_set_{};
};

inline void perf_begin_frame(bool pin_big_cores, int64_t target_ns = 16666667LL) {
    StormAdpfAndAffinityPolicy::instance().update_mode(pin_big_cores, target_ns);
}

inline void perf_end_frame(int64_t elapsed_ns) {
    StormAdpfAndAffinityPolicy::instance().report_work_duration(elapsed_ns);
}

inline void perf_shutdown() {
    StormAdpfAndAffinityPolicy::instance().shutdown();
}

#else

inline void perf_begin_frame(bool, int64_t = 16666667LL) {}
inline void perf_end_frame(int64_t) {}
inline void perf_shutdown() {}

#endif

} // namespace storm
