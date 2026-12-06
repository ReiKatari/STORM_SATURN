#include "storm_hle_bios.hpp"

#include <ymir/hw/cart/cart_impl_bup.hpp>
#include <ymir/hw/sh2/sh2.hpp>
#include <ymir/media/saturn_header.hpp>
#include <ymir/sys/backup_ram_defs.hpp>
#include <ymir/sys/saturn.hpp>
#include <ymir/util/data_ops.hpp>

#include <algorithm>
#include <array>
#include <cstring>
#include <string>
#include <vector>

namespace storm::hle {
namespace {

enum HleSvcId : uint32_t {
    SVC_SYS_SETUINT = 0,
    SVC_SYS_GETUINT = 1,
    SVC_SYS_SETSCUIM = 2,
    SVC_SYS_CHGSCUIM = 3,
    SVC_SYS_GETSCUIM = 4,
    SVC_SYS_CHGSYSCK = 5,
    SVC_SYS_GETSYSCK = 6,
    SVC_SYS_CHGMOD = 7,
    SVC_SYS_TASSEM = 8,
    SVC_SYS_CLRSEM = 9,
    SVC_SYS_EXECDMP = 10,
    SVC_SYS_SETVINT = 11,
    SVC_BUP_INIT = 16,
    SVC_BUP_SELPART = 17,
    SVC_BUP_FORMAT = 18,
    SVC_BUP_STAT = 19,
    SVC_BUP_WRITE = 20,
    SVC_BUP_READ = 21,
    SVC_BUP_DELETE = 22,
    SVC_BUP_DIR = 23,
    SVC_BUP_VERIFY = 24,
    SVC_BUP_GETDATE = 25,
    SVC_BUP_SETDATE = 26,
};

constexpr uint32_t stub_addr(uint32_t id) {
    return kHleStubBaseAddr + id * kHleStubStride;
}

uint32_t g_hle_scu_imask = 0xFFFFFFFFu;
uint32_t g_hle_semaphores = 0u;
uint32_t g_hle_bup_work_ptr = 0u;
uint16_t g_hle_bup_dev = 0u;

inline void wram_write32(ymir::Saturn& s, uint32_t addr, uint32_t val) {
    s.mainBus.Poke<uint32_t>(addr & 0x07FFFFFFu, val);
}

inline void wram_write16(ymir::Saturn& s, uint32_t addr, uint16_t val) {
    s.mainBus.Poke<uint16_t>(addr & 0x07FFFFFFu, val);
}

inline void wram_write8(ymir::Saturn& s, uint32_t addr, uint8_t val) {
    s.mainBus.Poke<uint8_t>(addr & 0x07FFFFFFu, val);
}

inline uint32_t wram_read32(ymir::Saturn& s, uint32_t addr) {
    return s.mainBus.Peek<uint32_t>(addr & 0x07FFFFFFu);
}

inline uint16_t wram_read16(ymir::Saturn& s, uint32_t addr) {
    return s.mainBus.Peek<uint16_t>(addr & 0x07FFFFFFu);
}

inline uint8_t wram_read8(ymir::Saturn& s, uint32_t addr) {
    return s.mainBus.Peek<uint8_t>(addr & 0x07FFFFFFu);
}

std::string read_cstr(ymir::Saturn& s, uint32_t addr, size_t max_len) {
    std::string out;
    out.reserve(max_len);
    for (size_t i = 0; i < max_len; ++i) {
        const uint8_t c = wram_read8(s, addr + static_cast<uint32_t>(i));
        if (c == 0) break;
        out.push_back(static_cast<char>(c));
    }
    return out;
}

ymir::bup::IBackupMemory* active_bup_mem(ymir::Saturn& s, uint32_t dev) {
    if (dev == 1) {
        auto& cart = s.SCU.GetCartridge();
        if (cart.GetType() == ymir::cart::CartType::BackupMemory) {
            return &static_cast<ymir::cart::BackupMemoryCartridge&>(cart).GetBackupMemory();
        }
        return nullptr;
    }
    return &s.mem.GetInternalBackupRAM();
}

void setup_system_vectors(ymir::Saturn& s) {
    g_hle_scu_imask = 0xFFFFFFFFu;
    g_hle_semaphores = 0u;
    g_hle_bup_work_ptr = 0u;
    g_hle_bup_dev = 0u;

    // Default VBR vector table at 0x06000000..0x060001FF pointing to safe RTE handler
    for (uint32_t off = 0; off < 0x200u; off += 4u) {
        wram_write32(s, 0x06000000u + off, kHleIrqDefaultPc);
    }
    // Zero BIOS system variable block 0x06000200..0x060003FF
    for (uint32_t off = 0x200u; off < 0x400u; off += 4u) {
        wram_write32(s, 0x06000000u + off, 0u);
    }

    // Standard Sega Saturn High WRAM SYS_* vectors (used by official SGL/SBL libraries)
    wram_write32(s, 0x0600029Cu, stub_addr(SVC_SYS_CHGMOD));
    wram_write32(s, 0x06000300u, stub_addr(SVC_SYS_SETUINT));
    wram_write32(s, 0x06000304u, stub_addr(SVC_SYS_GETUINT));
    wram_write32(s, 0x06000308u, stub_addr(SVC_SYS_SETSCUIM));
    wram_write32(s, 0x06000310u, stub_addr(SVC_SYS_CHGSCUIM));
    wram_write32(s, 0x06000314u, stub_addr(SVC_SYS_GETSCUIM));
    wram_write32(s, 0x06000318u, stub_addr(SVC_SYS_GETSCUIM));
    wram_write32(s, 0x06000320u, stub_addr(SVC_SYS_CHGSYSCK));
    wram_write32(s, 0x06000324u, stub_addr(SVC_SYS_GETSYSCK));
    wram_write32(s, 0x06000334u, stub_addr(SVC_SYS_CHGMOD));
    wram_write32(s, 0x06000338u, stub_addr(SVC_SYS_TASSEM));
    wram_write32(s, 0x0600033Cu, stub_addr(SVC_SYS_CLRSEM));
    wram_write32(s, 0x06000340u, stub_addr(SVC_SYS_SETVINT));
    wram_write32(s, 0x06000348u, g_hle_scu_imask);
    wram_write32(s, 0x06000350u, stub_addr(SVC_BUP_INIT));
    wram_write32(s, 0x06000354u, kHleBupTableAddr);
    wram_write32(s, 0x06000358u, kHleBupTableAddr);

    // Ensure internal backup RAM is formatted if blank
    auto& bup = s.mem.GetInternalBackupRAM();
    if (!bup.IsHeaderValid()) {
        bup.Format();
    }
}

uint32_t read_u32_le(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) | (static_cast<uint32_t>(p[1]) << 8u) |
           (static_cast<uint32_t>(p[2]) << 16u) | (static_cast<uint32_t>(p[3]) << 24u);
}

void write_saturn_ram_bytes(ymir::Saturn& s, uint32_t saturn_addr, const uint8_t* data, size_t size) {
    for (size_t i = 0; i < size; ++i) {
        wram_write8(s, saturn_addr + static_cast<uint32_t>(i), data[i]);
    }
}

bool load_iso_first_boot_file(ymir::Saturn& s, uint32_t load_addr, uint32_t expected_size) {
    auto& cdif = s.GetCDInterface();
    if (!cdif.HasDisc()) return false;

    std::array<uint8_t, 2048> pvd{};
    if (!cdif.ReadSectorUserData(166u, pvd)) {
        return false;
    }
    if (pvd[0] != 1u || std::memcmp(&pvd[1], "CD001", 5) != 0) {
        return false;
    }

    const uint32_t root_lba = read_u32_le(&pvd[156 + 2]);
    const uint32_t root_size = read_u32_le(&pvd[156 + 10]);
    if (root_size == 0 || root_lba >= 300000u) return false;

    const uint32_t root_sectors = std::min<uint32_t>((root_size + 2047u) / 2048u, 16u);
    uint32_t boot_lba = 0;
    uint32_t boot_size = 0;
    int best_score = -10000;

    for (uint32_t sec = 0; sec < root_sectors; ++sec) {
        std::array<uint8_t, 2048> dir{};
        if (!cdif.ReadSectorUserData(150u + root_lba + sec, dir)) break;
        size_t pos = 0;
        while (pos < 2048u) {
            const uint8_t rec_len = dir[pos];
            if (rec_len == 0) break;
            if (pos + rec_len > 2048u) break;
            const uint8_t flags = dir[pos + 25];
            const uint8_t name_len = dir[pos + 32];
            const bool is_dir = (flags & 0x02u) != 0;
            if (!is_dir && name_len > 0 && pos + 33u + name_len <= pos + rec_len) {
                const uint8_t first_ch = dir[pos + 33];
                if (first_ch != 0 && first_ch != 1) {
                    std::string uname;
                    uname.reserve(name_len);
                    for (uint8_t ni = 0; ni < name_len; ++ni) {
                        const char ch = static_cast<char>(std::toupper(static_cast<unsigned char>(dir[pos + 33u + ni])));
                        if (ch == ';') break;
                        uname.push_back(ch);
                    }
                    const uint32_t cand_lba = read_u32_le(&dir[pos + 2]);
                    const uint32_t cand_size = read_u32_le(&dir[pos + 10]);
                    if (cand_lba > 0 && cand_size > 0) {
                        const bool is_txt = (uname.size() >= 4u && uname.compare(uname.size() - 4u, 4u, ".TXT") == 0);
                        const bool is_ip_bin = (uname == "IP.BIN" || uname == "SYS_AREA.BIN");
                        if (!is_txt && !is_ip_bin) {
                            int score = 0;
                            if (expected_size >= 256u && cand_size == expected_size) score += 100;
                            if (uname == "0" || uname == "0.BIN" || uname == "1ST_READ.BIN" ||
                                uname == "BOOT.BIN" || uname == "MAIN.BIN" || uname == "START.BIN") {
                                score += 80;
                            } else if ((uname.size() >= 4u && uname.compare(uname.size() - 4u, 4u, ".BIN") == 0) ||
                                       (uname.size() >= 4u && uname.compare(uname.size() - 4u, 4u, ".PRG") == 0)) {
                                score += 40;
                            }
                            if (!uname.empty() && uname[0] == '0') score += 20;
                            if (cand_size >= 256u) score += 10;
                            if (score > best_score || (score == best_score && cand_lba < boot_lba)) {
                                best_score = score;
                                boot_lba = cand_lba;
                                boot_size = cand_size;
                            }
                        }
                    }
                }
            }
            pos += rec_len;
        }
    }

    if (boot_lba == 0 || boot_size == 0) return false;
    const uint32_t bytes_to_load = (expected_size > 0 && expected_size < boot_size) ? expected_size : boot_size;
    const uint32_t sectors_to_load = (bytes_to_load + 2047u) / 2048u;
    std::array<uint8_t, 2048> sector{};
    uint32_t remaining = bytes_to_load;
    uint32_t dst = load_addr;
    for (uint32_t i = 0; i < sectors_to_load && remaining > 0; ++i) {
        if (!cdif.ReadSectorUserData(150u + boot_lba + i, sector)) {
            return i > 0;
        }
        const uint32_t chunk = std::min<uint32_t>(2048u, remaining);
        write_saturn_ram_bytes(s, dst, sector.data(), chunk);
        dst += chunk;
        remaining -= chunk;
    }
    return true;
}

} // namespace

void install_hle_ipl(ymir::Saturn& saturn) {
    std::array<uint8_t, ymir::sys::kIPLSize> ipl{};
    ipl.fill(0);

    // Master & Slave Reset vector table
    ::util::WriteBE<uint32_t>(&ipl[0x000u], kHleResetPc);
    ::util::WriteBE<uint32_t>(&ipl[0x004u], 0x06008000u);
    ::util::WriteBE<uint32_t>(&ipl[0x008u], kHleResetPc);
    ::util::WriteBE<uint32_t>(&ipl[0x00Cu], 0x06008000u);

    // Default safe RTE interrupt handler at kHleIrqDefaultPc (0x280)
    ::util::WriteBE<uint16_t>(&ipl[kHleIrqDefaultPc + 0u], 0x002Bu); // RTE
    ::util::WriteBE<uint16_t>(&ipl[kHleIrqDefaultPc + 2u], 0x0009u); // NOP

    // Reset sleep-forever loop after Reset stub (in case Slave SH-2 hits IPL)
    ::util::WriteBE<uint16_t>(&ipl[kHleResetPc + 0u], 0x001Bu); // SLEEP
    ::util::WriteBE<uint16_t>(&ipl[kHleResetPc + 2u], 0xAFFDu); // BRA self
    ::util::WriteBE<uint16_t>(&ipl[kHleResetPc + 4u], 0x0009u); // NOP

    // Point all other vector slots to RTE
    for (uint32_t addr = 0x010u; addr < 0x200u; addr += 4u) {
        ::util::WriteBE<uint32_t>(&ipl[addr], kHleIrqDefaultPc);
    }

    // Fill HLE service stubs [0x400..] with RTS; NOP fallback
    for (uint32_t i = 0; i < kHleStubMaxCount; ++i) {
        const uint32_t a = stub_addr(i);
        ::util::WriteBE<uint16_t>(&ipl[a + 0u], 0x000Bu); // RTS
        ::util::WriteBE<uint16_t>(&ipl[a + 2u], 0x0009u); // NOP
    }

    // BUP_VECTOR table at kHleBupTableAddr (11 standard pointers spaced by 4 bytes)
    for (uint32_t i = 0; i < 11u; ++i) {
        ::util::WriteBE<uint32_t>(&ipl[kHleBupTableAddr + i * 4u], stub_addr(SVC_BUP_INIT + i));
    }

    saturn.LoadIPL(ipl);
}

bool boot_disc_hle(ymir::Saturn& saturn) {
    setup_system_vectors(saturn);

    auto& cdif = saturn.GetCDInterface();
    if (!cdif.HasDisc()) {
        return false;
    }

    // Read IP.BIN (sectors FAD 150..165, up to 32 KiB)
    std::vector<uint8_t> ip_bin(16u * 2048u, 0);
    for (uint32_t i = 0; i < 16u; ++i) {
        std::array<uint8_t, 2048> sec{};
        if (!cdif.ReadSectorUserData(150u + i, sec)) {
            if (i == 0) return false;
            break;
        }
        std::memcpy(&ip_bin[i * 2048u], sec.data(), 2048u);
    }

    ymir::media::SaturnHeader header{};
    if (!header.ReadFrom(ip_bin) || !header.IsValid()) {
        return false;
    }

    const uint32_t ip_copy = std::clamp<uint32_t>(header.ipSize, 0x1000u, static_cast<uint32_t>(ip_bin.size()));
    write_saturn_ram_bytes(saturn, 0x06002000u, ip_bin.data(), ip_copy);

    uint32_t entry_pc = header.firstReadAddress;
    if (entry_pc < 0x00200000u || entry_pc > 0x060FFFF0u) {
        entry_pc = 0x06004000u;
    }

    load_iso_first_boot_file(saturn, entry_pc, header.firstReadSize);

    // Initialize Master SH-2 state ready to execute game entry
    auto& probe = saturn.masterSH2.GetProbe();
    probe.PC() = entry_pc;
    probe.PR() = 0x00000280u;
    probe.R(15) = 0x06008000u;
    probe.VBR() = 0x06000000u;
    probe.SR().u32 = 0x000000F0u;
    probe.RefillPipeline();
    return true;
}

bool intercept_hle_pc(ymir::Saturn& saturn, ymir::sh2::SH2& cpu, uint32_t pc) {
    auto& probe = cpu.GetProbe();
    const uint32_t masked_pc = pc & 0x07FFFFFFu;
    if (masked_pc == kHleResetPc) {
        if (cpu.IsMaster()) {
            if (boot_disc_hle(saturn)) {
                return true;
            }
        }
        probe.PC() = kHleResetPc;
        probe.RefillPipeline();
        return false; // Let SLEEP loop execute if no disc or Slave SH-2 reset
    }

    if (masked_pc < kHleStubBaseAddr || masked_pc >= kHleStubBaseAddr + kHleStubMaxCount * kHleStubStride) {
        return false;
    }

    const uint32_t svc_id = (masked_pc - kHleStubBaseAddr) / kHleStubStride;
    switch (svc_id) {
    case SVC_SYS_SETUINT: {
        const uint32_t vec_num = probe.R(4) & 0xFFu;
        const uint32_t handler = probe.R(5);
        wram_write32(saturn, 0x06000000u + vec_num * 4u, handler);
        probe.R(0) = 0;
        break;
    }
    case SVC_SYS_GETUINT: {
        const uint32_t vec_num = probe.R(4) & 0xFFu;
        probe.R(0) = wram_read32(saturn, 0x06000000u + vec_num * 4u);
        break;
    }
    case SVC_SYS_SETSCUIM: {
        g_hle_scu_imask = probe.R(4);
        wram_write32(saturn, 0x06000348u, g_hle_scu_imask);
        saturn.mainBus.Write<uint32_t>(0x25FE00A0u, g_hle_scu_imask);
        probe.R(0) = 0;
        break;
    }
    case SVC_SYS_CHGSCUIM: {
        g_hle_scu_imask = (g_hle_scu_imask & probe.R(4)) | probe.R(5);
        wram_write32(saturn, 0x06000348u, g_hle_scu_imask);
        saturn.mainBus.Write<uint32_t>(0x25FE00A0u, g_hle_scu_imask);
        probe.R(0) = 0;
        break;
    }
    case SVC_SYS_GETSCUIM:
        probe.R(0) = g_hle_scu_imask;
        break;
    case SVC_SYS_CHGSYSCK: {
        const uint32_t clk = probe.R(4);
        saturn.SetClockSpeed((clk & 1u) ? ymir::sys::ClockSpeed::_352 : ymir::sys::ClockSpeed::_320);
        probe.R(0) = 0;
        break;
    }
    case SVC_SYS_GETSYSCK:
        probe.R(0) = (saturn.GetClockSpeed() == ymir::sys::ClockSpeed::_352) ? 1u : 0u;
        break;
    case SVC_SYS_TASSEM: {
        const uint32_t sem = probe.R(4) & 31u;
        const uint32_t bit = 1u << sem;
        const bool already_set = (g_hle_semaphores & bit) != 0;
        g_hle_semaphores |= bit;
        probe.R(0) = already_set ? 0u : 1u;
        break;
    }
    case SVC_SYS_CLRSEM: {
        const uint32_t sem = probe.R(4) & 31u;
        g_hle_semaphores &= ~(1u << sem);
        probe.R(0) = 0;
        break;
    }
    case SVC_BUP_INIT: {
        g_hle_bup_work_ptr = probe.R(4);
        const uint32_t lib_ptr = probe.R(5);
        const uint32_t cfg_out = probe.R(6);
        if (lib_ptr != 0) {
            for (uint32_t i = 0; i < 11u; ++i) {
                wram_write32(saturn, lib_ptr + i * 4u, stub_addr(SVC_BUP_INIT + i));
            }
        }
        if (cfg_out != 0) {
            wram_write16(saturn, cfg_out + 0u, 1u);
            wram_write16(saturn, cfg_out + 2u, 1u);
            const bool has_cart_bup = active_bup_mem(saturn, 1u) != nullptr;
            wram_write16(saturn, cfg_out + 4u, has_cart_bup ? 2u : 0u);
            wram_write16(saturn, cfg_out + 6u, has_cart_bup ? 1u : 0u);
            wram_write16(saturn, cfg_out + 8u, 0u);
            wram_write16(saturn, cfg_out + 10u, 0u);
        }
        probe.R(0) = 0;
        break;
    }
    case SVC_BUP_SELPART: {
        g_hle_bup_dev = static_cast<uint16_t>(probe.R(4));
        probe.R(0) = active_bup_mem(saturn, g_hle_bup_dev) ? 0u : 1u;
        break;
    }
    case SVC_BUP_FORMAT: {
        if (auto* b = active_bup_mem(saturn, probe.R(4))) {
            b->Format();
            probe.R(0) = 0;
        } else {
            probe.R(0) = static_cast<uint32_t>(-1);
        }
        break;
    }
    case SVC_BUP_STAT: {
        auto* b = active_bup_mem(saturn, probe.R(4));
        const uint32_t datasize = probe.R(5);
        const uint32_t stat_ptr = probe.R(6);
        if (!b || !stat_ptr) {
            probe.R(0) = static_cast<uint32_t>(-1);
            break;
        }
        if (!b->IsHeaderValid()) b->Format();
        const uint32_t blk_sz = std::max<uint32_t>(b->GetBlockSize(), 64u);
        const uint32_t total_blk = b->GetTotalBlocks();
        const uint32_t used_blk = b->GetUsedBlocks();
        const uint32_t free_blk = (total_blk > used_blk) ? (total_blk - used_blk) : 0u;
        wram_write32(saturn, stat_ptr + 0u, b->Size());
        wram_write32(saturn, stat_ptr + 4u, total_blk);
        wram_write32(saturn, stat_ptr + 8u, blk_sz);
        wram_write32(saturn, stat_ptr + 12u, free_blk * blk_sz);
        wram_write32(saturn, stat_ptr + 16u, free_blk);
        wram_write32(saturn, stat_ptr + 20u, (datasize + blk_sz - 1u) / blk_sz);
        probe.R(0) = 0;
        break;
    }
    case SVC_BUP_WRITE: {
        auto* b = active_bup_mem(saturn, probe.R(4));
        const uint32_t dir_ptr = probe.R(5);
        const uint32_t data_ptr = probe.R(6);
        const uint8_t sw = static_cast<uint8_t>(probe.R(7));
        if (!b || !dir_ptr || !data_ptr) {
            probe.R(0) = static_cast<uint32_t>(-1);
            break;
        }
        if (!b->IsHeaderValid()) b->Format();
        ymir::bup::BackupFile bf{};
        bf.header.filename = read_cstr(saturn, dir_ptr + 0u, 11u);
        bf.header.comment = read_cstr(saturn, dir_ptr + 12u, 10u);
        bf.header.language = static_cast<ymir::bup::Language>(wram_read8(saturn, dir_ptr + 23u));
        bf.header.date = wram_read32(saturn, dir_ptr + 24u);
        const uint32_t datasize = std::min<uint32_t>(wram_read32(saturn, dir_ptr + 28u), 512u * 1024u);
        bf.data.resize(datasize);
        for (uint32_t i = 0; i < datasize; ++i) {
            bf.data[i] = wram_read8(saturn, data_ptr + i);
        }
        const bool overwrite = (sw == 0);
        const auto res = b->Import(bf, overwrite);
        probe.R(0) = (res == ymir::bup::BackupFileImportResult::Imported ||
                      res == ymir::bup::BackupFileImportResult::Overwritten)
                         ? 0u
                         : static_cast<uint32_t>(-2);
        break;
    }
    case SVC_BUP_READ: {
        auto* b = active_bup_mem(saturn, probe.R(4));
        const uint32_t fn_ptr = probe.R(5);
        const uint32_t data_ptr = probe.R(6);
        if (!b || !fn_ptr || !data_ptr) {
            probe.R(0) = static_cast<uint32_t>(-1);
            break;
        }
        const std::string fname = read_cstr(saturn, fn_ptr, 11u);
        const auto exp = b->Export(fname);
        if (!exp) {
            probe.R(0) = static_cast<uint32_t>(-4); // BUP_NOT_FOUND
            break;
        }
        write_saturn_ram_bytes(saturn, data_ptr, exp->data.data(), exp->data.size());
        probe.R(0) = 0;
        break;
    }
    case SVC_BUP_DELETE: {
        auto* b = active_bup_mem(saturn, probe.R(4));
        const uint32_t fn_ptr = probe.R(5);
        if (!b || !fn_ptr) {
            probe.R(0) = static_cast<uint32_t>(-1);
            break;
        }
        const std::string fname = read_cstr(saturn, fn_ptr, 11u);
        probe.R(0) = b->Delete(fname) ? 0u : static_cast<uint32_t>(-4);
        break;
    }
    case SVC_BUP_DIR: {
        auto* b = active_bup_mem(saturn, probe.R(4));
        const uint32_t fn_ptr = probe.R(5);
        const uint32_t max_entries = probe.R(6);
        const uint32_t dir_out = probe.R(7);
        if (!b || !dir_out) {
            probe.R(0) = 0;
            break;
        }
        const std::string pattern = fn_ptr ? read_cstr(saturn, fn_ptr, 11u) : "";
        const auto list = b->List();
        uint32_t count = 0;
        for (const auto& info : list) {
            if (!pattern.empty() && info.header.filename.find(pattern) == std::string::npos) {
                continue;
            }
            if (count < max_entries) {
                const uint32_t entry = dir_out + count * 36u;
                for (uint32_t i = 0; i < 36u; ++i) wram_write8(saturn, entry + i, 0);
                write_saturn_ram_bytes(saturn, entry + 0u,
                                       reinterpret_cast<const uint8_t*>(info.header.filename.data()),
                                       std::min<size_t>(info.header.filename.size(), 11u));
                write_saturn_ram_bytes(saturn, entry + 12u,
                                       reinterpret_cast<const uint8_t*>(info.header.comment.data()),
                                       std::min<size_t>(info.header.comment.size(), 10u));
                wram_write8(saturn, entry + 23u, static_cast<uint8_t>(info.header.language));
                wram_write32(saturn, entry + 24u, info.header.date);
                wram_write32(saturn, entry + 28u, info.size);
                wram_write16(saturn, entry + 32u, static_cast<uint16_t>(info.numBlocks));
            }
            ++count;
        }
        probe.R(0) = count;
        break;
    }
    case SVC_BUP_VERIFY: {
        auto* b = active_bup_mem(saturn, probe.R(4));
        const uint32_t fn_ptr = probe.R(5);
        const uint32_t data_ptr = probe.R(6);
        if (!b || !fn_ptr || !data_ptr) {
            probe.R(0) = static_cast<uint32_t>(-1);
            break;
        }
        const auto exp = b->Export(read_cstr(saturn, fn_ptr, 11u));
        if (!exp) {
            probe.R(0) = static_cast<uint32_t>(-4);
            break;
        }
        bool match = true;
        for (size_t i = 0; i < exp->data.size(); ++i) {
            if (wram_read8(saturn, data_ptr + static_cast<uint32_t>(i)) != exp->data[i]) {
                match = false;
                break;
            }
        }
        probe.R(0) = match ? 0u : static_cast<uint32_t>(-5);
        break;
    }
    case SVC_BUP_GETDATE: {
        const uint32_t date_val = probe.R(4);
        const uint32_t out_ptr = probe.R(5);
        if (out_ptr) {
            const uint32_t min_of_day = date_val % 1440u;
            const uint32_t days = date_val / 1440u;
            const uint32_t year_off = std::min<uint32_t>(days / 365u, 99u);
            const uint32_t rem_days = days % 365u;
            wram_write8(saturn, out_ptr + 0u, static_cast<uint8_t>(year_off));
            wram_write8(saturn, out_ptr + 1u, static_cast<uint8_t>((rem_days / 30u) + 1u));
            wram_write8(saturn, out_ptr + 2u, static_cast<uint8_t>((rem_days % 30u) + 1u));
            wram_write8(saturn, out_ptr + 3u, static_cast<uint8_t>(days % 7u));
            wram_write8(saturn, out_ptr + 4u, static_cast<uint8_t>(min_of_day / 60u));
            wram_write8(saturn, out_ptr + 5u, static_cast<uint8_t>(min_of_day % 60u));
        }
        probe.R(0) = 0;
        break;
    }
    case SVC_BUP_SETDATE: {
        const uint32_t in_ptr = probe.R(4);
        if (!in_ptr) {
            probe.R(0) = 0;
            break;
        }
        const uint32_t yr = wram_read8(saturn, in_ptr + 0u);
        const uint32_t mo = std::max<uint32_t>(1u, wram_read8(saturn, in_ptr + 1u)) - 1u;
        const uint32_t dy = std::max<uint32_t>(1u, wram_read8(saturn, in_ptr + 2u)) - 1u;
        const uint32_t hr = wram_read8(saturn, in_ptr + 4u);
        const uint32_t mn = wram_read8(saturn, in_ptr + 5u);
        probe.R(0) = ((yr * 365u + mo * 30u + dy) * 24u + hr) * 60u + mn;
        break;
    }
    default:
        probe.R(0) = 0;
        break;
    }

    // Return to caller via PR and refill SH-2 instruction fetch buffer
    probe.PC() = probe.PR();
    probe.RefillPipeline();
    return true;
}

} // namespace storm::hle
