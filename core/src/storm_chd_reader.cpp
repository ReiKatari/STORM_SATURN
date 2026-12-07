#include "storm_internal.hpp"

extern "C" {
#include "libchdr/chd.h"
#include "rc_hash.h"
#include "rc_consoles.h"
#include "../third_party/rcheevos/src/util/md5.h"
}

#include <algorithm>
#include <cctype>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

#ifdef _WIN32
#include <windows.h>
#include <direct.h>
#else
#include <sys/stat.h>
#include <unistd.h>
#endif

namespace storm {

FILE* storm_fopen_utf8(const char* path, const char* mode) {
    if (!path || !path[0] || !mode) return nullptr;
#ifdef _WIN32
    int wlen = MultiByteToWideChar(CP_UTF8, 0, path, -1, nullptr, 0);
    int mlen = MultiByteToWideChar(CP_UTF8, 0, mode, -1, nullptr, 0);
    if (wlen > 0 && mlen > 0) {
        std::wstring wpath(static_cast<size_t>(wlen), L'\0');
        std::wstring wmode(static_cast<size_t>(mlen), L'\0');
        MultiByteToWideChar(CP_UTF8, 0, path, -1, wpath.data(), wlen);
        MultiByteToWideChar(CP_UTF8, 0, mode, -1, wmode.data(), mlen);
        FILE* f = _wfopen(wpath.c_str(), wmode.c_str());
        if (f) return f;
    }
#endif
    return std::fopen(path, mode);
}

bool storm_file_exists_utf8(const char* path) {
    FILE* f = storm_fopen_utf8(path, "rb");
    if (!f) return false;
    std::fclose(f);
    return true;
}

uint64_t storm_file_size_utf8(const char* path) {
    FILE* f = storm_fopen_utf8(path, "rb");
    if (!f) return 0;
#ifdef _WIN32
    _fseeki64(f, 0, SEEK_END);
    __int64 sz = _ftelli64(f);
#else
    fseeko(f, 0, SEEK_END);
    off_t sz = ftello(f);
#endif
    std::fclose(f);
    return (sz > 0) ? static_cast<uint64_t>(sz) : 0ULL;
}

bool storm_read_file_bytes(const char* path, std::vector<uint8_t>& out) {
    out.clear();
    FILE* f = storm_fopen_utf8(path, "rb");
    if (!f) return false;
#ifdef _WIN32
    _fseeki64(f, 0, SEEK_END);
    __int64 sz = _ftelli64(f);
    _fseeki64(f, 0, SEEK_SET);
#else
    fseeko(f, 0, SEEK_END);
    off_t sz = ftello(f);
    fseeko(f, 0, SEEK_SET);
#endif
    if (sz <= 0 || sz > 256LL * 1024LL * 1024LL) {
        std::fclose(f);
        return false;
    }
    out.resize(static_cast<size_t>(sz));
    size_t got = std::fread(out.data(), 1, out.size(), f);
    std::fclose(f);
    out.resize(got);
    return got > 0;
}

bool storm_write_file_bytes(const char* path, const void* data, size_t size) {
    if (!path || !path[0] || (!data && size > 0)) return false;
    FILE* f = storm_fopen_utf8(path, "wb");
    if (!f) return false;
    size_t wrote = size > 0 ? std::fwrite(data, 1, size, f) : 0;
    std::fclose(f);
    return wrote == size;
}

bool storm_mkdir_utf8(const char* path) {
    if (!path || !path[0]) return false;
#ifdef _WIN32
    int wlen = MultiByteToWideChar(CP_UTF8, 0, path, -1, nullptr, 0);
    if (wlen <= 0) return false;
    std::wstring wpath(static_cast<size_t>(wlen), L'\0');
    MultiByteToWideChar(CP_UTF8, 0, path, -1, wpath.data(), wlen);
    if (CreateDirectoryW(wpath.c_str(), nullptr)) return true;
    return GetLastError() == ERROR_ALREADY_EXISTS;
#else
    if (mkdir(path, 0755) == 0) return true;
    struct stat st{};
    return stat(path, &st) == 0 && S_ISDIR(st.st_mode);
#endif
}

std::string storm_to_lower(const std::string& s) {
    std::string out = s;
    for (char& c : out) {
        c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    }
    return out;
}

std::string storm_ext_lower(const char* path) {
    if (!path) return {};
    std::string s(path);
    auto slash = s.find_last_of("/\\");
    auto dot = s.rfind('.');
    if (dot == std::string::npos) return {};
    if (slash != std::string::npos && dot < slash) return {};
    return storm_to_lower(s.substr(dot));
}

std::string storm_join_path(const std::string& dir, const std::string& name) {
    if (dir.empty()) return name;
    char back = dir.back();
    if (back == '/' || back == '\\') return dir + name;
#ifdef _WIN32
    return dir + "\\" + name;
#else
    return dir + "/" + name;
#endif
}

static std::string dirname_of(const std::string& path) {
    auto slash = path.find_last_of("/\\");
    if (slash == std::string::npos) return {};
    return path.substr(0, slash);
}

static bool is_abs_path(const std::string& p) {
    if (p.empty()) return false;
    if (p[0] == '/' || p[0] == '\\') return true;
    if (p.size() >= 2 && std::isalpha(static_cast<unsigned char>(p[0])) && p[1] == ':') return true;
    return false;
}

std::vector<std::string> parse_m3u_playlist(const char* m3u_path) {
    std::vector<std::string> entries;
    if (!m3u_path || !m3u_path[0]) return entries;
    std::vector<uint8_t> raw;
    if (!storm_read_file_bytes(m3u_path, raw)) return entries;

    std::string text(reinterpret_cast<const char*>(raw.data()), raw.size());
    std::string base_dir = dirname_of(m3u_path);

    size_t pos = 0;
    while (pos < text.size()) {
        size_t nl = text.find_first_of("\r\n", pos);
        std::string line = (nl == std::string::npos) ? text.substr(pos) : text.substr(pos, nl - pos);
        pos = (nl == std::string::npos) ? text.size() : (nl + 1);

        // Trim whitespace & UTF-8 BOM
        if (line.size() >= 3 && static_cast<unsigned char>(line[0]) == 0xEF &&
            static_cast<unsigned char>(line[1]) == 0xBB &&
            static_cast<unsigned char>(line[2]) == 0xBF) {
            line.erase(0, 3);
        }
        while (!line.empty() && std::isspace(static_cast<unsigned char>(line.front()))) line.erase(line.begin());
        while (!line.empty() && std::isspace(static_cast<unsigned char>(line.back()))) line.pop_back();
        if (line.empty() || line[0] == '#') continue;

        if (!is_abs_path(line) && !base_dir.empty()) {
            entries.push_back(storm_join_path(base_dir, line));
        } else {
            entries.push_back(line);
        }
    }
    return entries;
}

bool compute_file_md5_hex(const char* path, char out_hex33[33], uint64_t* out_size) {
    if (out_hex33) out_hex33[0] = '\0';
    if (out_size) *out_size = 0;
    FILE* f = storm_fopen_utf8(path, "rb");
    if (!f) return false;

    md5_state_t md5;
    md5_init(&md5);
    uint8_t buf[16384];
    uint64_t total = 0;
    while (true) {
        size_t n = std::fread(buf, 1, sizeof(buf), f);
        if (n > 0) {
            md5_append(&md5, buf, static_cast<int>(n));
            total += n;
        }
        if (n < sizeof(buf)) break;
    }
    std::fclose(f);

    uint8_t digest[16]{};
    md5_finish(&md5, digest);
    if (out_hex33) {
        static const char hex[] = "0123456789abcdef";
        for (int i = 0; i < 16; ++i) {
            out_hex33[i * 2 + 0] = hex[(digest[i] >> 4) & 0xF];
            out_hex33[i * 2 + 1] = hex[digest[i] & 0xF];
        }
        out_hex33[32] = '\0';
    }
    if (out_size) *out_size = total;
    return total > 0;
}

namespace {

// UTF-8 safe file reader for rcheevos
void* RC_CCONV storm_rc_fopen(const char* path_utf8) {
    return static_cast<void*>(storm_fopen_utf8(path_utf8, "rb"));
}

void RC_CCONV storm_rc_fseek(void* file_handle, int64_t offset, int origin) {
    if (!file_handle) return;
    FILE* f = static_cast<FILE*>(file_handle);
#ifdef _WIN32
    _fseeki64(f, offset, origin);
#else
    fseeko(f, static_cast<off_t>(offset), origin);
#endif
}

int64_t RC_CCONV storm_rc_ftell(void* file_handle) {
    if (!file_handle) return 0;
    FILE* f = static_cast<FILE*>(file_handle);
#ifdef _WIN32
    return _ftelli64(f);
#else
    return static_cast<int64_t>(ftello(f));
#endif
}

size_t RC_CCONV storm_rc_fread(void* file_handle, void* buffer, size_t requested_bytes) {
    if (!file_handle || !buffer || requested_bytes == 0) return 0;
    return std::fread(buffer, 1, requested_bytes, static_cast<FILE*>(file_handle));
}

void RC_CCONV storm_rc_fclose(void* file_handle) {
    if (file_handle) std::fclose(static_cast<FILE*>(file_handle));
}

// CHD track handle + fallback delegator for rcheevos cdreader
struct ChdTrackHandle {
    bool is_chd = false;
    // Fallback handle (default rc_hash cdreader)
    rc_hash_cdreader_t fallback_reader{};
    void* fallback_handle = nullptr;

    // CHD state
    FILE* fp = nullptr;
    chd_file* chd = nullptr;
    uint32_t hunk_bytes = 0;
    uint32_t unit_bytes = 0;
    uint32_t frames_per_hunk = 0;
    uint32_t total_hunks = 0;
    uint32_t track_start_frame = 0;
    uint32_t track_frames = 0;
    uint32_t first_sector = 0;
    uint32_t sector_data_size = 2048;
    int forced_header_offset = -1; // -1 = auto detect sync header
    uint32_t cached_hunk_idx = UINT32_MAX;
    std::vector<uint8_t> hunk_buf;
};

static std::string resolve_companion_disc_path(const char* path, int depth = 0) {
    if (!path || depth > 2) return {};
    std::string ext = storm_ext_lower(path);
    if (ext == ".m3u") {
        auto list = parse_m3u_playlist(path);
        if (!list.empty()) return resolve_companion_disc_path(list[0].c_str(), depth + 1);
    } else if (ext == ".ccd") {
        std::string s(path);
        auto dot = s.rfind('.');
        if (dot != std::string::npos) {
            static const char* const kCcdExts[] = { ".img", ".IMG", ".bin", ".BIN", ".iso", ".ISO" };
            for (const char* ce : kCcdExts) {
                std::string cand = s.substr(0, dot) + ce;
                if (storm_file_exists_utf8(cand.c_str())) return cand;
            }
        }
    } else if (ext == ".mds") {
        std::string s(path);
        auto dot = s.rfind('.');
        if (dot != std::string::npos) {
            static const char* const kMdsExts[] = { ".mdf", ".MDF", ".bin", ".BIN", ".iso", ".ISO" };
            for (const char* me : kMdsExts) {
                std::string cand = s.substr(0, dot) + me;
                if (storm_file_exists_utf8(cand.c_str())) return cand;
            }
        }
    }
    return path;
}

static bool parse_chd_track_meta(const char* meta, int& out_track, std::string& out_type,
                                 int& out_frames, int& out_pregap, std::string& out_pgtype) {
    out_track = 0;
    out_type.clear();
    out_frames = 0;
    out_pregap = 0;
    out_pgtype.clear();

    char type_buf[64]{};
    char sub_buf[64]{};
    char pgtype_buf[64]{};
    char pgsub_buf[64]{};
    int postgap = 0;
    int pad = 0;

    if (std::sscanf(meta, "TRACK:%d TYPE:%63s SUBTYPE:%63s FRAMES:%d PREGAP:%d PGTYPE:%63s PGSUB:%63s POSTGAP:%d",
                    &out_track, type_buf, sub_buf, &out_frames, &out_pregap, pgtype_buf, pgsub_buf, &postgap) >= 4) {
        out_type = type_buf;
        out_pgtype = pgtype_buf;
        return true;
    }
    if (std::sscanf(meta, "TRACK:%d TYPE:%63s SUBTYPE:%63s FRAMES:%d PAD:%d PREGAP:%d PGTYPE:%63s PGSUB:%63s POSTGAP:%d",
                    &out_track, type_buf, sub_buf, &out_frames, &pad, &out_pregap, pgtype_buf, pgsub_buf, &postgap) >= 4) {
        out_type = type_buf;
        out_pgtype = pgtype_buf;
        return true;
    }
    if (std::sscanf(meta, "TRACK:%d TYPE:%63s SUBTYPE:%63s FRAMES:%d",
                    &out_track, type_buf, sub_buf, &out_frames) >= 4) {
        out_type = type_buf;
        return true;
    }
    return false;
}

void* RC_CCONV storm_cd_open_track_iterator(const char* path, uint32_t track, const rc_hash_iterator_t* iterator) {
    std::string resolved = resolve_companion_disc_path(path);
    std::string ext = storm_ext_lower(resolved.c_str());

    if (ext != ".chd") {
        auto* h = new ChdTrackHandle();
        h->is_chd = false;
        rc_hash_get_default_cdreader(&h->fallback_reader);
        if (h->fallback_reader.open_track_iterator) {
            h->fallback_handle = h->fallback_reader.open_track_iterator(resolved.c_str(), track, iterator);
        } else if (h->fallback_reader.open_track) {
            h->fallback_handle = h->fallback_reader.open_track(resolved.c_str(), track);
        }
        if (!h->fallback_handle) {
            delete h;
            return nullptr;
        }
        return h;
    }

    FILE* fp = storm_fopen_utf8(resolved.c_str(), "rb");
    if (!fp) return nullptr;

    chd_file* chd = nullptr;
    if (chd_open_file(fp, CHD_OPEN_READ, nullptr, &chd) != CHDERR_NONE || !chd) {
        std::fclose(fp);
        return nullptr;
    }

    const chd_header* hdr = chd_get_header(chd);
    if (!hdr || hdr->hunkbytes == 0 || hdr->unitbytes == 0) {
        chd_close(chd);
        std::fclose(fp);
        return nullptr;
    }

    uint32_t cur_chd_frame = 0;
    bool found = false;
    uint32_t found_start = 0;
    uint32_t found_frames = 0;
    std::string found_type;
    uint32_t best_frames = 0;

    for (uint32_t idx = 0; idx < 256; ++idx) {
        char meta[512]{};
        uint32_t rlen = 0;
        uint32_t rtag = 0;
        uint8_t rflags = 0;
        chd_error err = chd_get_metadata(chd, CDROM_TRACK_METADATA2_TAG, idx, meta, sizeof(meta) - 1, &rlen, &rtag, &rflags);
        if (err != CHDERR_NONE) {
            err = chd_get_metadata(chd, CDROM_TRACK_METADATA_TAG, idx, meta, sizeof(meta) - 1, &rlen, &rtag, &rflags);
        }
        if (err != CHDERR_NONE) break;
        meta[std::min<size_t>(rlen, sizeof(meta) - 1)] = '\0';

        int trk = 0, frames = 0, pregap = 0;
        std::string type, pgtype;
        if (!parse_chd_track_meta(meta, trk, type, frames, pregap, pgtype)) continue;

        bool is_data = (type.find("AUDIO") == std::string::npos);
        // CHDMAN pads each track's stored frame count to 4 frames (CD_TRACK_PADDING = 4)
        uint32_t padded_frames = static_cast<uint32_t>((frames + 3) & ~3);

        // If pregap is stored inside CHD (pgtype starts with 'V'), skip pregap sectors to land on track index 01
        uint32_t data_offset_in_track = 0;
        if (!pgtype.empty() && (pgtype[0] == 'V' || pgtype[0] == 'v') && pregap > 0) {
            data_offset_in_track = static_cast<uint32_t>(pregap);
        }

        bool match = false;
        if (track == RC_HASH_CDTRACK_FIRST_DATA) {
            match = is_data && !found;
        } else if (track == RC_HASH_CDTRACK_LAST) {
            match = true;
        } else if (track == RC_HASH_CDTRACK_LARGEST) {
            if (static_cast<uint32_t>(frames) > best_frames) {
                best_frames = static_cast<uint32_t>(frames);
                match = true;
            }
        } else if (track == RC_HASH_CDTRACK_FIRST_OF_SECOND_SESSION) {
            match = is_data && trk > 1 && !found;
        } else {
            match = (static_cast<uint32_t>(trk) == track);
        }

        if (match) {
            found = true;
            found_start = cur_chd_frame + data_offset_in_track;
            found_frames = static_cast<uint32_t>(frames > static_cast<int>(data_offset_in_track)
                                                 ? (frames - static_cast<int>(data_offset_in_track))
                                                 : frames);
            found_type = type;
            if (track != RC_HASH_CDTRACK_LAST && track != RC_HASH_CDTRACK_LARGEST) {
                break;
            }
        }
        cur_chd_frame += padded_frames;
    }

    if (!found) {
        // Fallback for single-track CHD without CHT2/CHTR metadata
        if (track == 1 || track == RC_HASH_CDTRACK_FIRST_DATA || track == RC_HASH_CDTRACK_LARGEST) {
            found = true;
            found_start = 0;
            found_frames = static_cast<uint32_t>(hdr->logicalbytes / hdr->unitbytes);
            found_type = "MODE1_RAW";
        } else {
            chd_close(chd);
            std::fclose(fp);
            return nullptr;
        }
    }

    auto* h = new ChdTrackHandle();
    h->is_chd = true;
    h->fp = fp;
    h->chd = chd;
    h->hunk_bytes = hdr->hunkbytes;
    h->unit_bytes = hdr->unitbytes;
    h->frames_per_hunk = std::max<uint32_t>(1u, hdr->hunkbytes / hdr->unitbytes);
    h->total_hunks = hdr->totalhunks;
    h->track_start_frame = found_start;
    h->track_frames = found_frames;
    h->first_sector = 0;
    h->hunk_buf.resize(hdr->hunkbytes);

    if (found_type == "MODE1" || found_type == "MODE2_FORM1") {
        h->forced_header_offset = 0;
    } else if (found_type == "MODE2_FORM_MIX" || found_type == "MODE2") {
        h->forced_header_offset = 8;
    } else {
        h->forced_header_offset = -1; // raw 2352: inspect sync + mode byte
    }
    return h;
}

void* RC_CCONV storm_cd_open_track(const char* path, uint32_t track) {
    return storm_cd_open_track_iterator(path, track, nullptr);
}

size_t RC_CCONV storm_cd_read_sector(void* track_handle, uint32_t sector, void* buffer, size_t requested_bytes) {
    auto* h = static_cast<ChdTrackHandle*>(track_handle);
    if (!h || !buffer || requested_bytes == 0) return 0;

    if (!h->is_chd) {
        if (!h->fallback_handle || !h->fallback_reader.read_sector) return 0;
        return h->fallback_reader.read_sector(h->fallback_handle, sector, buffer, requested_bytes);
    }

    uint8_t* dst = static_cast<uint8_t*>(buffer);
    size_t total_read = 0;
    uint32_t cur_sector = sector;

    while (total_read < requested_bytes) {
        if (cur_sector < h->first_sector) break;
        uint32_t rel_sector = cur_sector - h->first_sector;
        if (h->track_frames > 0 && rel_sector >= h->track_frames) break;

        uint32_t chd_frame = h->track_start_frame + rel_sector;
        uint32_t hunk_idx = chd_frame / h->frames_per_hunk;
        uint32_t frame_in_hunk = chd_frame % h->frames_per_hunk;
        if (hunk_idx >= h->total_hunks) break;

        if (h->cached_hunk_idx != hunk_idx) {
            if (chd_read(h->chd, hunk_idx, h->hunk_buf.data()) != CHDERR_NONE) {
                break;
            }
            h->cached_hunk_idx = hunk_idx;
        }

        const uint8_t* frame_ptr = h->hunk_buf.data() + static_cast<size_t>(frame_in_hunk) * h->unit_bytes;
        uint32_t data_offset = 0;
        if (h->forced_header_offset >= 0) {
            data_offset = static_cast<uint32_t>(h->forced_header_offset);
        } else {
            static const uint8_t kSync[12] = {0x00, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0x00};
            if (h->unit_bytes >= 2352 && std::memcmp(frame_ptr, kSync, 12) == 0) {
                uint8_t mode = frame_ptr[15];
                data_offset = (mode == 2) ? 24u : 16u;
            } else {
                data_offset = 0u;
            }
        }

        if (data_offset + h->sector_data_size > h->unit_bytes) break;
        size_t chunk = std::min<size_t>(requested_bytes - total_read, h->sector_data_size);
        std::memcpy(dst + total_read, frame_ptr + data_offset, chunk);
        total_read += chunk;
        ++cur_sector;
    }

    return total_read;
}

uint32_t RC_CCONV storm_cd_first_track_sector(void* track_handle) {
    auto* h = static_cast<ChdTrackHandle*>(track_handle);
    if (!h) return 0;
    if (!h->is_chd) {
        if (h->fallback_handle && h->fallback_reader.first_track_sector) {
            return h->fallback_reader.first_track_sector(h->fallback_handle);
        }
        return 0;
    }
    return h->first_sector;
}

void RC_CCONV storm_cd_close_track(void* track_handle) {
    auto* h = static_cast<ChdTrackHandle*>(track_handle);
    if (!h) return;
    if (!h->is_chd) {
        if (h->fallback_handle && h->fallback_reader.close_track) {
            h->fallback_reader.close_track(h->fallback_handle);
        }
    } else {
        if (h->chd) chd_close(h->chd);
        if (h->fp) std::fclose(h->fp);
    }
    delete h;
}

static rc_hash_cdreader_t make_storm_cdreader() {
    rc_hash_cdreader_t r{};
    r.open_track = storm_cd_open_track;
    r.read_sector = storm_cd_read_sector;
    r.close_track = storm_cd_close_track;
    r.first_track_sector = storm_cd_first_track_sector;
    r.open_track_iterator = storm_cd_open_track_iterator;
    return r;
}

static rc_hash_filereader_t make_storm_filereader() {
    rc_hash_filereader_t r{};
    r.open = storm_rc_fopen;
    r.seek = storm_rc_fseek;
    r.tell = storm_rc_ftell;
    r.read = storm_rc_fread;
    r.close = storm_rc_fclose;
    return r;
}

static std::string extract_trimmed_ascii(const uint8_t* data, size_t len) {
    std::string out;
    out.reserve(len);
    for (size_t i = 0; i < len; ++i) {
        uint8_t c = data[i];
        if (c == '\0') break;
        if (c >= 0x20 && c < 0x7F) {
            out.push_back(static_cast<char>(c));
        } else {
            out.push_back(' ');
        }
    }
    while (!out.empty() && std::isspace(static_cast<unsigned char>(out.front()))) out.erase(out.begin());
    while (!out.empty() && std::isspace(static_cast<unsigned char>(out.back()))) out.pop_back();
    return out;
}

static void copy_trunc(char* dst, size_t cap, const std::string& src) {
    if (!dst || cap == 0) return;
    std::snprintf(dst, cap, "%s", src.c_str());
}

static int detect_recommended_cart(const std::string& product_id, const std::string& title) {
    std::string pid = storm_to_lower(product_id);
    std::string ttl = storm_to_lower(title);

    // Specific ROM cartridges
    if (pid.find("t-3101g") != std::string::npos || pid.find("mk-81088") != std::string::npos ||
        ((ttl.find("king of fighters") != std::string::npos || ttl.find("kof") != std::string::npos) &&
         ttl.find("95") != std::string::npos)) {
        return STORM_SATURN_CART_ROM_KOF95;
    }
    if (pid.find("t-13308g") != std::string::npos || ttl.find("ultraman") != std::string::npos) {
        return STORM_SATURN_CART_ROM_ULTRAMAN;
    }

    // 4 MB Expansion RAM titles
    static const char* k4MbPids[] = {
        "t-1226g", // Vampire Savior
        "t-1215g", "t-1220g", // X-Men vs. Street Fighter
        "t-1238g", // Marvel Super Heroes vs. Street Fighter
        "t-1246g", // Street Fighter Zero 3
        "t-1248g", // Final Fight Revenge
        "t-16509g", // Astra Superstars
        "t-1245g", // Dungeons & Dragons Collection
        "t-1230g", // Pocket Fighter
    };
    for (const char* p : k4MbPids) {
        if (pid.find(p) != std::string::npos) return STORM_SATURN_CART_EXT_RAM_4MB;
    }
    static const char* k4MbTitles[] = {
        "vampire savior",
        "x-men vs",
        "marvel super heroes vs",
        "street fighter zero 3",
        "street fighter alpha 3",
        "final fight revenge",
        "astra superstars",
        "dungeons & dragons",
        "dungeons and dragons",
        "pocket fighter"
    };
    for (const char* t : k4MbTitles) {
        if (ttl.find(t) != std::string::npos) return STORM_SATURN_CART_EXT_RAM_4MB;
    }

    // 1 MB Expansion RAM titles
    static const char* k1MbPids[] = {
        "t-3111g", // Metal Slug
        "t-3108g", // King of Fighters '96
        "t-3121g", // King of Fighters '97
        "t-3106g", // Real Bout Fatal Fury
        "t-3119g", // Real Bout Fatal Fury Special
        "t-3104g", // Samurai Spirits Zankurou Musouken (III)
        "t-3116g", // Samurai Spirits Amakusa Kourin (IV)
        "t-3105g", // Fatal Fury 3
        "t-9904g", // Cotton 2
        "t-9907g", // Cotton Boomerang
        "t-14411g", // Groove on Fight
        "t-1214g", // Cyberbots
        "t-1212g", // Marvel Super Heroes
        "t-1218g", // Super Puzzle Fighter II X
        "t-14314g", // NOel 3
        "t-16506g", // Waku Waku 7
    };
    for (const char* p : k1MbPids) {
        if (pid.find(p) != std::string::npos) return STORM_SATURN_CART_EXT_RAM_1MB;
    }
    static const char* k1MbTitles[] = {
        "metal slug",
        "king of fighters '96", "king of fighters 96", "kof '96", "kof 96",
        "king of fighters '97", "king of fighters 97", "kof '97", "kof 97",
        "real bout",
        "samurai spirits", "samurai shodown",
        "cotton 2", "cotton boomerang",
        "groove on fight",
        "cyberbots",
        "waku waku 7",
        "fatal fury 3"
    };
    for (const char* t : k1MbTitles) {
        if (ttl.find(t) != std::string::npos) return STORM_SATURN_CART_EXT_RAM_1MB;
    }

    return STORM_SATURN_CART_BACKUP_RAM;
}

static bool is_known_jp_bios_md5(const char* md5) {
    static const char* kValid[] = {
        "85ec9ca47d8f6807718151cbcca8b964", // Sega Saturn BIOS v1.01 (JP)
        "3240872c70984b6cbfda1586cab68dbe", // Sega Saturn BIOS v1.00 (JP)
        "255113ba943c92a54facd25a10fd780c", // Hi-Saturn / V-Saturn (JP)
        "b03503f8a3be72172f46f18ef4021bc5"  // V-Saturn v1.01
    };
    for (const char* h : kValid) {
        if (std::strcmp(md5, h) == 0) return true;
    }
    return false;
}

static bool is_known_us_eu_bios_md5(const char* md5) {
    static const char* kValid[] = {
        "f273555d7d91e8a5a6bfd9bcf066331c", // Sega Saturn BIOS v1.01a (US/EU)
        "af5828fdff51384f99b3c4926be27762", // Sega Saturn BIOS v1.00a (US/EU)
        "3240872c70984b6cbfda1586cab68dbe"  // Multi-region v1.00
    };
    for (const char* h : kValid) {
        if (std::strcmp(md5, h) == 0) return true;
    }
    return false;
}

} // namespace

bool compute_saturn_ra_hash(const char* disc_path, char out_hash33[33]) {
    if (!out_hash33) return false;
    out_hash33[0] = '\0';
    if (!disc_path || !disc_path[0]) return false;

    std::string resolved = resolve_companion_disc_path(disc_path);
    rc_hash_iterator_t iter{};
    rc_hash_initialize_iterator(&iter, resolved.c_str(), nullptr, 0);
    iter.callbacks.filereader = make_storm_filereader();
    iter.callbacks.cdreader = make_storm_cdreader();
    int ok = rc_hash_generate(out_hash33, RC_CONSOLE_SATURN, &iter);
    rc_hash_destroy_iterator(&iter);
    return ok != 0 && out_hash33[0] != '\0';
}

bool inspect_saturn_disc(const char* disc_path, StormSaturnDiscInfo* out_info, bool compute_hash) {
    if (!disc_path || !disc_path[0] || !out_info) return false;
    std::memset(out_info, 0, sizeof(*out_info));
    out_info->disc_number = 1;
    out_info->disc_total = 1;
    out_info->recommended_cart = STORM_SATURN_CART_AUTO;
    out_info->active_core_id = -1;

    std::string ext = storm_ext_lower(disc_path);
    std::string fmt = "UNKNOWN";
    if (ext == ".chd") fmt = "CHD";
    else if (ext == ".cue") fmt = "CUE";
    else if (ext == ".iso") fmt = "ISO";
    else if (ext == ".ccd") fmt = "CCD";
    else if (ext == ".mds") fmt = "MDS";
    else if (ext == ".m3u") fmt = "M3U";
    else if (ext == ".bin") fmt = "BIN";
    else if (ext == ".zip") fmt = "ST-V";
    copy_trunc(out_info->format, sizeof(out_info->format), fmt);

    out_info->file_size_bytes = storm_file_size_utf8(disc_path);

    if (ext == ".m3u") {
        auto playlist = parse_m3u_playlist(disc_path);
        if (!playlist.empty()) {
            out_info->disc_total = static_cast<int>(playlist.size());
        }
    }

    rc_hash_iterator_t iter{};
    std::string resolved = resolve_companion_disc_path(disc_path);
    rc_hash_initialize_iterator(&iter, resolved.c_str(), nullptr, 0);
    iter.callbacks.filereader = make_storm_filereader();
    iter.callbacks.cdreader = make_storm_cdreader();

    void* trk = storm_cd_open_track_iterator(resolved.c_str(), 1, &iter);
    if (!trk) {
        trk = storm_cd_open_track_iterator(resolved.c_str(), RC_HASH_CDTRACK_FIRST_DATA, &iter);
    }

    uint8_t ip_bin[256]{};
    bool has_ip = false;
    if (trk) {
        uint32_t first_sec = storm_cd_first_track_sector(trk);
        size_t got = storm_cd_read_sector(trk, first_sec, ip_bin, sizeof(ip_bin));
        if (got >= 256 && std::memcmp(ip_bin, "SEGA SEGASATURN ", 16) == 0) {
            has_ip = true;
        }
        storm_cd_close_track(trk);
    }
    rc_hash_destroy_iterator(&iter);

    // Direct header-sector fallback for large .iso/.bin/.mdf/.img files (never loads whole disc)
    if (!has_ip && storm_ext_lower(resolved.c_str()) != ".chd") {
        FILE* hf = storm_fopen_utf8(resolved.c_str(), "rb");
        if (hf) {
            uint8_t hdr_buf[4096]{};
            size_t hgot = std::fread(hdr_buf, 1, sizeof(hdr_buf), hf);
            std::fclose(hf);
            if (hgot >= 256 && std::memcmp(hdr_buf, "SEGA SEGASATURN ", 16) == 0) {
                std::memcpy(ip_bin, hdr_buf, 256);
                has_ip = true;
            } else if (hgot >= 272 && std::memcmp(hdr_buf + 16, "SEGA SEGASATURN ", 16) == 0) {
                std::memcpy(ip_bin, hdr_buf + 16, 256);
                has_ip = true;
            } else if (hgot >= 280 && std::memcmp(hdr_buf + 24, "SEGA SEGASATURN ", 16) == 0) {
                std::memcpy(ip_bin, hdr_buf + 24, 256);
                has_ip = true;
            }
        }
    }

    if (has_ip) {
        std::string maker = extract_trimmed_ascii(ip_bin + 0x10, 16);
        std::string prod = extract_trimmed_ascii(ip_bin + 0x20, 10);
        std::string ver = extract_trimmed_ascii(ip_bin + 0x2A, 6);
        while (!ver.empty() && (ver.front() == 'v' || ver.front() == 'V')) {
            ver.erase(ver.begin());
        }
        std::string date = extract_trimmed_ascii(ip_bin + 0x30, 8);
        std::string dev_info = extract_trimmed_ascii(ip_bin + 0x38, 8);
        std::string region = extract_trimmed_ascii(ip_bin + 0x40, 16);
        std::string periph = extract_trimmed_ascii(ip_bin + 0x50, 16);
        std::string title = extract_trimmed_ascii(ip_bin + 0x60, 112);

        copy_trunc(out_info->maker, sizeof(out_info->maker), maker);
        copy_trunc(out_info->product_id, sizeof(out_info->product_id), prod);
        copy_trunc(out_info->version, sizeof(out_info->version), ver);
        copy_trunc(out_info->release_date, sizeof(out_info->release_date), date);
        copy_trunc(out_info->region, sizeof(out_info->region), region);
        copy_trunc(out_info->title, sizeof(out_info->title), title);

        int d_num = 1, d_tot = 1;
        if (std::sscanf(dev_info.c_str(), "CD-%d/%d", &d_num, &d_tot) == 2 && d_tot >= 1) {
            out_info->disc_number = std::clamp(d_num, 1, d_tot);
            out_info->disc_total = std::max(out_info->disc_total, d_tot);
        }

        out_info->supports_3d_pad = (periph.find('A') != std::string::npos) ? 1 : 0;
        out_info->recommended_cart = detect_recommended_cart(prod, title);
    } else {
        // Fallback title from filename
        std::string fn(disc_path);
        auto slash = fn.find_last_of("/\\");
        if (slash != std::string::npos) fn = fn.substr(slash + 1);
        auto dot = fn.rfind('.');
        if (dot != std::string::npos) fn = fn.substr(0, dot);
        copy_trunc(out_info->title, sizeof(out_info->title), fn);
    }

    if (compute_hash) {
        compute_saturn_ra_hash(disc_path, out_info->ra_hash);
    }
    return has_ip || out_info->ra_hash[0] != '\0' || out_info->file_size_bytes > 0;
}

} // namespace storm

extern "C" {

STORM_SATURN_API int storm_saturn_inspect_bios(const char* system_dir, StormSaturnBiosStatus* out_status) {
    if (!system_dir || !system_dir[0] || !out_status) return STORM_ERR_INVALID_ARG;
    std::memset(out_status, 0, sizeof(*out_status));

    std::string dir(system_dir);
    std::string jp_path = storm::storm_join_path(dir, "sega_101.bin");
    std::string us_path = storm::storm_join_path(dir, "mpr-17933.bin");
    std::string gen_path = storm::storm_join_path(dir, "saturn_bios.bin");
    std::string kof_path = storm::storm_join_path(dir, "mpr-18811-mx.ic1");
    std::string ult_path = storm::storm_join_path(dir, "mpr-19367-mx.ic1");
    std::string stv_path = storm::storm_join_path(dir, "stvbios.zip");

    uint64_t sz = 0;
    if (storm::compute_file_md5_hex(jp_path.c_str(), out_status->jp_md5, &sz) && sz >= 512u * 1024u) {
        out_status->has_jp_bios = 1;
        out_status->jp_md5_valid = storm::is_known_jp_bios_md5(out_status->jp_md5) ? 1 : 0;
    }
    if (storm::compute_file_md5_hex(us_path.c_str(), out_status->us_eu_md5, &sz) && sz >= 512u * 1024u) {
        out_status->has_us_eu_bios = 1;
        out_status->us_eu_md5_valid = storm::is_known_us_eu_bios_md5(out_status->us_eu_md5) ? 1 : 0;
    }
    if (storm::compute_file_md5_hex(gen_path.c_str(), out_status->generic_md5, &sz) && sz >= 512u * 1024u) {
        out_status->has_generic_bios = 1;
    }

    out_status->has_kof95_rom = storm::storm_file_exists_utf8(kof_path.c_str()) ? 1 : 0;
    out_status->has_ultraman_rom = storm::storm_file_exists_utf8(ult_path.c_str()) ? 1 : 0;
    out_status->has_stv_bios = storm::storm_file_exists_utf8(stv_path.c_str()) ? 1 : 0;
    return STORM_OK;
}

static bool bytes_contain_ci(const uint8_t* buf, size_t len, const char* needle) {
    if (!buf || !needle || !needle[0]) return false;
    size_t nlen = std::strlen(needle);
    if (len < nlen) return false;
    for (size_t i = 0; i + nlen <= len; ++i) {
        bool ok = true;
        for (size_t j = 0; j < nlen; ++j) {
            char a = static_cast<char>(std::tolower(static_cast<unsigned char>(buf[i + j])));
            char b = static_cast<char>(std::tolower(static_cast<unsigned char>(needle[j])));
            if (a != b) {
                ok = false;
                break;
            }
        }
        if (ok) return true;
    }
    return false;
}

static bool compute_bytes_md5_hex(const uint8_t* data, size_t len, char out_hex33[33]) {
    if (!data || len == 0 || !out_hex33) return false;
    md5_state_t md5;
    md5_init(&md5);
    md5_append(&md5, data, static_cast<int>(len));
    uint8_t digest[16]{};
    md5_finish(&md5, digest);
    static const char hex[] = "0123456789abcdef";
    for (int i = 0; i < 16; ++i) {
        out_hex33[i * 2 + 0] = hex[(digest[i] >> 4) & 0xF];
        out_hex33[i * 2 + 1] = hex[digest[i] & 0xF];
    }
    out_hex33[32] = '\0';
    return true;
}

// Returns: 0 = unknown, 1 = JP (incl. V-Saturn/Hi-Saturn), 2 = US/EU
static int classify_saturn_bios_bytes(const uint8_t* data, size_t len) {
    if (!data || len < 512u * 1024u) return 0;
    char md5[33]{};
    if (compute_bytes_md5_hex(data, len, md5)) {
        if (std::strcmp(md5, "f273555d7d91e8a5a6bfd9bcf066331c") == 0 ||
            std::strcmp(md5, "af5828fdff51384f99b3c4926be27762") == 0) {
            return 2;
        }
        if (std::strcmp(md5, "85ec9ca47d8f6807718151cbcca8b964") == 0 ||
            std::strcmp(md5, "3240872c70984b6cbfda1586cab68dbe") == 0 ||
            std::strcmp(md5, "b03503f8a3be72172f46f18ef4021bc5") == 0) {
            return 1;
        }
    }
    if (bytes_contain_ci(data, len, "V-SATURN") ||
        bytes_contain_ci(data, len, "HI-SATURN") ||
        bytes_contain_ci(data, len, "VICTOR") ||
        bytes_contain_ci(data, std::min<size_t>(len, 4096u), "JAPAN")) {
        return 1;
    }
    if (bytes_contain_ci(data, std::min<size_t>(len, 4096u), "EUROPE") ||
        bytes_contain_ci(data, std::min<size_t>(len, 4096u), "NORTH AMERICA") ||
        bytes_contain_ci(data, std::min<size_t>(len, 4096u), "U.S.A") ||
        bytes_contain_ci(data, std::min<size_t>(len, 4096u), "OVERSEAS")) {
        return 2;
    }
    return 0;
}

STORM_SATURN_API int storm_saturn_sync_bios_aliases(const char* system_dir) {
    if (!system_dir || !system_dir[0]) return STORM_ERR_INVALID_ARG;
    std::string dir(system_dir);
    storm::storm_mkdir_utf8(dir.c_str());

    std::string jp_path = storm::storm_join_path(dir, "sega_101.bin");
    std::string us_path = storm::storm_join_path(dir, "mpr-17933.bin");
    std::string gen_path = storm::storm_join_path(dir, "saturn_bios.bin");
    std::string kronos_dir = storm::storm_join_path(dir, "kronos");
    std::string kronos_path = storm::storm_join_path(kronos_dir, "saturn_bios.bin");
    std::string stv_path = storm::storm_join_path(dir, "stvbios.zip");
    std::string kronos_stv_path = storm::storm_join_path(kronos_dir, "stvbios.zip");

    std::vector<uint8_t> jp_bytes, us_bytes, gen_bytes, vsat_bytes;
    bool has_jp = storm::storm_read_file_bytes(jp_path.c_str(), jp_bytes) && jp_bytes.size() >= 512u * 1024u;
    bool has_us = storm::storm_read_file_bytes(us_path.c_str(), us_bytes) && us_bytes.size() >= 512u * 1024u;
    bool has_gen = storm::storm_read_file_bytes(gen_path.c_str(), gen_bytes) && gen_bytes.size() >= 512u * 1024u;
    bool has_vsat = false;
    static const char* const kVsatNames[] = { "vsaturn_bios.bin", "vsaturn.bin", "mpr-17940.bin", "jvc_vsaturn.bin" };
    for (const char* vn : kVsatNames) {
        std::string vp = storm::storm_join_path(dir, vn);
        if (storm::storm_read_file_bytes(vp.c_str(), vsat_bytes) && vsat_bytes.size() >= 512u * 1024u) {
            has_vsat = true;
            break;
        }
    }
    bool has_stv = storm::storm_file_exists_utf8(stv_path.c_str());

    if (!has_jp && !has_us && !has_gen && !has_vsat && !has_stv) {
        return STORM_ERR_BIOS_MISSING;
    }

    int synced = 0;

    // Never poison regions by copying sega_101.bin (JP) <-> mpr-17933.bin (US/EU)!
    // Only saturn_bios.bin may alias into the matching region slot if classified.
    if (has_gen) {
        int gen_region = classify_saturn_bios_bytes(gen_bytes.data(), gen_bytes.size());
        if (!has_jp && gen_region == 1) {
            if (storm::storm_write_file_bytes(jp_path.c_str(), gen_bytes.data(), gen_bytes.size())) {
                jp_bytes = gen_bytes;
                has_jp = true;
                ++synced;
            }
        } else if (!has_us && gen_region == 2) {
            if (storm::storm_write_file_bytes(us_path.c_str(), gen_bytes.data(), gen_bytes.size())) {
                us_bytes = gen_bytes;
                has_us = true;
                ++synced;
            }
        }
    }

    const std::vector<uint8_t>* preferred_gen = nullptr;
    if (has_us) preferred_gen = &us_bytes;
    else if (has_jp) preferred_gen = &jp_bytes;
    else if (has_gen) preferred_gen = &gen_bytes;
    else if (has_vsat) preferred_gen = &vsat_bytes;

    if (!has_gen && preferred_gen != nullptr) {
        if (storm::storm_write_file_bytes(gen_path.c_str(), preferred_gen->data(), preferred_gen->size())) {
            ++synced;
        }
    }
    if (preferred_gen != nullptr && !storm::storm_file_exists_utf8(kronos_path.c_str())) {
        storm::storm_mkdir_utf8(kronos_dir.c_str());
        if (storm::storm_write_file_bytes(kronos_path.c_str(), preferred_gen->data(), preferred_gen->size())) {
            ++synced;
        }
    }
    if (has_stv && !storm::storm_file_exists_utf8(kronos_stv_path.c_str())) {
        std::vector<uint8_t> stv_bytes;
        if (storm::storm_read_file_bytes(stv_path.c_str(), stv_bytes) && !stv_bytes.empty()) {
            storm::storm_mkdir_utf8(kronos_dir.c_str());
            if (storm::storm_write_file_bytes(kronos_stv_path.c_str(), stv_bytes.data(), stv_bytes.size())) {
                ++synced;
            }
        }
    }

    return synced;
}

STORM_SATURN_API int storm_saturn_inspect_disc(const char* disc_path, StormSaturnDiscInfo* out_info) {
    if (!disc_path || !out_info) return STORM_ERR_INVALID_ARG;
    return storm::inspect_saturn_disc(disc_path, out_info) ? STORM_OK : STORM_ERR_ROM_LOAD;
}

STORM_SATURN_API int storm_saturn_compute_ra_hash(const char* disc_path, char* out_hash_33) {
    if (!disc_path || !out_hash_33) return STORM_ERR_INVALID_ARG;
    return storm::compute_saturn_ra_hash(disc_path, out_hash_33) ? STORM_OK : STORM_ERR_ROM_LOAD;
}

} // extern "C"
