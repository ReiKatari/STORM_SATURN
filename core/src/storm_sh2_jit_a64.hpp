#pragma once

#include <array>
#include <cstddef>
#include <cstdint>
#include <unordered_map>
#include <vector>

namespace ymir {
struct Saturn;
namespace sh2 {
class SH2;
}
} // namespace ymir

namespace storm::jit {

struct Sh2JitStats {
    uint64_t blocks_compiled = 0;
    uint64_t blocks_executed = 0;
    uint64_t insns_translated = 0;
    uint64_t fallbacks = 0;
    uint64_t invalidations = 0;
    size_t code_bytes_used = 0;
    size_t code_bytes_capacity = 0;
    bool active = false;
    bool rw_dual_mode = false;
};

struct alignas(64) Sh2JitRegs {
    std::array<uint32_t, 16> r{};
    uint32_t pr = 0;
    uint32_t sr = 0;
    uint32_t gbr = 0;
    uint32_t vbr = 0;
    uint32_t mach = 0;
    uint32_t macl = 0;
    uint32_t pc = 0;
    uint32_t reserved = 0;
    void* sh2_ptr = nullptr;
    const uint8_t* const* fast_r = nullptr;
    uint8_t* const* fast_w = nullptr;
    void* helper_read8 = nullptr;
    void* helper_read16 = nullptr;
    void* helper_read32 = nullptr;
    void* helper_write8 = nullptr;
    void* helper_write16 = nullptr;
    void* helper_write32 = nullptr;
    uint64_t* page_epochs = nullptr;
};

struct Sh2CompiledBlock {
    uint64_t (*fn)(Sh2JitRegs* regs) = nullptr;
    uint32_t start_pc = 0;
    uint32_t byte_len = 0;
    uint64_t code_hash = 0;
    uint64_t code_epoch = 0;
    uint32_t code_page = 0xFFFFFFFFu;
    uint64_t lit_addr = 0;
    uint32_t lit_len = 0;
    uint64_t lit_hash = 0;
    uint64_t lit_epoch = 0;
    uint32_t lit_page = 0xFFFFFFFFu;
    uint32_t cycles = 1;
    uint16_t insn_count = 0;
    const uint8_t* host_code = nullptr;
    const uint8_t* host_lit = nullptr;
};

class Sh2JitEngine {
public:
    Sh2JitEngine();
    ~Sh2JitEngine();

    Sh2JitEngine(const Sh2JitEngine&) = delete;
    Sh2JitEngine& operator=(const Sh2JitEngine&) = delete;

    void init(ymir::Saturn& saturn, size_t cache_mb = 16);
    void set_stv_rom(const uint8_t* rom_data, size_t rom_size);
    void shutdown();

    void set_enabled(bool enabled) { enabled_ = enabled; }
    bool is_enabled() const { return enabled_ && available_; }
    void set_max_block_insns(uint16_t max_insns) {
        max_block_insns_ = (max_insns < 16u) ? 16u : (max_insns > 128u ? 128u : max_insns);
    }
    uint16_t max_block_insns() const { return max_block_insns_; }

    void flush_all();
    uint64_t run(ymir::sh2::SH2& sh2, uint64_t max_cycles);

    Sh2JitStats stats() const;

    // Exposed helper for unit tests verifying ARM64 instruction encoder & SMC dirty-page invalidation
    static uint32_t encode_a64_add_imm(uint32_t rd, uint32_t rn, uint32_t imm12);
    static uint32_t encode_a64_rev16(uint32_t rd, uint32_t rn);
    static uint32_t encode_a64_rev32(uint32_t rd, uint32_t rn);
    static uint32_t wram_phys_page(uint32_t masked_addr) noexcept;
    static bool is_block_valid(Sh2CompiledBlock& blk, uint32_t start_pc,
                               const uint64_t* page_epochs, uint64_t& invalidations_out);
    static uint64_t hash_code_bytes(const uint8_t* data, uint32_t len);

private:
    static constexpr size_t kFastPages = 32768; // 128 MiB masked address space / 4 KiB pages
    static constexpr size_t kWramPages = 512;   // 256 WRAMLow + 256 WRAMHigh physical 4 KiB pages
    static constexpr uint32_t kInvalidPhysPage = 0xFFFFFFFFu;
    static constexpr size_t kL1Slots = 65536;

    bool compile_block(uint32_t masked_pc, Sh2CompiledBlock& out_block);
    const uint8_t* resolve_read_ptr(uint32_t masked_addr) const;

    ymir::Saturn* saturn_ = nullptr;
    uint64_t* page_epochs_ = nullptr;
    std::array<uint64_t, kWramPages> fallback_page_epochs_{};
    bool enabled_ = true;
    bool available_ = false;
    bool dual_wx_ = false;
    uint16_t max_block_insns_ = 64u;

    void* exec_base_ = nullptr;
    void* rw_base_ = nullptr;
    size_t cache_bytes_ = 0;
    size_t write_offset_ = 0;

    std::vector<const uint8_t*> fast_r_;
    std::vector<uint8_t*> fast_w_;
    std::vector<Sh2CompiledBlock> l1_cache_;

    Sh2JitStats stats_{};
};

} // namespace storm::jit
