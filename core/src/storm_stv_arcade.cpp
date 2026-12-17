#include "storm_stv_arcade.hpp"
#include "storm_stv_5881.hpp"
#include "storm_internal.hpp"

#include <ymir/hw/smpc/smpc.hpp>
#include <ymir/sys/bus.hpp>
#include <ymir/sys/memory_defs.hpp>
#include <ymir/sys/saturn.hpp>
#include <ymir/util/data_ops.hpp>

#ifdef __ANDROID__
#include <zlib.h>
#else
#include <miniz.h>
#endif

#include <algorithm>
#include <array>
#include <cctype>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <map>
#include <string>
#include <vector>

namespace fs = std::filesystem;

namespace storm::stv {

namespace {

constexpr uint32_t kStvCartBase = 0x02000000u;
constexpr uint32_t kStvCartSize = 0x03000000u; // 48 MiB (0x02000000..0x04FFFFFF)
constexpr uint32_t kStvCartEnd  = kStvCartBase + kStvCartSize - 1u;
constexpr uint32_t kStvIogaBase = 0x00400000u;
constexpr uint32_t kStvIogaPageEnd = 0x0040FFFFu;
constexpr uint32_t kStvBiosSize = static_cast<uint32_t>(ymir::sys::kIPLSize); // 512 KiB
constexpr size_t   kEepromBytes = 128u; // 93C46: 64 x 16-bit

std::string to_lower_ascii(std::string s) {
    for (char &c : s) {
        c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    }
    return s;
}

std::string basename_lower(const std::string &entry_name) {
    size_t pos = entry_name.find_last_of("/\\");
    std::string base = (pos == std::string::npos) ? entry_name : entry_name.substr(pos + 1);
    return to_lower_ascii(base);
}

uint16_t rd16_le(const uint8_t *p) {
    return static_cast<uint16_t>(p[0]) | (static_cast<uint16_t>(p[1]) << 8u);
}

uint32_t rd32_le(const uint8_t *p) {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8u) |
           (static_cast<uint32_t>(p[2]) << 16u) |
           (static_cast<uint32_t>(p[3]) << 24u);
}

bool read_file_raw(const std::string &path, std::vector<uint8_t> &out) {
    out.clear();
    if (path.empty()) return false;
    FILE *f = std::fopen(path.c_str(), "rb");
    if (!f) return false;
    if (std::fseek(f, 0, SEEK_END) != 0) {
        std::fclose(f);
        return false;
    }
    long sz = std::ftell(f);
    if (sz <= 0) {
        std::fclose(f);
        return false;
    }
    if (std::fseek(f, 0, SEEK_SET) != 0) {
        std::fclose(f);
        return false;
    }
    out.resize(static_cast<size_t>(sz));
    size_t n = std::fread(out.data(), 1, out.size(), f);
    std::fclose(f);
    if (n != out.size()) {
        out.clear();
        return false;
    }
    return true;
}

bool write_file_raw(const std::string &path, const uint8_t *data, size_t size) {
    if (path.empty() || !data) return false;
    std::error_code ec;
    fs::path p(path);
    if (p.has_parent_path()) {
        fs::create_directories(p.parent_path(), ec);
    }
    FILE *f = std::fopen(path.c_str(), "wb");
    if (!f) return false;
    size_t written = std::fwrite(data, 1, size, f);
    std::fflush(f);
    std::fclose(f);
    return written == size;
}

struct ZipEntry {
    std::string name;
    std::string base_lower;
    uint16_t method = 0;
    uint32_t crc32 = 0;
    uint32_t comp_size = 0;
    uint32_t uncomp_size = 0;
    uint32_t local_header_off = 0;
};

class ZipReader {
public:
    bool Open(const std::string &path) {
        entries_.clear();
        buf_.clear();
        if (!read_file_raw(path, buf_)) return false;
        if (buf_.size() < 22) return false;

        size_t min_off = (buf_.size() > 65558u) ? (buf_.size() - 65558u) : 0u;
        size_t eocd = std::string::npos;
        for (size_t i = buf_.size() - 22; ; --i) {
            if (buf_[i] == 0x50 && buf_[i + 1] == 0x4B && buf_[i + 2] == 0x05 && buf_[i + 3] == 0x06) {
                uint16_t comment_len = rd16_le(&buf_[i + 20]);
                if (i + 22u + comment_len == buf_.size()) {
                    eocd = i;
                    break;
                }
            }
            if (i == min_off) break;
        }
        if (eocd == std::string::npos) return false;

        uint16_t total_entries = rd16_le(&buf_[eocd + 10]);
        uint32_t cd_size = rd32_le(&buf_[eocd + 12]);
        uint32_t cd_off = rd32_le(&buf_[eocd + 16]);
        if (cd_off >= buf_.size() || static_cast<uint64_t>(cd_off) + cd_size > buf_.size()) {
            return false;
        }

        size_t pos = cd_off;
        for (uint16_t idx = 0; idx < total_entries && pos + 46 <= buf_.size(); ++idx) {
            if (rd32_le(&buf_[pos]) != 0x02014B50u) break;
            uint16_t method = rd16_le(&buf_[pos + 10]);
            uint32_t crc = rd32_le(&buf_[pos + 16]);
            uint32_t comp_sz = rd32_le(&buf_[pos + 20]);
            uint32_t uncomp_sz = rd32_le(&buf_[pos + 24]);
            uint16_t name_len = rd16_le(&buf_[pos + 28]);
            uint16_t extra_len = rd16_le(&buf_[pos + 30]);
            uint16_t comment_len = rd16_le(&buf_[pos + 32]);
            uint32_t lh_off = rd32_le(&buf_[pos + 42]);

            if (pos + 46u + name_len > buf_.size()) break;
            std::string name(reinterpret_cast<const char *>(&buf_[pos + 46]), name_len);
            if (!name.empty() && name.back() != '/' && name.back() != '\\') {
                ZipEntry ze;
                ze.name = name;
                ze.base_lower = basename_lower(name);
                ze.method = method;
                ze.crc32 = crc;
                ze.comp_size = comp_sz;
                ze.uncomp_size = uncomp_sz;
                ze.local_header_off = lh_off;
                entries_.push_back(std::move(ze));
            }
            pos += 46u + name_len + extra_len + comment_len;
        }
        return !entries_.empty();
    }

    const std::vector<ZipEntry> &Entries() const { return entries_; }

    const ZipEntry *FindByExactName(const std::string &target_lower) const {
        for (const auto &e : entries_) {
            if (e.base_lower == target_lower) return &e;
        }
        return nullptr;
    }

    bool Extract(const ZipEntry &e, std::vector<uint8_t> &out) const {
        out.clear();
        size_t lh = e.local_header_off;
        if (lh + 30u > buf_.size()) return false;
        if (rd32_le(&buf_[lh]) != 0x04034B50u) return false;
        uint16_t name_len = rd16_le(&buf_[lh + 26]);
        uint16_t extra_len = rd16_le(&buf_[lh + 28]);
        size_t data_off = lh + 30u + name_len + extra_len;
        if (data_off > buf_.size() || e.comp_size > buf_.size() - data_off) return false;
        if (e.uncomp_size > 128u * 1024u * 1024u) return false;

        if (e.method == 0) {
            out.assign(buf_.begin() + static_cast<std::ptrdiff_t>(data_off),
                       buf_.begin() + static_cast<std::ptrdiff_t>(data_off + e.comp_size));
            return true;
        }
        if (e.method != 8) return false;

        out.resize(e.uncomp_size);
        z_stream zs{};
        if (inflateInit2(&zs, -MAX_WBITS) != Z_OK) {
            out.clear();
            return false;
        }
        zs.next_in = const_cast<Bytef *>(reinterpret_cast<const Bytef *>(&buf_[data_off]));
        zs.avail_in = static_cast<uInt>(e.comp_size);
        zs.next_out = reinterpret_cast<Bytef *>(out.data());
        zs.avail_out = static_cast<uInt>(out.size());
        int ret = inflate(&zs, Z_FINISH);
        inflateEnd(&zs);
        if (ret != Z_STREAM_END && !(ret == Z_OK && zs.avail_out == 0)) {
            out.clear();
            return false;
        }
        return true;
    }

private:
    std::vector<uint8_t> buf_;
    std::vector<ZipEntry> entries_;
};

// -----------------------------------------------------------------------------
// MAME ST-V ROM layout table (26 core titles + generic fallback)
// -----------------------------------------------------------------------------

enum class StvRegion { Japan = 0x01, USA = 0x04, Europe = 0x0C };

enum class ChipKind : uint8_t {
    ByteOdd13,      // ROM_LOAD16_BYTE at 0x000001 + ROM_RELOAD_PLAIN at 0x200000/0x300000
    ByteEven12,     // ROM_LOAD16_BYTE at 0x000000
    WordSwapPlain,  // ROM_LOAD16_WORD_SWAP at fixed offset (mirrored to slot_span if smaller)
};

struct StvChipRule {
    const char *filename; // lowercase basename
    ChipKind kind;
    uint32_t offset;
    uint32_t slot_span;   // 0 = exact size, >0 = mirror within slot_span
};

struct StvGameLayout {
    const char *set_name;
    StvRegion region;
    const StvChipRule *rules;
    size_t rule_count;
    uint32_t crypt_5881_key;
};

// Standard single-13 + mpr 4MiB slots (0x400000, 0x800000, 0xC00000, 0x1000000, 0x1400000, ...)
static const StvChipRule kColmns97[] = {
    {"epr-19913.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-19914.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-19915.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
};
static const StvChipRule kPuyosun[] = {
    {"epr-19539.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-19540.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-19541.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-19542.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
};
static const StvChipRule kDiehard[] = {
    {"epr-19344.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-19345.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-19346.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-19347.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
    {"mpr-19348.17", ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
};
static const StvChipRule kDnmtdeka[] = {
    {"epr-19292.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-19293.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-19294.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-19295.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
    {"mpr-19296.17", ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
};
static const StvChipRule kShienryu[] = {
    {"epr-19436.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-19437.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-19438.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-19439.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
};
static const StvChipRule kCotton2[] = {
    {"mpr20122.7",   ChipKind::WordSwapPlain, 0x0200000u, 0x200000u},
    {"mpr20117.2",   ChipKind::WordSwapPlain, 0x0400000u, 0x400000u},
    {"mpr20118.3",   ChipKind::WordSwapPlain, 0x0800000u, 0x400000u},
    {"mpr20119.4",   ChipKind::WordSwapPlain, 0x0C00000u, 0x400000u},
    {"mpr20120.5",   ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
    {"mpr20121.6",   ChipKind::WordSwapPlain, 0x1400000u, 0x400000u},
    {"mpr20116.1",   ChipKind::WordSwapPlain, 0x1800000u, 0x400000u},
    {"mpr20123.8",   ChipKind::WordSwapPlain, 0x1C00000u, 0x400000u},
    {"epr-20097.13", ChipKind::ByteOdd13,     0x0000001u, 0x200000u},
    {"mpr-20098.14", ChipKind::WordSwapPlain, 0x0400000u, 0x400000u},
    {"mpr-20099.15", ChipKind::WordSwapPlain, 0x0800000u, 0x400000u},
    {"mpr-20100.16", ChipKind::WordSwapPlain, 0x0C00000u, 0x400000u},
};
static const StvChipRule kBakubaku[] = {
    {"epr-18127.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-18128.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-18129.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-18130.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
};
static const StvChipRule kVfremix[] = {
    {"epr-18842.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-18843.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-18844.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-18845.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
    {"mpr-18846.17", ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
};
static const StvChipRule kVfkids[] = {
    {"epr-18899.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-18900.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-18901.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-18902.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
    {"mpr-18903.17", ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
};
static const StvChipRule kGaxeduel[] = {
    {"epr-17672.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-17673.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-17674.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-17675.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
    {"mpr-17676.17", ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
};
static const StvChipRule kSuikoenb[] = {
    {"epr-17661.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-17662.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-17663.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-17664.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
};
static const StvChipRule kSoukyug[] = {
    {"epr-19376.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-19377.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-19378.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-19379.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
    {"mpr-19380.17", ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
};
static const StvChipRule kSmleague[] = {
    {"epr-18958.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-18959.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-18960.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-18961.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
};
static const StvChipRule kWinterht[] = {
    {"epr-20464.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-20465.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-20466.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-20467.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
    {"mpr-20468.17", ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
};
static const StvChipRule kHanagumi[] = {
    {"epr-20165.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-20166.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-20167.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-20168.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
    {"mpr-20169.17", ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
};
static const StvChipRule kMaruchan[] = {
    {"epr-19996.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-19997.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-19998.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-19999.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
    {"mpr-20000.17", ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
};
static const StvChipRule kGroovef[] = {
    {"epr-20048.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-20049.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-20050.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-20051.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
    {"mpr-20052.17", ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
};
static const StvChipRule kGrdforce[] = {
    {"epr-20856.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-20857.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-20858.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-20859.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
    {"mpr-20860.17", ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
};
static const StvChipRule kAstrass[] = {
    {"epr-20825.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-20826.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-20827.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-20828.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
    {"mpr-20829.17", ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
};
static const StvChipRule kSandor[] = {
    {"epr-20653.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-20654.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-20655.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-20656.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
};
static const StvChipRule kZnpwfv[] = {
    {"epr-20686.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-20687.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-20688.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-20689.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
    {"mpr-20690.17", ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
};
static const StvChipRule kShanhigw[] = {
    {"epr-19140.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-19141.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
};
static const StvChipRule kPblbeach[] = {
    {"epr-18238.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-18239.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-18240.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
};
static const StvChipRule kDecathlt[] = {
    {"epr-19065.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-19066.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
    {"mpr-19067.15", ChipKind::WordSwapPlain, 0x800000u, 0x400000u},
    {"mpr-19068.16", ChipKind::WordSwapPlain, 0xC00000u, 0x400000u},
    {"mpr-19069.17", ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
};
static const StvChipRule kOthellos[] = {
    {"epr-21423.13", ChipKind::ByteOdd13, 0x000001u, 0x200000u},
    {"mpr-21424.14", ChipKind::WordSwapPlain, 0x400000u, 0x400000u},
};
static const StvChipRule kRsgun[] = {
    {"mpr20958.7",    ChipKind::WordSwapPlain, 0x0200000u, 0x200000u},
    {"mpr20959.2",    ChipKind::WordSwapPlain, 0x0400000u, 0x400000u},
    {"mpr20960.3",    ChipKind::WordSwapPlain, 0x0800000u, 0x400000u},
    {"mpr20961.4",    ChipKind::WordSwapPlain, 0x0C00000u, 0x400000u},
    {"mpr20962.5",    ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
    {"epr-20575a.13", ChipKind::ByteOdd13,     0x0000001u, 0x200000u},
    {"epr-20575.13",  ChipKind::ByteOdd13,     0x0000001u, 0x200000u},
    {"mpr-20576.14",  ChipKind::WordSwapPlain, 0x0400000u, 0x400000u},
    {"mpr-20577.15",  ChipKind::WordSwapPlain, 0x0800000u, 0x400000u},
    {"mpr-20578.16",  ChipKind::WordSwapPlain, 0x0C00000u, 0x400000u},
    {"mpr-20579.17",  ChipKind::WordSwapPlain, 0x1000000u, 0x400000u},
    {"mpr-20580.18",  ChipKind::WordSwapPlain, 0x1400000u, 0x400000u},
};

#define STV_GAME(name, reg, arr) { name, reg, arr, sizeof(arr) / sizeof(arr[0]), 0u }
#define STV_GAME_5881(name, reg, arr, key) { name, reg, arr, sizeof(arr) / sizeof(arr[0]), key }
static const StvGameLayout kStvGameLayouts[] = {
    STV_GAME("colmns97", StvRegion::Japan, kColmns97),
    STV_GAME("puyosun",  StvRegion::Japan, kPuyosun),
    STV_GAME("diehard",  StvRegion::USA,   kDiehard),
    STV_GAME("dnmtdeka", StvRegion::Japan, kDnmtdeka),
    STV_GAME("shienryu", StvRegion::Japan, kShienryu),
    STV_GAME("cotton2",  StvRegion::Japan, kCotton2),
    STV_GAME("bakubaku", StvRegion::Japan, kBakubaku),
    STV_GAME("vfremix",  StvRegion::Japan, kVfremix),
    STV_GAME("vfkids",   StvRegion::Japan, kVfkids),
    STV_GAME("gaxeduel", StvRegion::Japan, kGaxeduel),
    STV_GAME("suikoenb", StvRegion::Japan, kSuikoenb),
    STV_GAME("soukyug",  StvRegion::Japan, kSoukyug),
    STV_GAME("smleague", StvRegion::USA,   kSmleague),
    STV_GAME("winterht", StvRegion::Japan, kWinterht),
    STV_GAME("hanagumi", StvRegion::Japan, kHanagumi),
    STV_GAME("maruchan", StvRegion::Japan, kMaruchan),
    STV_GAME("groovef",  StvRegion::Japan, kGroovef),
    STV_GAME("grdforce", StvRegion::Japan, kGrdforce),
    STV_GAME("astrass",  StvRegion::Japan, kAstrass),
    STV_GAME("sandor",   StvRegion::Japan, kSandor),
    STV_GAME("znpwfv",   StvRegion::Japan, kZnpwfv),
    STV_GAME("shanhigw", StvRegion::Japan, kShanhigw),
    STV_GAME("pblbeach", StvRegion::Japan, kPblbeach),
    STV_GAME("decathlt", StvRegion::Japan, kDecathlt),
    STV_GAME("othellos", StvRegion::Japan, kOthellos),
    STV_GAME_5881("rsgun", StvRegion::Japan, kRsgun, 0x05272d01u),
};
#undef STV_GAME

const StvGameLayout *find_game_layout(const std::string &stem_lower) {
    for (const auto &g : kStvGameLayouts) {
        if (stem_lower == g.set_name) return &g;
    }
    return nullptr;
}

bool ends_with(const std::string &s, const char *suffix) {
    size_t slen = std::strlen(suffix);
    return s.size() >= slen && s.compare(s.size() - slen, slen, suffix) == 0;
}

int parse_slot_number(const std::string &name_lower) {
    // Parse ".13", ".14", ".ic13", ".ic14", etc.
    size_t dot = name_lower.find_last_of('.');
    if (dot == std::string::npos || dot + 1 >= name_lower.size()) return -1;
    std::string ext = name_lower.substr(dot + 1);
    if (ext.rfind("ic", 0) == 0) ext = ext.substr(2);
    if (ext.empty()) return -1;
    for (char c : ext) {
        if (!std::isdigit(static_cast<unsigned char>(c))) return -1;
    }
    return std::atoi(ext.c_str());
}

void place_odd13_with_reloads(std::vector<uint8_t> &rom, const std::vector<uint8_t> &src) {
    if (src.empty()) return;
    // 1. ROM_LOAD16_BYTE odd bytes starting at 0x000001 (mirrored up to 0x200000)
    const size_t odd_span = std::min<size_t>(src.size() * 2u, 0x200000u);
    for (size_t base = 0; base < 0x200000u; base += odd_span) {
        for (size_t i = 0; i < src.size() && (base + i * 2u + 1u) < 0x200000u; ++i) {
            rom[base + i * 2u + 1u] = src[i];
        }
    }
    // 2. ROM_RELOAD_PLAIN at 0x200000 and 0x300000 (mirroring small 512 KiB EPROMs across 0x200000..0x3FFFFF)
    const size_t plain_step = src.size();
    for (uint32_t bank : {0x200000u, 0x300000u}) {
        for (size_t off = 0; off < 0x100000u && (bank + off) < kStvCartSize; off += plain_step) {
            const size_t chunk = std::min(src.size(), std::min<size_t>(0x100000u - off, kStvCartSize - (bank + off)));
            std::memcpy(&rom[bank + off], src.data(), chunk);
        }
    }
}

void place_even12(std::vector<uint8_t> &rom, const std::vector<uint8_t> &src) {
    if (src.empty()) return;
    const size_t even_span = std::min<size_t>(src.size() * 2u, 0x200000u);
    for (size_t base = 0; base < 0x200000u; base += even_span) {
        for (size_t i = 0; i < src.size() && (base + i * 2u) < 0x200000u; ++i) {
            rom[base + i * 2u] = src[i];
        }
    }
}

void place_word_swap_slot(std::vector<uint8_t> &rom, const std::vector<uint8_t> &src, uint32_t dst_off, uint32_t slot_span) {
    if (src.empty() || dst_off >= kStvCartSize) return;
    const size_t span = (slot_span > 0) ? std::min<size_t>(slot_span, kStvCartSize - dst_off)
                                        : std::min<size_t>(src.size(), kStvCartSize - dst_off);
    for (size_t base = 0; base < span; base += src.size()) {
        const size_t chunk = std::min(src.size(), span - base);
        size_t i = 0;
        for (; i + 1 < chunk; i += 2) {
            rom[dst_off + base + i + 0] = src[i + 1];
            rom[dst_off + base + i + 1] = src[i + 0];
        }
        if (i < chunk) {
            rom[dst_off + base + i] = src[i];
        }
    }
}

// -----------------------------------------------------------------------------
// 93C46 16-bit Serial EEPROM (64 x 16-bit = 128 bytes)
// -----------------------------------------------------------------------------

class Eeprom93C46 {
public:
    void InitDefault(const uint8_t *default_nv, size_t size) {
        data_.fill(0xFFu);
        if (default_nv && size >= kEepromBytes) {
            std::memcpy(data_.data(), default_nv, kEepromBytes);
        }
        ResetLines();
    }

    bool LoadFromFile(const std::string &path) {
        std::vector<uint8_t> raw;
        if (!read_file_raw(path, raw) || raw.size() < kEepromBytes) return false;
        std::memcpy(data_.data(), raw.data(), kEepromBytes);
        ResetLines();
        return true;
    }

    bool SaveToFile(const std::string &path) const {
        return write_file_raw(path, data_.data(), data_.size());
    }

    void ResetLines() {
        cs_ = false;
        clk_ = false;
        di_ = false;
        do_bit_ = true;
        state_ = State::Idle;
        shift_ = 0;
        bits_ = 0;
        addr_ = 0;
    }

    void WritePins(bool cs, bool clk, bool di) {
        if (!cs) {
            cs_ = false;
            clk_ = clk;
            di_ = di;
            state_ = State::Idle;
            shift_ = 0;
            bits_ = 0;
            do_bit_ = true;
            return;
        }
        const bool rising = (!clk_ && clk);
        cs_ = true;
        clk_ = clk;
        di_ = di;
        if (!rising) return;

        switch (state_) {
        case State::Idle:
            if (di) {
                state_ = State::Opcode;
                shift_ = 0;
                bits_ = 0;
            }
            break;

        case State::Opcode:
            shift_ = static_cast<uint16_t>((shift_ << 1u) | (di ? 1u : 0u));
            ++bits_;
            if (bits_ == 8) {
                const uint8_t op = static_cast<uint8_t>((shift_ >> 6u) & 0x03u);
                addr_ = static_cast<uint8_t>(shift_ & 0x3Fu);
                if (op == 0x02u) { // READ
                    const uint16_t word = static_cast<uint16_t>(
                        (static_cast<uint16_t>(data_[addr_ * 2u]) << 8u) | data_[addr_ * 2u + 1u]);
                    shift_ = word;
                    bits_ = 0;
                    do_bit_ = false; // Dummy zero before D15..D0
                    state_ = State::Reading;
                } else if (op == 0x01u) { // WRITE
                    shift_ = 0;
                    bits_ = 0;
                    state_ = State::Writing;
                } else if (op == 0x03u) { // ERASE
                    if (write_enabled_) {
                        data_[addr_ * 2u] = 0xFFu;
                        data_[addr_ * 2u + 1u] = 0xFFu;
                    }
                    do_bit_ = true;
                    state_ = State::Done;
                } else { // op == 0x00 (EWEN / EWDS / ERAL / WRAL)
                    const uint8_t sub = static_cast<uint8_t>((addr_ >> 4u) & 0x03u);
                    if (sub == 0x03u) {
                        write_enabled_ = true;
                        state_ = State::Done;
                    } else if (sub == 0x00u) {
                        write_enabled_ = false;
                        state_ = State::Done;
                    } else if (sub == 0x02u) {
                        if (write_enabled_) data_.fill(0xFFu);
                        do_bit_ = true;
                        state_ = State::Done;
                    } else { // WRAL
                        shift_ = 0;
                        bits_ = 0;
                        state_ = State::WriteAll;
                    }
                }
            }
            break;

        case State::Reading:
            if (bits_ < 16) {
                do_bit_ = ((shift_ >> (15 - bits_)) & 1u) != 0;
                ++bits_;
            } else {
                do_bit_ = true;
                state_ = State::Done;
            }
            break;

        case State::Writing:
            shift_ = static_cast<uint16_t>((shift_ << 1u) | (di ? 1u : 0u));
            ++bits_;
            if (bits_ == 16) {
                if (write_enabled_) {
                    data_[addr_ * 2u] = static_cast<uint8_t>((shift_ >> 8u) & 0xFFu);
                    data_[addr_ * 2u + 1u] = static_cast<uint8_t>(shift_ & 0xFFu);
                }
                do_bit_ = true;
                state_ = State::Done;
            }
            break;

        case State::WriteAll:
            shift_ = static_cast<uint16_t>((shift_ << 1u) | (di ? 1u : 0u));
            ++bits_;
            if (bits_ == 16) {
                if (write_enabled_) {
                    const uint8_t hi = static_cast<uint8_t>((shift_ >> 8u) & 0xFFu);
                    const uint8_t lo = static_cast<uint8_t>(shift_ & 0xFFu);
                    for (size_t i = 0; i < 64u; ++i) {
                        data_[i * 2u] = hi;
                        data_[i * 2u + 1u] = lo;
                    }
                }
                do_bit_ = true;
                state_ = State::Done;
            }
            break;

        case State::Done:
            do_bit_ = true;
            break;
        }
    }

    bool ReadDO() const { return do_bit_; }

private:
    enum class State { Idle, Opcode, Reading, Writing, WriteAll, Done };
    std::array<uint8_t, kEepromBytes> data_{};
    bool cs_ = false;
    bool clk_ = false;
    bool di_ = false;
    bool do_bit_ = true;
    bool write_enabled_ = false;
    State state_ = State::Idle;
    uint16_t shift_ = 0;
    int bits_ = 0;
    uint8_t addr_ = 0;
};

uint8_t encode_player_port(const StvPadInput &pad) {
    uint8_t v = 0xFFu; // active-low
    if (pad.a)     v &= static_cast<uint8_t>(~(1u << 0u)); // B1
    if (pad.b)     v &= static_cast<uint8_t>(~(1u << 1u)); // B2
    if (pad.c)     v &= static_cast<uint8_t>(~(1u << 2u)); // B3
    if (pad.x)     v &= static_cast<uint8_t>(~(1u << 3u)); // B4
    if (pad.down)  v &= static_cast<uint8_t>(~(1u << 4u));
    if (pad.up)    v &= static_cast<uint8_t>(~(1u << 5u));
    if (pad.right) v &= static_cast<uint8_t>(~(1u << 6u));
    if (pad.left)  v &= static_cast<uint8_t>(~(1u << 7u));
    return v;
}

uint8_t encode_extra_port(const StvPadInput &pad) {
    uint8_t v = 0xFFu; // active-low 6-button JAMMA kick-harness (B5 = Y, B6 = Z)
    if (pad.y) v &= static_cast<uint8_t>(~(1u << 0u)); // B5
    if (pad.z) v &= static_cast<uint8_t>(~(1u << 1u)); // B6
    return v;
}

uint8_t encode_system_port(const StvPadInput &p1, const StvPadInput &p2) {
    uint8_t v = 0xFFu; // active-low
    // SAT-051 / SAT-062: Keep Y/Z strictly as 6-button B5/B6 (never trigger COIN/SERVICE!)
    const bool coin1 = p1.coin1 || p1.l;
    const bool coin2 = p1.coin2 || p2.coin2 || p2.l;
    const bool test = p1.test || p2.test;
    const bool service = p1.service || p2.service;
    const bool start1 = p1.start;
    const bool start2 = p2.start;
    if (coin1)   v &= static_cast<uint8_t>(~(1u << 0u));
    if (coin2)   v &= static_cast<uint8_t>(~(1u << 1u));
    if (test)    v &= static_cast<uint8_t>(~(1u << 2u));
    if (service) v &= static_cast<uint8_t>(~(1u << 3u));
    if (start1)  v &= static_cast<uint8_t>(~(1u << 4u));
    if (start2)  v &= static_cast<uint8_t>(~(1u << 5u));
    return v;
}

} // namespace

struct StvArcadeMachine::Impl {
    std::vector<uint8_t> rom;
    Eeprom93C46 eeprom;
    StvPadInput pad1{};
    StvPadInput pad2{};
    uint8_t port_d_latch = 0xFFu;
    uint8_t port_g = 0xFFu;
    uint8_t ioga_mode = 0x00u;
    uint8_t game_bank = 0x00u;
    bool is_multicart = false;
    void *bank_cb_user = nullptr;
    StvArcadeMachine::BankChangeCb bank_cb = nullptr;

    // Sega 315-5881 cartridge protection/decompression chip (0x04FFFFF0..0x04FFFFFF)
    bool use_5881 = false;
    Sega3155881Crypt crypt_5881{};
    uint32_t a_bus[4] = {0u, 0u, 0u, 0u};
    uint32_t abus_protenable = 0u;
    uint32_t abus_protkey = 0u;

    uint32_t ReadProt32(uint32_t offset) {
        if (offset >= 4u) return 0xFFFFFFFFu;
        if (abus_protenable & 0x00010000u) {
            if (offset == 3u) {
                uint16_t res = crypt_5881.DoDecrypt();
                uint16_t res2 = crypt_5881.DoDecrypt();
                res = static_cast<uint16_t>(((res & 0xFF00u) >> 8u) | ((res & 0x00FFu) << 8u));
                res2 = static_cast<uint16_t>(((res2 & 0xFF00u) >> 8u) | ((res2 & 0x00FFu) << 8u));
                return static_cast<uint32_t>(res2) | (static_cast<uint32_t>(res) << 16u);
            }
            return a_bus[offset];
        }
        if (a_bus[offset] != 0u) return a_bus[offset];
        const uint32_t off = 0x02FFFFF0u + offset * 4u;
        return (off + 3u < rom.size()) ? ::util::ReadBE<uint32_t>(&rom[off]) : 0xFFFFFFFFu;
    }

    void WriteProt32(uint32_t offset, uint32_t data, uint32_t mem_mask) {
        if (offset >= 4u) return;
        a_bus[offset] = (a_bus[offset] & ~mem_mask) | (data & mem_mask);
        if (offset == 0u) {
            abus_protenable = (abus_protenable & ~mem_mask) | (data & mem_mask);
        } else if (offset == 2u) {
            if (mem_mask & 0xFFFF0000u) crypt_5881.SetAddrLow(static_cast<uint16_t>(data >> 16u));
            if (mem_mask & 0x0000FFFFu) crypt_5881.SetAddrHigh(static_cast<uint16_t>(data & 0xFFFFu));
        } else if (offset == 3u) {
            abus_protkey = (abus_protkey & ~mem_mask) | (data & mem_mask);
            crypt_5881.SetSubkey(static_cast<uint16_t>(abus_protkey >> 16u));
        }
    }

    uint8_t ReadIoga8(uint32_t address) const {
        if ((address & 0xFFu) >= 0x40u) return 0xFFu;
        const uint32_t reg = address & 0x1Fu;
        switch (reg) {
        case 0x01u: return encode_player_port(pad1);
        case 0x03u: return encode_player_port(pad2);
        case 0x05u: return encode_system_port(pad1, pad2);
        case 0x07u: return port_d_latch;
        case 0x09u: return encode_extra_port(pad1);
        case 0x0Bu: return encode_extra_port(pad2);
        case 0x0Du: return port_g;
        case 0x1Bu: return 0x00u;
        case 0x1Du: return ioga_mode;
        default:    return 0xFFu;
        }
    }

    void WriteIoga8(uint32_t address, uint8_t value) {
        if ((address & 0xFFu) >= 0x40u) return;
        const uint32_t reg = address & 0x1Fu;
        switch (reg) {
        case 0x07u: port_d_latch = value; break;
        case 0x0Du: port_g = value; break;
        case 0x1Du: ioga_mode = value; break;
        default: break;
        }
    }

    static void OnWritePDR1(void *user, uint8_t val, uint8_t ddr) {
        auto *self = static_cast<Impl *>(user);
        const bool cs  = (val & 0x04u) != 0;
        const bool clk = (val & 0x08u) != 0;
        const bool di  = (val & 0x10u) != 0;
        self->eeprom.WritePins(cs, clk, di);
        const uint8_t prev_bank = self->game_bank;
        if (self->is_multicart && (ddr & 0x03u) != 0u) {
            self->game_bank = static_cast<uint8_t>(val & 0x03u);
        } else {
            self->game_bank = 0x00u;
        }
        if (self->game_bank != prev_bank && self->bank_cb) {
            self->bank_cb(self->bank_cb_user, self->game_bank);
        }
    }

    static uint8_t OnReadPDR2(void *user, uint8_t /*current*/, uint8_t /*ddr*/) {
        auto *self = static_cast<Impl *>(user);
        return static_cast<uint8_t>(0xFEu | (self->eeprom.ReadDO() ? 0x01u : 0x00u));
    }

    static void OnWritePDR2(void * /*user*/, uint8_t /*val*/, uint8_t /*ddr*/) {
        // Bit 4 M68K reset control (active-low) is handled directly by SMPC when m68kResetViaPDR2 is enabled.
    }
};

StvArcadeMachine::StvArcadeMachine() : impl_(std::make_unique<Impl>()) {}
StvArcadeMachine::~StvArcadeMachine() = default;

bool IsStvZipArchive(const std::string &path) {
    if (to_lower_ascii(fs::path(path).extension().string()) != ".zip") return false;
    ZipReader zr;
    if (!zr.Open(path)) return false;
    bool has_stv_rom = false;
    for (const auto &e : zr.Entries()) {
        if (ends_with(e.base_lower, ".cue") || ends_with(e.base_lower, ".iso") ||
            ends_with(e.base_lower, ".chd") || ends_with(e.base_lower, ".mds") ||
            ends_with(e.base_lower, ".ccd") || ends_with(e.base_lower, ".m3u")) {
            return false;
        }
        if (ends_with(e.base_lower, ".13") || ends_with(e.base_lower, ".ic13") ||
            ends_with(e.base_lower, ".12") || ends_with(e.base_lower, ".ic12") ||
            e.base_lower.rfind("epr", 0) == 0 || e.base_lower.rfind("fpr", 0) == 0 ||
            e.base_lower.rfind("mpr", 0) == 0 ||
            ends_with(e.base_lower, ".14") || ends_with(e.base_lower, ".15")) {
            has_stv_rom = true;
        }
    }
    return has_stv_rom;
}

bool StvArcadeMachine::LoadAndAttach(ymir::Saturn &saturn,
                                     const std::string &rom_zip_path,
                                     const std::string &bios_dir,
                                     const std::string &save_dir,
                                     std::string *out_error) {
    auto fail = [&](const std::string &msg) {
        if (out_error) *out_error = msg;
        return false;
    };

    ZipReader rom_zip;
    if (!rom_zip.Open(rom_zip_path)) {
        return fail("Failed to open ST-V ZIP ROM archive.");
    }

    fs::path rom_p(rom_zip_path);
    rom_stem_ = rom_p.stem().string();
    const std::string stem_lower = to_lower_ascii(rom_stem_);
    const StvGameLayout *layout = find_game_layout(stem_lower);
    if (!layout) {
        for (const auto &g : kStvGameLayouts) {
            for (size_t ri = 0; ri < g.rule_count; ++ri) {
                if (rom_zip.FindByExactName(g.rules[ri].filename) != nullptr) {
                    layout = &g;
                    break;
                }
            }
            if (layout) break;
        }
    }

    // 1. Load 48 MiB ST-V ROM space (0x02000000..0x04FFFFFF) initialized to 0xFF
    impl_->rom.assign(kStvCartSize, 0xFFu);
    rom_crc32_ = 0u;
    size_t chips_loaded = 0;
    bool placed_13 = false;
    bool placed_12 = false;
    uint32_t next_slot_off = 0x400000u;
    std::vector<std::string> matched_entries;

    if (layout) {
        for (size_t r = 0; r < layout->rule_count; ++r) {
            const StvChipRule &rule = layout->rules[r];
            const ZipEntry *ze = rom_zip.FindByExactName(rule.filename);
            if (!ze) continue;
            std::vector<uint8_t> data;
            if (!rom_zip.Extract(*ze, data) || data.empty()) continue;
            rom_crc32_ ^= ze->crc32;
            matched_entries.push_back(ze->base_lower);
            if (rule.kind == ChipKind::ByteOdd13) {
                place_odd13_with_reloads(impl_->rom, data);
                placed_13 = true;
            } else if (rule.kind == ChipKind::ByteEven12) {
                place_even12(impl_->rom, data);
                placed_12 = true;
            } else {
                place_word_swap_slot(impl_->rom, data, rule.offset, rule.slot_span);
                const uint32_t end_off = rule.offset + (rule.slot_span ? rule.slot_span : 0x400000u);
                if (end_off > next_slot_off) next_slot_off = end_off;
            }
            ++chips_loaded;
        }
    }

    // Generic fallback for unlisted ST-V ROMs (or variant revisions with different EPR/FPR/MPR numbers)
    {
        std::vector<const ZipEntry *> all_entries;
        for (const auto &e : rom_zip.Entries()) {
            if (std::find(matched_entries.begin(), matched_entries.end(), e.base_lower) == matched_entries.end()) {
                all_entries.push_back(&e);
            }
        }
        std::sort(all_entries.begin(), all_entries.end(), [](const ZipEntry *a, const ZipEntry *b) {
            return a->base_lower < b->base_lower;
        });

        for (const ZipEntry *ze : all_entries) {
            const int slot = parse_slot_number(ze->base_lower);
            std::vector<uint8_t> data;
            if (!rom_zip.Extract(*ze, data) || data.empty()) continue;

            if (slot == 12 && !placed_12 && data.size() <= 0x100000u) {
                place_even12(impl_->rom, data);
                placed_12 = true;
                rom_crc32_ ^= ze->crc32;
                ++chips_loaded;
            } else if ((slot == 13 && !placed_13) ||
                       (!placed_13 && (ze->base_lower.rfind("epr", 0) == 0 || ze->base_lower.rfind("fpr", 0) == 0) &&
                        data.size() <= 0x200000u)) {
                place_odd13_with_reloads(impl_->rom, data);
                placed_13 = true;
                rom_crc32_ ^= ze->crc32;
                ++chips_loaded;
            } else if (slot >= 14 && slot <= 24) {
                const uint32_t off = static_cast<uint32_t>(slot - 13) * 0x400000u;
                place_word_swap_slot(impl_->rom, data, off, 0x400000u);
                if (off + 0x400000u > next_slot_off) next_slot_off = off + 0x400000u;
                rom_crc32_ ^= ze->crc32;
                ++chips_loaded;
            } else if (ze->base_lower.rfind("mpr", 0) == 0 || data.size() >= 0x100000u) {
                if (next_slot_off < kStvCartSize) {
                    place_word_swap_slot(impl_->rom, data, next_slot_off, 0x400000u);
                    next_slot_off += 0x400000u;
                    rom_crc32_ ^= ze->crc32;
                    ++chips_loaded;
                }
            }
        }
    }

    if (chips_loaded == 0) {
        return fail("No recognizable ST-V ROM chips found inside ZIP archive.");
    }

    // Determine ST-V hardware region: explicit layout or primary header country code at odd 0x40..0x4F.
    StvRegion region = layout ? layout->region : StvRegion::Japan;
    bool region_known = (layout != nullptr);
    if (!layout) {
        char primary_country = '\0';
        for (size_t i = 0; i < 16u && (0x40u + i) * 2u + 1u < impl_->rom.size(); ++i) {
            const char ch = static_cast<char>(impl_->rom[(0x40u + i) * 2u + 1u]);
            if (ch == 'J' || ch == 'U' || ch == 'E') {
                primary_country = ch;
                break;
            }
        }
        if (primary_country == 'U') {
            region = StvRegion::USA;
            region_known = true;
        } else if (primary_country == 'E') {
            region = StvRegion::Europe;
            region_known = true;
        } else if (primary_country == 'J') {
            region = StvRegion::Japan;
            region_known = true;
        } else {
            region = StvRegion::Japan;
        }
    }

    switch (region) {
    case StvRegion::USA:    region_tag_ = "USA"; break;
    case StvRegion::Europe: region_tag_ = "EUR"; break;
    default:                region_tag_ = "JPN"; break;
    }

    // 2. Locate stvbios.zip (or unpacked ST-V BIOS chips) and extract 512 KiB BIOS + default stvbios.nv
    std::vector<std::string> bios_candidates;
    if (!bios_dir.empty()) {
        bios_candidates.push_back((fs::path(bios_dir) / "stvbios.zip").string());
        bios_candidates.push_back((fs::path(bios_dir) / "stv" / "stvbios.zip").string());
    }
    if (rom_p.has_parent_path()) {
        bios_candidates.push_back((rom_p.parent_path() / "stvbios.zip").string());
        if (rom_p.parent_path().has_parent_path()) {
            bios_candidates.push_back((rom_p.parent_path().parent_path() / "bios" / "stvbios.zip").string());
        }
    }

    std::vector<const char *> bios_order;
    if (region == StvRegion::USA) {
        bios_order = {"epr-17952a.ic8", "epr-17741a.ic8", "epr-17951a.ic8", "epr-17954a.ic8", "epr-17953a.ic8"};
    } else if (region == StvRegion::Europe) {
        bios_order = {"epr-17954a.ic8", "epr-17952a.ic8", "epr-17951a.ic8", "epr-17740a.ic8"};
    } else {
        bios_order = {"epr-17951a.ic8", "epr-17740a.ic8", "epr-17740.ic8", "epr-17952a.ic8", "epr-17954a.ic8"};
    }

    std::vector<uint8_t> bios_raw;
    std::vector<uint8_t> default_nv;

    for (const std::string &cand : bios_candidates) {
        std::error_code ec;
        if (!fs::is_regular_file(cand, ec)) continue;
        ZipReader bzip;
        if (!bzip.Open(cand)) continue;
        for (const char *bname : bios_order) {
            if (const ZipEntry *e = bzip.FindByExactName(bname)) {
                if (bzip.Extract(*e, bios_raw) && bios_raw.size() >= kStvBiosSize) {
                    bios_name_ = bname;
                    break;
                }
                bios_raw.clear();
            }
        }
        if (const ZipEntry *nve = bzip.FindByExactName("stvbios.nv")) {
            bzip.Extract(*nve, default_nv);
        }
        if (bios_raw.size() >= kStvBiosSize) break;
    }

    if (bios_raw.size() < kStvBiosSize && !bios_dir.empty()) {
        for (const char *bname : bios_order) {
            fs::path p = fs::path(bios_dir) / bname;
            if (read_file_raw(p.string(), bios_raw) && bios_raw.size() >= kStvBiosSize) {
                bios_name_ = bname;
                break;
            }
            bios_raw.clear();
        }
        if (default_nv.empty()) {
            read_file_raw((fs::path(bios_dir) / "stvbios.nv").string(), default_nv);
        }
    }

    if (bios_raw.size() < kStvBiosSize) {
        return fail("Missing ST-V BIOS (stvbios.zip with epr-17951a.ic8 / epr-17952a.ic8 / epr-17954a.ic8).");
    }

    // 16-bit WORD_SWAP on 512 KiB ST-V BIOS before loading into big-endian Saturn IPL
    std::array<uint8_t, ymir::sys::kIPLSize> ipl{};
    for (size_t i = 0; i + 1 < kStvBiosSize; i += 2) {
        ipl[i + 0] = bios_raw[i + 1];
        ipl[i + 1] = bios_raw[i + 0];
    }
    saturn.LoadIPL(ipl);

    // 3. Initialize 93C46 Serial EEPROM (<save_dir>/<stem>.nv)
    // MAME stvbios.nv is preconfigured for Multi-Cart mode (0x1B bit 5 == 0), which causes
    // Stand-Alone cartridges ("CART-A", e.g. Columns '97) to abort with a MULTI-CART error.
    // Use stvbios.nv only for strictly Multi-Cart ("CART-M  ") titles; otherwise start with a
    // blank 0xFF EEPROM so the real ST-V BIOS formats Stand-Alone factory defaults automatically.
    std::string cart_mode;
    if (!placed_13 && impl_->rom.size() > 0x200040u && impl_->rom[0x200000u] == 'S') {
        for (size_t i = 0; i < 8u; ++i) {
            cart_mode.push_back(static_cast<char>(impl_->rom[0x200038u + i]));
        }
    } else {
        for (size_t i = 0; i < 8u && (0x38u + i) * 2u + 1u < impl_->rom.size(); ++i) {
            cart_mode.push_back(static_cast<char>(impl_->rom[(0x38u + i) * 2u + 1u]));
        }
    }
    const bool use_multicart_nv = (cart_mode.rfind("CART-M", 0) == 0 && cart_mode.rfind("CART-AM", 0) != 0);
    impl_->is_multicart = use_multicart_nv;
    impl_->game_bank = 0x00u;
    nv_path_ = save_dir.empty() ? std::string() : (fs::path(save_dir) / (rom_stem_ + ".nv")).string();
    impl_->eeprom.InitDefault((use_multicart_nv && !default_nv.empty()) ? default_nv.data() : nullptr,
                              use_multicart_nv ? default_nv.size() : 0u);
    if (!nv_path_.empty()) {
        impl_->eeprom.LoadFromFile(nv_path_);
    }

    // 4. Configure SMPC area code and ST-V PDR hook
    uint8_t area_code = static_cast<uint8_t>(region);
    if (!region_known) {
        if (bios_name_.rfind("epr-17952", 0) == 0 || bios_name_.rfind("epr-17741", 0) == 0) area_code = 0x04u;
        else if (bios_name_.rfind("epr-17954", 0) == 0) area_code = 0x0Cu;
        else area_code = 0x01u;
    }
    saturn.SMPC.SetAreaCode(area_code);

    ymir::smpc::STVPDRHook hook{};
    hook.user = impl_.get();
    hook.onWritePDR1 = &Impl::OnWritePDR1;
    hook.onReadPDR2  = &Impl::OnReadPDR2;
    hook.onWritePDR2 = &Impl::OnWritePDR2;
    hook.m68kResetViaPDR2 = true;
    saturn.SMPC.SetSTVPDRHook(hook);

    // 4b. Initialize Sega 315-5881 decryption chip if cartridge uses it (e.g. Radiant Silvergun)
    impl_->use_5881 = (layout != nullptr && layout->crypt_5881_key != 0u);
    std::memset(impl_->a_bus, 0, sizeof(impl_->a_bus));
    impl_->abus_protenable = 0u;
    impl_->abus_protkey = 0u;
    if (impl_->use_5881) {
        auto *self_ptr = impl_.get();
        impl_->crypt_5881.Init(layout->crypt_5881_key, [self_ptr](uint32_t addr) -> uint16_t {
            const uint32_t byte_off = addr * 2u;
            if (byte_off + 1u >= self_ptr->rom.size()) return 0xFFFFu;
            const uint16_t dat = ::util::ReadBE<uint16_t>(&self_ptr->rom[byte_off]);
            return static_cast<uint16_t>(((dat & 0xFF00u) >> 8u) | ((dat & 0x00FFu) << 8u));
        });
    }

    // 5. Map 48 MiB ROM onto s.mainBus (0x02000000..0x04FFFFFF), with 315-5881 at 0x04FFFFF0..0x04FFFFFF
    saturn.mainBus.MapBoth(
        kStvCartBase, kStvCartEnd, impl_.get(),
        [](uint32_t address, void *ctx) -> uint8_t {
            auto *self = static_cast<Impl *>(ctx);
            if (self->game_bank != 0u) return 0xFFu;
            if (self->use_5881 && address >= 0x04FFFFF0u) {
                const uint32_t v = self->ReadProt32((address - 0x04FFFFF0u) >> 2u);
                return static_cast<uint8_t>((v >> ((3u - (address & 3u)) * 8u)) & 0xFFu);
            }
            const uint32_t off = address - kStvCartBase;
            return (off < self->rom.size()) ? self->rom[off] : 0xFFu;
        },
        [](uint32_t address, void *ctx) -> uint16_t {
            auto *self = static_cast<Impl *>(ctx);
            if (self->game_bank != 0u) return 0xFFFFu;
            if (self->use_5881 && address >= 0x04FFFFF0u) {
                const uint32_t v = self->ReadProt32((address - 0x04FFFFF0u) >> 2u);
                return static_cast<uint16_t>((address & 2u) ? (v & 0xFFFFu) : (v >> 16u));
            }
            const uint32_t off = address - kStvCartBase;
            return (off + 1u < self->rom.size()) ? ::util::ReadBE<uint16_t>(&self->rom[off]) : 0xFFFFu;
        },
        [](uint32_t address, void *ctx) -> uint32_t {
            auto *self = static_cast<Impl *>(ctx);
            if (self->game_bank != 0u) return 0xFFFFFFFFu;
            if (self->use_5881 && address >= 0x04FFFFF0u) {
                return self->ReadProt32((address - 0x04FFFFF0u) >> 2u);
            }
            const uint32_t off = address - kStvCartBase;
            return (off + 3u < self->rom.size()) ? ::util::ReadBE<uint32_t>(&self->rom[off]) : 0xFFFFFFFFu;
        },
        [](uint32_t address, uint8_t value, void *ctx) {
            auto *self = static_cast<Impl *>(ctx);
            if (self->use_5881 && address >= 0x04FFFFF0u) {
                const uint32_t shift = (3u - (address & 3u)) * 8u;
                self->WriteProt32((address - 0x04FFFFF0u) >> 2u, static_cast<uint32_t>(value) << shift, 0xFFu << shift);
            }
        },
        [](uint32_t address, uint16_t value, void *ctx) {
            auto *self = static_cast<Impl *>(ctx);
            if (self->use_5881 && address >= 0x04FFFFF0u) {
                const bool lo = (address & 2u) != 0u;
                self->WriteProt32((address - 0x04FFFFF0u) >> 2u,
                                  lo ? static_cast<uint32_t>(value) : (static_cast<uint32_t>(value) << 16u),
                                  lo ? 0x0000FFFFu : 0xFFFF0000u);
            }
        },
        [](uint32_t address, uint32_t value, void *ctx) {
            auto *self = static_cast<Impl *>(ctx);
            if (self->use_5881 && address >= 0x04FFFFF0u) {
                self->WriteProt32((address - 0x04FFFFF0u) >> 2u, value, 0xFFFFFFFFu);
            }
        });

    // 6. Map Sega 315-5649 IOGA onto s.mainBus (0x00400000..0x0040003F within 64 KiB page)
    saturn.mainBus.MapBoth(
        kStvIogaBase, kStvIogaPageEnd, impl_.get(),
        [](uint32_t address, void *ctx) -> uint8_t {
            return static_cast<Impl *>(ctx)->ReadIoga8(address);
        },
        [](uint32_t address, void *ctx) -> uint16_t {
            auto *self = static_cast<Impl *>(ctx);
            return static_cast<uint16_t>(
                (static_cast<uint16_t>(self->ReadIoga8(address)) << 8u) |
                static_cast<uint16_t>(self->ReadIoga8(address + 1u)));
        },
        [](uint32_t address, void *ctx) -> uint32_t {
            auto *self = static_cast<Impl *>(ctx);
            return (static_cast<uint32_t>(self->ReadIoga8(address + 0u)) << 24u) |
                   (static_cast<uint32_t>(self->ReadIoga8(address + 1u)) << 16u) |
                   (static_cast<uint32_t>(self->ReadIoga8(address + 2u)) << 8u) |
                   static_cast<uint32_t>(self->ReadIoga8(address + 3u));
        },
        [](uint32_t address, uint8_t value, void *ctx) {
            static_cast<Impl *>(ctx)->WriteIoga8(address, value);
        },
        [](uint32_t address, uint16_t value, void *ctx) {
            auto *self = static_cast<Impl *>(ctx);
            self->WriteIoga8(address + 0u, static_cast<uint8_t>(value >> 8u));
            self->WriteIoga8(address + 1u, static_cast<uint8_t>(value & 0xFFu));
        },
        [](uint32_t address, uint32_t value, void *ctx) {
            auto *self = static_cast<Impl *>(ctx);
            self->WriteIoga8(address + 0u, static_cast<uint8_t>((value >> 24u) & 0xFFu));
            self->WriteIoga8(address + 1u, static_cast<uint8_t>((value >> 16u) & 0xFFu));
            self->WriteIoga8(address + 2u, static_cast<uint8_t>((value >> 8u) & 0xFFu));
            self->WriteIoga8(address + 3u, static_cast<uint8_t>(value & 0xFFu));
        });

    // Single reset is performed by storm_saturn_load_game after controllers, SCSP, VDP, and JIT hooks attach (SAT-011)
    return true;
}

void StvArcadeMachine::Detach(ymir::Saturn &saturn) {
    if (impl_) {
        impl_->bank_cb_user = nullptr;
        impl_->bank_cb = nullptr;
    }
    saturn.SMPC.ClearSTVPDRHook();
}

const uint8_t *StvArcadeMachine::RomData() const {
    return (impl_ && !impl_->rom.empty()) ? impl_->rom.data() : nullptr;
}

size_t StvArcadeMachine::RomSize() const {
    return impl_ ? impl_->rom.size() : 0u;
}

uint8_t StvArcadeMachine::GameBank() const {
    return impl_ ? impl_->game_bank : 0u;
}

void StvArcadeMachine::SetBankChangeCallback(void *user, BankChangeCb cb) {
    if (!impl_) return;
    impl_->bank_cb_user = user;
    impl_->bank_cb = cb;
}

void StvArcadeMachine::SetInputs(int port, const StvPadInput &pad) {
    if (port == 0) {
        impl_->pad1 = pad;
    } else if (port == 1) {
        impl_->pad2 = pad;
    }
}

bool StvArcadeMachine::SaveNvram() const {
    if (nv_path_.empty()) return true;
    return impl_->eeprom.SaveToFile(nv_path_);
}

bool StvArcadeMachine::ReloadNvram() {
    if (nv_path_.empty()) return false;
    return impl_->eeprom.LoadFromFile(nv_path_);
}

} // namespace storm::stv
