#include "storm_internal.hpp"
#include <cctype>
#include <cstdlib>

namespace storm {

namespace {

std::string trim_upper(const std::string& s) {
    size_t a = 0;
    while (a < s.size() && std::isspace(static_cast<unsigned char>(s[a]))) ++a;
    size_t b = s.size();
    while (b > a && std::isspace(static_cast<unsigned char>(s[b - 1]))) --b;
    std::string out;
    out.reserve(b - a);
    for (size_t i = a; i < b; ++i) {
        out.push_back(static_cast<char>(std::toupper(static_cast<unsigned char>(s[i]))));
    }
    return out;
}

bool is_hex_str(const std::string& s) {
    if (s.empty()) return false;
    for (char c : s) {
        if (!std::isxdigit(static_cast<unsigned char>(c))) return false;
    }
    return true;
}

} // namespace

std::vector<NormalizedCheatLine> parse_and_normalize_cheat_lines(const char* raw_code) {
    std::vector<NormalizedCheatLine> out;
    if (!raw_code) return out;

    std::string cur;
    auto flush = [&]() {
        std::string line = trim_upper(cur);
        cur.clear();
        if (line.empty()) return;

        std::string compact;
        compact.reserve(line.size());
        for (char c : line) {
            if (!std::isspace(static_cast<unsigned char>(c))) compact.push_back(c);
        }

        NormalizedCheatLine item;
        item.code = line;

        // Raw format: ADDR:VAL or ADDR=VAL
        auto colon = compact.find(':');
        if (colon == std::string::npos) colon = compact.find('=');
        if (colon != std::string::npos) {
            std::string lhs = compact.substr(0, colon);
            std::string rhs = compact.substr(colon + 1);
            if (is_hex_str(lhs) && is_hex_str(rhs)) {
                item.format = 2;
                item.addr = static_cast<uint32_t>(std::strtoul(lhs.c_str(), nullptr, 16));
                item.val = static_cast<uint32_t>(std::strtoul(rhs.c_str(), nullptr, 16));
                item.val_bytes = (rhs.size() <= 2) ? 1 : ((rhs.size() <= 4) ? 2 : 4);
                out.push_back(std::move(item));
                return;
            }
        }

        // Saturn Action Replay: 12 hex digits (XXXXXXXX YYYY) or 16 hex digits (XXXXXXXX YYYYYYYY)
        std::string no_dash;
        for (char c : compact) {
            if (c != '-') no_dash.push_back(c);
        }
        if (is_hex_str(no_dash) && (no_dash.size() == 12 || no_dash.size() == 16)) {
            item.format = 1;
            item.addr = static_cast<uint32_t>(std::strtoul(no_dash.substr(0, 8).c_str(), nullptr, 16));
            item.val = static_cast<uint32_t>(std::strtoul(no_dash.substr(8).c_str(), nullptr, 16));
            const uint8_t ar_prefix = static_cast<uint8_t>((item.addr >> 28u) & 0xFu);
            if (no_dash.size() == 16) {
                item.val_bytes = 4;
            } else if (ar_prefix == 0x3u || ar_prefix == 0xEu) {
                item.val_bytes = 1;
            } else {
                item.val_bytes = 2;
            }
            item.code = no_dash.substr(0, 8) + " " + no_dash.substr(8);
            out.push_back(std::move(item));
            return;
        }

        out.push_back(std::move(item));
    };

    for (const char* p = raw_code; *p; ++p) {
        char c = *p;
        if (c == '\n' || c == '\r' || c == '+' || c == ';' || c == ',') {
            flush();
        } else {
            cur.push_back(c);
        }
    }
    flush();

    return out;
}

} // namespace storm
