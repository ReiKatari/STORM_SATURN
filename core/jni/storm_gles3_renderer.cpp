#ifdef ANDROID

#include <GLES3/gl3.h>
#include <android/log.h>
#include "storm_saturn_core.h"
#include "storm_postprocess.hpp"
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "StormSaturnGLES3", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "StormSaturnGLES3", __VA_ARGS__)

namespace storm {

extern bool librashader_apply_gl(GLuint src_tex, uint32_t src_w, uint32_t src_h,
                                 int vp_x, int vp_y, uint32_t vp_w, uint32_t vp_h, int rotation_deg);
extern void librashader_reset_gl();

static std::mutex g_gles_ver_mu;
static std::string g_gles_version_str;
static std::string g_gles_cache_dir;

void gles_set_program_cache_dir(const std::string& dir) {
    std::lock_guard<std::mutex> lock(g_gles_ver_mu);
    g_gles_cache_dir = dir;
}

std::string gles_get_version_string() {
    std::lock_guard<std::mutex> lock(g_gles_ver_mu);
    return g_gles_version_str;
}

namespace {

struct GlProgBinaryEntry {
    GLenum format = 0;
    std::vector<uint8_t> data;
};

static uint64_t fnv1a_64(const void* data, size_t len, uint64_t seed = 14695981039346656037ULL) {
    const auto* p = static_cast<const uint8_t*>(data);
    uint64_t h = seed;
    for (size_t i = 0; i < len; ++i) {
        h ^= p[i];
        h *= 1099511628211ULL;
    }
    return h;
}

static uint64_t hash_program_key(const char* renderer, const char* version, const char* vs, const char* fs) {
    uint64_t h = 14695981039346656037ULL;
    if (renderer) h = fnv1a_64(renderer, std::strlen(renderer), h);
    if (version) h = fnv1a_64(version, std::strlen(version), h);
    if (vs) h = fnv1a_64(vs, std::strlen(vs), h);
    if (fs) h = fnv1a_64(fs, std::strlen(fs), h);
    return h;
}

class GlProgramCache {
public:
    void load(const std::string& path) {
        entries_.clear();
        dirty_ = false;
        path_ = path;
        if (path_.empty()) return;
        FILE* f = std::fopen(path_.c_str(), "rb");
        if (!f) return;
        uint32_t magic = 0, ver = 0, count = 0;
        if (std::fread(&magic, 4, 1, f) != 1 || magic != 0x53474C33u ||
            std::fread(&ver, 4, 1, f) != 1 || ver != 1u ||
            std::fread(&count, 4, 1, f) != 1 || count > 64u) {
            std::fclose(f);
            return;
        }
        for (uint32_t i = 0; i < count; ++i) {
            uint64_t key = 0;
            uint32_t fmt = 0, len = 0;
            if (std::fread(&key, 8, 1, f) != 1 ||
                std::fread(&fmt, 4, 1, f) != 1 ||
                std::fread(&len, 4, 1, f) != 1 ||
                len == 0 || len > 16u * 1024u * 1024u) {
                break;
            }
            std::vector<uint8_t> buf(len);
            if (std::fread(buf.data(), len, 1, f) != 1) break;
            entries_[key] = GlProgBinaryEntry{static_cast<GLenum>(fmt), std::move(buf)};
        }
        std::fclose(f);
    }

    void save_if_dirty() {
        if (!dirty_ || path_.empty()) return;
        std::string tmp = path_ + ".tmp";
        FILE* f = std::fopen(tmp.c_str(), "wb");
        if (!f) return;
        uint32_t magic = 0x53474C33u, ver = 1u, count = static_cast<uint32_t>(entries_.size());
        bool ok = std::fwrite(&magic, 4, 1, f) == 1 &&
                  std::fwrite(&ver, 4, 1, f) == 1 &&
                  std::fwrite(&count, 4, 1, f) == 1;
        for (const auto& kv : entries_) {
            if (!ok) break;
            uint64_t key = kv.first;
            uint32_t fmt = static_cast<uint32_t>(kv.second.format);
            uint32_t len = static_cast<uint32_t>(kv.second.data.size());
            ok = std::fwrite(&key, 8, 1, f) == 1 &&
                 std::fwrite(&fmt, 4, 1, f) == 1 &&
                 std::fwrite(&len, 4, 1, f) == 1 &&
                 std::fwrite(kv.second.data.data(), len, 1, f) == 1;
        }
        std::fclose(f);
        if (ok) {
            std::rename(tmp.c_str(), path_.c_str());
            dirty_ = false;
        } else {
            std::remove(tmp.c_str());
        }
    }

    const GlProgBinaryEntry* find(uint64_t key) const {
        auto it = entries_.find(key);
        return (it != entries_.end()) ? &it->second : nullptr;
    }

    void store(uint64_t key, GLenum format, std::vector<uint8_t>&& data) {
        entries_[key] = GlProgBinaryEntry{format, std::move(data)};
        dirty_ = true;
    }

private:
    std::string path_;
    std::unordered_map<uint64_t, GlProgBinaryEntry> entries_;
    bool dirty_ = false;
};

} // namespace

static GLuint compile_shader(GLenum type, const char* src) {
    GLuint s = glCreateShader(type);
    glShaderSource(s, 1, &src, nullptr);
    glCompileShader(s);
    GLint ok = 0;
    glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
    if (!ok) {
        char log[1024] = {};
        glGetShaderInfoLog(s, sizeof(log) - 1, nullptr, log);
        LOGE("Shader compile failed: %s", log);
        glDeleteShader(s);
        return 0;
    }
    return s;
}

static GLuint link_program(const char* vs_src, const char* fs_src,
                           GlProgramCache* cache = nullptr,
                           const char* gl_renderer = nullptr,
                           const char* gl_version = nullptr) {
    const uint64_t key = cache ? hash_program_key(gl_renderer, gl_version, vs_src, fs_src) : 0ULL;
    if (cache) {
        if (const GlProgBinaryEntry* cached = cache->find(key)) {
            GLuint prog = glCreateProgram();
            glProgramBinary(prog, cached->format, cached->data.data(), static_cast<GLsizei>(cached->data.size()));
            GLint ok = 0;
            glGetProgramiv(prog, GL_LINK_STATUS, &ok);
            if (ok == GL_TRUE) {
                return prog;
            }
            glDeleteProgram(prog);
        }
    }

    GLuint vs = compile_shader(GL_VERTEX_SHADER, vs_src);
    GLuint fs = compile_shader(GL_FRAGMENT_SHADER, fs_src);
    if (!vs || !fs) {
        if (vs) glDeleteShader(vs);
        if (fs) glDeleteShader(fs);
        return 0;
    }
    GLuint prog = glCreateProgram();
    if (cache) {
        glProgramParameteri(prog, GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GL_TRUE);
    }
    glAttachShader(prog, vs);
    glAttachShader(prog, fs);
    glLinkProgram(prog);
    glDeleteShader(vs);
    glDeleteShader(fs);
    GLint ok = 0;
    glGetProgramiv(prog, GL_LINK_STATUS, &ok);
    if (!ok) {
        char log[1024] = {};
        glGetProgramInfoLog(prog, sizeof(log) - 1, nullptr, log);
        LOGE("Program link failed: %s", log);
        glDeleteProgram(prog);
        return 0;
    }
    if (cache) {
        GLint bin_len = 0;
        glGetProgramiv(prog, GL_PROGRAM_BINARY_LENGTH, &bin_len);
        if (bin_len > 0 && bin_len < 16 * 1024 * 1024) {
            std::vector<uint8_t> bin(static_cast<size_t>(bin_len));
            GLsizei actual_len = 0;
            GLenum fmt = 0;
            glGetProgramBinary(prog, bin_len, &actual_len, &fmt, bin.data());
            if (actual_len > 0 && actual_len <= bin_len) {
                bin.resize(static_cast<size_t>(actual_len));
                cache->store(key, fmt, std::move(bin));
            }
        }
    }
    return prog;
}

static const char* kPostVertexShader = R"GLSL(#version 300 es
precision highp float;
layout(location = 0) in vec2 a_pos;
layout(location = 1) in vec2 a_uv;
out vec2 v_uv;
void main() {
    v_uv = a_uv;
    gl_Position = vec4(a_pos, 0.0, 1.0);
}
)GLSL";

// Unified Saturn display shader (<= 5 taps/px):
// 0=Nearest, 1=Bilinear, 2=CRT Scanlines, 3=Saturn Dither Blend,
// 4=Sharp Bilinear, 5=Vibrant HD, 6=NTSC Composite
static const char* kSaturnDisplayFragmentShader = R"GLSL(#version 300 es
precision highp float;
uniform sampler2D u_tex;
uniform vec2 u_src_size;
uniform vec2 u_render_size;
uniform int u_display_mode;
in vec2 v_uv;
out vec4 frag_color;

void main() {
    vec2 inv_src = 1.0 / max(u_src_size, vec2(1.0));
    vec2 uv = clamp(v_uv, vec2(0.0), vec2(1.0));

    if (u_display_mode == 0) {
        // Nearest pixel-crisp
        vec2 p = (floor(uv * u_src_size) + 0.5) * inv_src;
        frag_color = vec4(texture(u_tex, p).rgb, 1.0);
        return;
    }

    if (u_display_mode == 3) {
        // Saturn VDP1/VDP2 Dither Blend (horizontal 3-tap mesh transparency smoothing)
        vec3 c0 = texture(u_tex, clamp(uv - vec2(inv_src.x, 0.0), vec2(0.0), vec2(1.0))).rgb;
        vec3 c1 = texture(u_tex, uv).rgb;
        vec3 c2 = texture(u_tex, clamp(uv + vec2(inv_src.x, 0.0), vec2(0.0), vec2(1.0))).rgb;
        vec3 blended = 0.25 * c0 + 0.50 * c1 + 0.25 * c2;
        frag_color = vec4(blended, 1.0);
        return;
    }

    if (u_display_mode == 4) {
        // Sharp Bilinear
        vec2 texel = uv * u_src_size;
        vec2 scale = max(u_render_size / max(u_src_size, vec2(1.0)), vec2(1.0));
        vec2 f = fract(texel - 0.5);
        vec2 s = clamp((f - 0.5) * scale + 0.5, vec2(0.0), vec2(1.0));
        vec2 sharp_uv = (floor(texel - 0.5) + s + 0.5) * inv_src;
        frag_color = vec4(texture(u_tex, clamp(sharp_uv, vec2(0.0), vec2(1.0))).rgb, 1.0);
        return;
    }

    vec3 col = texture(u_tex, uv).rgb;

    if (u_display_mode == 2) {
        // CRT Scanlines + subtle phosphor aperture
        float scan = 0.84 + 0.16 * sin(uv.y * u_src_size.y * 3.14159265 * 2.0);
        float mask = 0.94 + 0.06 * sin(gl_FragCoord.x * 2.0943951);
        col = pow(max(col, vec3(1e-5)), vec3(1.08)) * scan * mask;
    } else if (u_display_mode == 5) {
        // Vibrant HD (contrast + saturation boost)
        float luma = dot(col, vec3(0.299, 0.587, 0.114));
        col = mix(vec3(luma), col, 1.22);
        col = clamp((col - 0.5) * 1.08 + 0.5, 0.0, 1.0);
    } else if (u_display_mode == 6) {
        // NTSC Composite fringe + dither smoothing
        vec3 cL = texture(u_tex, clamp(uv - vec2(inv_src.x * 0.75, 0.0), vec2(0.0), vec2(1.0))).rgb;
        vec3 cR = texture(u_tex, clamp(uv + vec2(inv_src.x * 0.75, 0.0), vec2(0.0), vec2(1.0))).rgb;
        col = vec3(cL.r * 0.25 + col.r * 0.75,
                   cL.g * 0.15 + col.g * 0.70 + cR.g * 0.15,
                   col.b * 0.75 + cR.b * 0.25);
        float scan = 0.92 + 0.08 * sin(uv.y * u_src_size.y * 3.14159265 * 2.0);
        col *= scan;
    }

    frag_color = vec4(clamp(col, 0.0, 1.0), 1.0);
}
)GLSL";

static const char* kFrameGenFragmentShader = R"GLSL(#version 300 es
precision highp float;
uniform sampler2D u_prev_tex;
uniform sampler2D u_cur_tex;
uniform vec2 u_texel_size;
uniform float u_alpha;
in vec2 v_uv;
out vec4 frag_color;

float luma(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

void main() {
    vec3 p0_center = texture(u_prev_tex, v_uv).rgb;
    vec3 p1_center = texture(u_cur_tex,  v_uv).rgb;

    float l0_c = luma(p0_center);
    float l1_c = luma(p1_center);
    float it = l1_c - l0_c;

    float l1_r = luma(texture(u_cur_tex, clamp(v_uv + vec2( u_texel_size.x, 0.0), vec2(0.0), vec2(1.0))).rgb);
    float l1_l = luma(texture(u_cur_tex, clamp(v_uv + vec2(-u_texel_size.x, 0.0), vec2(0.0), vec2(1.0))).rgb);
    float l1_d = luma(texture(u_cur_tex, clamp(v_uv + vec2(0.0,  u_texel_size.y), vec2(0.0), vec2(1.0))).rgb);
    float l1_u = luma(texture(u_cur_tex, clamp(v_uv + vec2(0.0, -u_texel_size.y), vec2(0.0), vec2(1.0))).rgb);

    vec2 mv = vec2(0.0);
    if (abs(it) > 0.02) {
        float ix = 0.5 * (l1_r - l1_l);
        float iy = 0.5 * (l1_d - l1_u);
        float grad2 = ix * ix + iy * iy + 0.004;
        mv = clamp(vec2(-it * ix, -it * iy) / grad2, vec2(-3.0), vec2(3.0));
    }

    vec2 uv0 = clamp(v_uv - mv * u_texel_size * u_alpha, vec2(0.0), vec2(1.0));
    vec2 uv1 = clamp(v_uv + mv * u_texel_size * (1.0 - u_alpha), vec2(0.0), vec2(1.0));
    vec3 w0 = texture(u_prev_tex, uv0).rgb;
    vec3 w1 = texture(u_cur_tex,  uv1).rgb;

    float warped_sad = luma(abs(w0 - w1));
    float raw_sad = luma(abs(p0_center - p1_center));

    vec3 linear_mix = mix(p0_center, p1_center, u_alpha);
    vec3 warped_mix = mix(w0, w1, u_alpha);

    float disocc_blend = smoothstep(0.12, 0.36, warped_sad);
    float cut_blend = smoothstep(0.40, 0.65, raw_sad);
    vec3 hard_cut = (u_alpha >= 0.5) ? p1_center : p0_center;
    vec3 res = mix(warped_mix, linear_mix, disocc_blend);
    res = mix(res, hard_cut, cut_blend);
    frag_color = vec4(clamp(res, 0.0, 1.0), 1.0);
}
)GLSL";

static const char* kFsr1EasuFragmentShader = R"GLSL(#version 300 es
precision highp float;
uniform sampler2D u_tex;
uniform vec2 u_src_size;
uniform vec2 u_inv_src_size;
in vec2 v_uv;
out vec4 frag_color;

float fsr_luma(vec3 c) {
    return 0.5 * c.g + 0.25 * (c.r + c.b);
}

void easu_tap(inout vec3 aC, inout float aW, vec2 off, vec2 dir, vec2 len2, float lob, float clp, vec3 c) {
    vec2 v;
    v.x = (off.x * ( dir.x)) + (off.y * dir.y);
    v.y = (off.x * (-dir.y)) + (off.y * dir.x);
    v *= len2;
    float d2 = min(dot(v, v), clp);
    float wB = (2.0 / 5.0) * d2 - 1.0;
    float wA = lob * d2 - 1.0;
    wB *= wB;
    wA *= wA;
    wB = (25.0 / 16.0) * wB - (25.0 / 16.0 - 1.0);
    float w = wB * wA;
    aC += c * w;
    aW += w;
}

void main() {
    // 8-tap directional Lanczos/EASU safe against Adreno/Mali TDR
    vec2 pp = v_uv * u_src_size - 0.5;
    vec2 fp = floor(pp);
    pp -= fp;
    vec2 p0 = (fp + 0.5) * u_inv_src_size;

    vec3 f = texture(u_tex, clamp(p0 + vec2(0.0, 0.0) * u_inv_src_size, vec2(0.0), vec2(1.0))).rgb;
    vec3 g = texture(u_tex, clamp(p0 + vec2(1.0, 0.0) * u_inv_src_size, vec2(0.0), vec2(1.0))).rgb;
    vec3 j = texture(u_tex, clamp(p0 + vec2(0.0, 1.0) * u_inv_src_size, vec2(0.0), vec2(1.0))).rgb;
    vec3 k = texture(u_tex, clamp(p0 + vec2(1.0, 1.0) * u_inv_src_size, vec2(0.0), vec2(1.0))).rgb;

    float sx = (pp.x >= 0.5) ? 1.0 : 0.0;
    float sy = (pp.y >= 0.5) ? 1.0 : 0.0;
    vec2 off_top = vec2(sx, -1.0);
    vec2 off_bot = vec2(sx,  2.0);
    vec2 off_lft = vec2(-1.0, sy);
    vec2 off_rgt = vec2( 2.0, sy);

    vec3 t_px = texture(u_tex, clamp(p0 + off_top * u_inv_src_size, vec2(0.0), vec2(1.0))).rgb;
    vec3 b_px = texture(u_tex, clamp(p0 + off_bot * u_inv_src_size, vec2(0.0), vec2(1.0))).rgb;
    vec3 l_px = texture(u_tex, clamp(p0 + off_lft * u_inv_src_size, vec2(0.0), vec2(1.0))).rgb;
    vec3 r_px = texture(u_tex, clamp(p0 + off_rgt * u_inv_src_size, vec2(0.0), vec2(1.0))).rgb;

    float fL = fsr_luma(f); float gL = fsr_luma(g);
    float jL = fsr_luma(j); float kL = fsr_luma(k);
    float tL = fsr_luma(t_px); float bL = fsr_luma(b_px);
    float lL = fsr_luma(l_px); float rL = fsr_luma(r_px);

    float row0L = mix(fL, jL, sy);
    float row1L = mix(gL, kL, sy);
    float col0L = mix(fL, gL, sx);
    float col1L = mix(jL, kL, sx);

    float dirX = mix(row1L - lL, rL - row0L, pp.x);
    float dirY = mix(col1L - tL, bL - col0L, pp.y);
    float maxDX = max(abs(row1L - row0L), max(abs(row0L - lL), abs(rL - row1L)));
    float maxDY = max(abs(col1L - col0L), max(abs(col0L - tL), abs(bL - col1L)));
    float lenX = clamp(abs(dirX) / max(maxDX, 1e-5), 0.0, 1.0);
    float lenY = clamp(abs(dirY) / max(maxDY, 1e-5), 0.0, 1.0);

    vec2 dir = vec2(dirX, dirY);
    float dirR = dot(dir, dir);
    if (dirR < (1.0 / 32768.0)) {
        dir = vec2(1.0, 0.0);
    } else {
        dir *= inversesqrt(dirR);
    }

    float len = 0.5 * (lenX * lenX + lenY * lenY);
    len *= len;
    float stretch = 1.0 / max(abs(dir.x), abs(dir.y));
    vec2 len2 = vec2(1.0 + (stretch - 1.0) * len, 1.0 - 0.5 * len);
    float lob = 0.5 + (0.29 - 0.5) * len;
    float clp = 1.0 / lob;

    vec3 min4 = min(min(f, g), min(j, k));
    vec3 max4 = max(max(f, g), max(j, k));

    vec3 aC = vec3(0.0);
    float aW = 0.0;
    easu_tap(aC, aW, vec2(0.0, 0.0) - pp, dir, len2, lob, clp, f);
    easu_tap(aC, aW, vec2(1.0, 0.0) - pp, dir, len2, lob, clp, g);
    easu_tap(aC, aW, vec2(0.0, 1.0) - pp, dir, len2, lob, clp, j);
    easu_tap(aC, aW, vec2(1.0, 1.0) - pp, dir, len2, lob, clp, k);
    easu_tap(aC, aW, off_top - pp, dir, len2, lob, clp, t_px);
    easu_tap(aC, aW, off_bot - pp, dir, len2, lob, clp, b_px);
    easu_tap(aC, aW, off_lft - pp, dir, len2, lob, clp, l_px);
    easu_tap(aC, aW, off_rgt - pp, dir, len2, lob, clp, r_px);

    vec3 res = clamp(aC / max(aW, 1e-5), min4, max4);
    frag_color = vec4(res, 1.0);
}
)GLSL";

static const char* kFsr3TemporalFragmentShader = R"GLSL(#version 300 es
precision highp float;
uniform sampler2D u_tex;
uniform sampler2D u_prev_tex;
uniform sampler2D u_history_tex;
uniform vec2 u_src_size;
uniform vec2 u_inv_src_size;
uniform vec2 u_inv_stage_size;
uniform vec2 u_jitter;
uniform float u_reset_history;
uniform float u_ghosting;
in vec2 v_uv;
out vec4 frag_color;

float luma(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

vec3 rgb_to_ycocg(vec3 c) {
    float y  = dot(c, vec3( 0.25, 0.50,  0.25));
    float co = dot(c, vec3( 0.50, 0.00, -0.50));
    float cg = dot(c, vec3(-0.25, 0.50, -0.25));
    return vec3(y, co, cg);
}

vec3 ycocg_to_rgb(vec3 ycc) {
    float tmp = ycc.x - ycc.z;
    return clamp(vec3(tmp + ycc.y, ycc.x + ycc.z, tmp - ycc.y), 0.0, 1.0);
}

vec3 clip_aabb(vec3 aabb_min, vec3 aabb_max, vec3 hist) {
    vec3 p_clip = 0.5 * (aabb_max + aabb_min);
    vec3 e_clip = 0.5 * (aabb_max - aabb_min) + vec3(1e-5);
    vec3 v_clip = hist - p_clip;
    vec3 v_unit = v_clip / e_clip;
    vec3 a_unit = abs(v_unit);
    float ma_unit = max(a_unit.x, max(a_unit.y, a_unit.z));
    if (ma_unit > 1.0) {
        return p_clip + v_clip / ma_unit;
    }
    return hist;
}

void main() {
    vec2 p = v_uv * u_src_size + u_jitter;
    vec2 pf = floor(p - 0.5) + 0.5;
    vec2 d = p - pf;
    vec2 tex_center = clamp(pf * u_inv_src_size, vec2(0.0), vec2(1.0));

    vec3 s_c  = texture(u_tex, tex_center).rgb;
    vec3 s_l  = texture(u_tex, clamp(tex_center + vec2(-u_inv_src_size.x, 0.0), vec2(0.0), vec2(1.0))).rgb;
    vec3 s_r  = texture(u_tex, clamp(tex_center + vec2( u_inv_src_size.x, 0.0), vec2(0.0), vec2(1.0))).rgb;
    vec3 s_u  = texture(u_tex, clamp(tex_center + vec2(0.0, -u_inv_src_size.y), vec2(0.0), vec2(1.0))).rgb;
    vec3 s_d  = texture(u_tex, clamp(tex_center + vec2(0.0,  u_inv_src_size.y), vec2(0.0), vec2(1.0))).rgb;
    vec3 s_lu = texture(u_tex, clamp(tex_center + vec2(-u_inv_src_size.x, -u_inv_src_size.y), vec2(0.0), vec2(1.0))).rgb;
    vec3 s_ru = texture(u_tex, clamp(tex_center + vec2( u_inv_src_size.x, -u_inv_src_size.y), vec2(0.0), vec2(1.0))).rgb;
    vec3 s_ld = texture(u_tex, clamp(tex_center + vec2(-u_inv_src_size.x,  u_inv_src_size.y), vec2(0.0), vec2(1.0))).rgb;
    vec3 s_rd = texture(u_tex, clamp(tex_center + vec2( u_inv_src_size.x,  u_inv_src_size.y), vec2(0.0), vec2(1.0))).rgb;

    vec3 p_c = texture(u_prev_tex, clamp(v_uv, vec2(0.0), vec2(1.0))).rgb;
    if (u_ghosting > 0.001) {
        s_c = mix(s_c, p_c, clamp(u_ghosting * 0.55, 0.0, 0.65));
    }

    vec3 wx = vec3(0.5 * d.x * (d.x - 1.0), 1.0 - d.x * d.x, 0.5 * d.x * (d.x + 1.0));
    vec3 wy = vec3(0.5 * d.y * (d.y - 1.0), 1.0 - d.y * d.y, 0.5 * d.y * (d.y + 1.0));
    vec3 nmin = min(s_c, min(min(s_l, s_r), min(s_u, s_d)));
    vec3 nmax = max(s_c, max(max(s_l, s_r), max(s_u, s_d)));
    vec3 current_rgb = clamp(s_c * (wx.y + wy.y - 1.0) + s_l * wx.x + s_r * wx.z + s_u * wy.x + s_d * wy.z, nmin, nmax);

    if (u_reset_history > 0.5) {
        frag_color = vec4(current_rgb, 1.0);
        return;
    }

    // FSR 3.1 3x3 YCoCg variance clipping
    vec3 y0 = rgb_to_ycocg(s_c);
    vec3 y1 = rgb_to_ycocg(s_l);
    vec3 y2 = rgb_to_ycocg(s_r);
    vec3 y3 = rgb_to_ycocg(s_u);
    vec3 y4 = rgb_to_ycocg(s_d);
    vec3 y5 = rgb_to_ycocg(s_lu);
    vec3 y6 = rgb_to_ycocg(s_ru);
    vec3 y7 = rgb_to_ycocg(s_ld);
    vec3 y8 = rgb_to_ycocg(s_rd);
    vec3 m1 = y0 + y1 + y2 + y3 + y4 + y5 + y6 + y7 + y8;
    vec3 m2 = y0*y0 + y1*y1 + y2*y2 + y3*y3 + y4*y4 + y5*y5 + y6*y6 + y7*y7 + y8*y8;
    vec3 mu = m1 / 9.0;
    vec3 sigma = sqrt(max(m2 / 9.0 - mu * mu, vec3(0.0)));
    vec3 aabb_min = mu - 1.15 * sigma;
    vec3 aabb_max = mu + 1.15 * sigma;

    // Optical flow motion reprojection
    float it = luma(s_c) - luma(p_c);
    vec2 mv = vec2(0.0);
    if (abs(it) > 0.018) {
        float ix = 0.5 * (luma(s_r) - luma(s_l));
        float iy = 0.5 * (luma(s_d) - luma(s_u));
        float grad2 = ix * ix + iy * iy + 0.0035;
        mv = clamp(vec2(-it * ix, -it * iy) / grad2, vec2(-3.5), vec2(3.5));
    }

    vec2 hist_uv = v_uv - mv * u_inv_src_size;
    bool in_bounds = all(greaterThanEqual(hist_uv, vec2(0.0))) && all(lessThanEqual(hist_uv, vec2(1.0)));
    vec3 hist_rgb = texture(u_history_tex, clamp(hist_uv, vec2(0.0), vec2(1.0))).rgb;
    vec3 hist_clipped = ycocg_to_rgb(clip_aabb(aabb_min, aabb_max, rgb_to_ycocg(hist_rgb)));

    // FSR 3.1 Reactive Mask: suppress temporal smearing on crisp HUD/sprite edges & motion deltas
    float l_min3 = min(nmin.r, min(nmin.g, nmin.b));
    float l_max3 = max(nmax.r, max(nmax.g, nmax.b));
    float local_contrast = l_max3 - l_min3;
    float chroma_delta = length(s_c - p_c);
    float reactive_mask = clamp((chroma_delta * 2.4 + local_contrast * 0.30) * 0.85, 0.0, 0.92);

    float disocc = luma(abs(current_rgb - hist_rgb));
    float motion_mag = length(mv);
    float hist_weight = in_bounds
        ? (0.76 * (1.0 - smoothstep(0.07, 0.30, disocc)) * (1.0 - 0.35 * clamp(motion_mag * 0.25, 0.0, 1.0)) * (1.0 - reactive_mask))
        : 0.0;

    vec3 out_rgb = mix(current_rgb, hist_clipped, hist_weight);
    frag_color = vec4(clamp(out_rgb, 0.0, 1.0), 1.0);
}
)GLSL";

static const char* kFsrRcasFragmentShader = R"GLSL(#version 300 es
precision highp float;
uniform sampler2D u_tex;
uniform vec2 u_inv_tex_size;
uniform float u_sharpness;
in vec2 v_uv;
out vec4 frag_color;

float fsr_luma(vec3 c) {
    return 0.5 * c.g + 0.25 * (c.r + c.b);
}

void main() {
    vec3 b = texture(u_tex, clamp(v_uv + vec2( 0.0, -u_inv_tex_size.y), vec2(0.0), vec2(1.0))).rgb;
    vec3 d = texture(u_tex, clamp(v_uv + vec2(-u_inv_tex_size.x,  0.0), vec2(0.0), vec2(1.0))).rgb;
    vec3 e = texture(u_tex, clamp(v_uv, vec2(0.0), vec2(1.0))).rgb;
    vec3 f = texture(u_tex, clamp(v_uv + vec2( u_inv_tex_size.x,  0.0), vec2(0.0), vec2(1.0))).rgb;
    vec3 h = texture(u_tex, clamp(v_uv + vec2( 0.0,  u_inv_tex_size.y), vec2(0.0), vec2(1.0))).rgb;

    float bL = fsr_luma(b); float dL = fsr_luma(d);
    float eL = fsr_luma(e); float fL = fsr_luma(f);
    float hL = fsr_luma(h);

    float mnL = min(min(bL, dL), min(fL, hL));
    float mxL = max(max(bL, dL), max(fL, hL));
    float nz = 0.25 * (bL + dL + fL + hL) - eL;
    nz = clamp(abs(nz) / max(max(mxL, eL) - min(mnL, eL), 1e-5), 0.0, 1.0);
    nz = -0.5 * nz + 1.0;

    vec3 mn4 = min(min(b, d), min(f, h));
    vec3 mx4 = max(max(b, d), max(f, h));

    vec3 hitMin = min(mn4, e) / max(4.0 * mx4, vec3(1e-5));
    vec3 hitMax = (vec3(1.0) - max(mx4, e)) / max(4.0 * (vec3(1.0) - mn4), vec3(1e-5));
    vec3 lobeRGB = max(-vec3(0.1875), -min(hitMin, hitMax));
    float lobe = max(lobeRGB.r, max(lobeRGB.g, lobeRGB.b));

    float sharp = clamp(u_sharpness, 0.0, 1.0);
    lobe *= sharp * nz;

    float rcpL = 1.0 / (4.0 * lobe + 1.0);
    vec3 res = clamp((lobe * (b + d + f + h) + e) * rcpL, 0.0, 1.0);
    frag_color = vec4(res, 1.0);
}
)GLSL";

// Real Halo-Free 3D Depth & Stereoscopic GLSL ES 3.00 fragment pass (<= 7 taps/px total)
// Modes: 1=Gyro Parallax, 2=Anaglyph, 3=SBS XR, 4=SBS Full, 5=Interlaced, 6=Cardboard VR, 7=Reverse Interlaced
static const char* kDepth3dFragmentShader = R"GLSL(#version 300 es
precision highp float;
uniform sampler2D u_tex;
uniform vec2 u_inv_tex_size;
uniform int u_mode;
uniform float u_strength;
uniform vec2 u_tilt;
uniform float u_convergence;
in vec2 v_uv;
out vec4 frag_color;

float estimate_depth(vec2 uv) {
    vec3 c  = texture(u_tex, clamp(uv, vec2(0.0), vec2(1.0))).rgb;
    vec3 cx = texture(u_tex, clamp(uv + vec2(u_inv_tex_size.x * 2.0, 0.0), vec2(0.0), vec2(1.0))).rgb;
    vec3 cy = texture(u_tex, clamp(uv + vec2(0.0, u_inv_tex_size.y * 2.0), vec2(0.0), vec2(1.0))).rgb;
    float l  = dot(c,  vec3(0.299, 0.587, 0.114));
    float lx = dot(cx, vec3(0.299, 0.587, 0.114));
    float ly = dot(cy, vec3(0.299, 0.587, 0.114));
    float edge = clamp(abs(lx - l) + abs(ly - l), 0.0, 1.0);
    float persp = clamp(uv.y * 0.55 + 0.20, 0.0, 1.0);
    return clamp(l * 0.45 + edge * 0.30 + persp * 0.35 - 0.5, -0.5, 0.5);
}

// Halo-free occlusion guard (prevents foreground 2D HUD bleed into shifted background)
vec2 halo_free_uv(vec2 base_uv, vec2 shift_vec, float base_d) {
    vec2 mid_uv = clamp(base_uv + shift_vec * 0.55, vec2(0.0), vec2(1.0));
    vec3 mid_c = texture(u_tex, mid_uv).rgb;
    float mid_l = dot(mid_c, vec3(0.299, 0.587, 0.114));
    float mid_d = mid_l * 0.45 + clamp(mid_uv.y * 0.55 + 0.20, 0.0, 1.0) * 0.35 - 0.40;
    float damp = (mid_d > base_d + 0.18) ? 0.35 : 1.0;
    return clamp(base_uv + shift_vec * damp, vec2(0.0), vec2(1.0));
}

vec2 barrel_uv(vec2 uv) {
    vec2 p = uv * 2.0 - 1.0;
    float r2 = dot(p, p);
    p *= (1.0 + 0.16 * r2);
    return p * 0.5 + 0.5;
}

void main() {
    float disp_scale = clamp(u_strength, 0.0, 1.0) * 0.018;
    float conv = clamp(u_convergence, -0.5, 0.5) * 0.5;

    if (u_mode == 1) {
        // Halo-Free Gyro Parallax
        float base_d = estimate_depth(v_uv);
        float d = clamp(base_d + conv, -0.6, 0.6);
        vec2 shifted = halo_free_uv(v_uv, u_tilt * d * disp_scale * 2.2, base_d);
        frag_color = vec4(texture(u_tex, shifted).rgb, 1.0);
        return;
    }

    if (u_mode == 2) {
        // Anaglyph Red-Cyan
        float base_d = estimate_depth(v_uv);
        float shift = clamp(base_d + conv, -0.6, 0.6) * disp_scale;
        vec3 left_c  = texture(u_tex, halo_free_uv(v_uv, vec2(-shift, 0.0), base_d)).rgb;
        vec3 right_c = texture(u_tex, halo_free_uv(v_uv, vec2(shift, 0.0), base_d)).rgb;
        frag_color = vec4(left_c.r, right_c.g, right_c.b, 1.0);
        return;
    }

    if (u_mode == 5 || u_mode == 7) {
        // Row-Interlaced / Reverse Interlaced 3D
        bool even_row = (mod(floor(gl_FragCoord.y), 2.0) < 0.5);
        float eye = (u_mode == 7) ? (even_row ? 1.0 : -1.0) : (even_row ? -1.0 : 1.0);
        float base_d = estimate_depth(v_uv);
        float d = clamp(base_d + conv, -0.6, 0.6);
        vec2 suv = halo_free_uv(v_uv, vec2(eye * d * disp_scale, 0.0), base_d);
        frag_color = vec4(texture(u_tex, suv).rgb, 1.0);
        return;
    }

    // Stereoscopic Side-by-Side modes (3=SBS XR half-width, 4=SBS Full aspect-preserved, 6=Cardboard VR)
    bool is_right = (v_uv.x >= 0.5);
    vec2 eye_uv = vec2(is_right ? (v_uv.x - 0.5) * 2.0 : v_uv.x * 2.0, v_uv.y);
    if (u_mode == 4) {
        eye_uv.y = (eye_uv.y - 0.5) * 2.0 + 0.5;
        if (eye_uv.y < 0.0 || eye_uv.y > 1.0) {
            frag_color = vec4(0.0, 0.0, 0.0, 1.0);
            return;
        }
    } else if (u_mode == 6) {
        eye_uv = barrel_uv(eye_uv);
        if (eye_uv.x < 0.0 || eye_uv.x > 1.0 || eye_uv.y < 0.0 || eye_uv.y > 1.0) {
            frag_color = vec4(0.0, 0.0, 0.0, 1.0);
            return;
        }
    }
    float eye_sign = is_right ? 1.0 : -1.0;
    float base_d = estimate_depth(eye_uv);
    float d = clamp(base_d + conv, -0.6, 0.6);
    vec2 suv = halo_free_uv(eye_uv, vec2(eye_sign * d * disp_scale, 0.0), base_d);
    frag_color = vec4(texture(u_tex, suv).rgb, 1.0);
}
)GLSL";

static float halton_seq(int index, int base) {
    float f = 1.0f;
    float r = 0.0f;
    int i = index;
    while (i > 0) {
        f /= static_cast<float>(base);
        r += f * static_cast<float>(i % base);
        i /= base;
    }
    return r;
}

class Gles3Renderer {
public:
    bool init() {
        destroy();

        const GLubyte* gl_ver = glGetString(GL_VERSION);
        const GLubyte* gl_ren = glGetString(GL_RENDERER);
        const char* gl_ver_cstr = gl_ver ? reinterpret_cast<const char*>(gl_ver) : "";
        const char* gl_ren_cstr = gl_ren ? reinterpret_cast<const char*>(gl_ren) : "";
        std::string cache_path;
        {
            std::lock_guard<std::mutex> lock(g_gles_ver_mu);
            if (gl_ver) g_gles_version_str = gl_ver_cstr;
            if (!g_gles_cache_dir.empty()) {
                cache_path = g_gles_cache_dir + "/storm_gles3_progcache.bin";
            }
        }

        GlProgramCache prog_cache;
        if (!cache_path.empty()) {
            prog_cache.load(cache_path);
        }
        GlProgramCache* cache_ptr = cache_path.empty() ? nullptr : &prog_cache;

        prog_ = link_program(kPostVertexShader, kSaturnDisplayFragmentShader, cache_ptr, gl_ren_cstr, gl_ver_cstr);
        if (!prog_) return false;

        prog_fg_ = link_program(kPostVertexShader, kFrameGenFragmentShader, cache_ptr, gl_ren_cstr, gl_ver_cstr);
        prog_easu_ = link_program(kPostVertexShader, kFsr1EasuFragmentShader, cache_ptr, gl_ren_cstr, gl_ver_cstr);
        prog_temporal_ = link_program(kPostVertexShader, kFsr3TemporalFragmentShader, cache_ptr, gl_ren_cstr, gl_ver_cstr);
        prog_rcas_ = link_program(kPostVertexShader, kFsrRcasFragmentShader, cache_ptr, gl_ren_cstr, gl_ver_cstr);
        prog_3d_ = link_program(kPostVertexShader, kDepth3dFragmentShader, cache_ptr, gl_ren_cstr, gl_ver_cstr);
        if (cache_ptr) {
            prog_cache.save_if_dirty();
        }

        glGenTextures(2, tex_);
        for (int i = 0; i < 2; ++i) {
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, tex_[i]);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        }

        static const float quad_flipped[] = {
            -1.0f, -1.0f, 0.0f, 1.0f,
             1.0f, -1.0f, 1.0f, 1.0f,
            -1.0f,  1.0f, 0.0f, 0.0f,
             1.0f,  1.0f, 1.0f, 0.0f,
        };
        glGenVertexArrays(1, &vao_);
        glGenBuffers(1, &vbo_);
        glBindVertexArray(vao_);
        glBindBuffer(GL_ARRAY_BUFFER, vbo_);
        glBufferData(GL_ARRAY_BUFFER, sizeof(quad_flipped), quad_flipped, GL_STATIC_DRAW);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 2, GL_FLOAT, GL_FALSE, 4 * sizeof(float), nullptr);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 2, GL_FLOAT, GL_FALSE, 4 * sizeof(float), reinterpret_cast<void*>(2 * sizeof(float)));

        static const float quad_unflipped[] = {
            -1.0f, -1.0f, 0.0f, 0.0f,
             1.0f, -1.0f, 1.0f, 0.0f,
            -1.0f,  1.0f, 0.0f, 1.0f,
             1.0f,  1.0f, 1.0f, 1.0f,
        };
        glGenVertexArrays(1, &vao_fbo_);
        glGenBuffers(1, &vbo_fbo_);
        glBindVertexArray(vao_fbo_);
        glBindBuffer(GL_ARRAY_BUFFER, vbo_fbo_);
        glBufferData(GL_ARRAY_BUFFER, sizeof(quad_unflipped), quad_unflipped, GL_STATIC_DRAW);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 2, GL_FLOAT, GL_FALSE, 4 * sizeof(float), nullptr);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 2, GL_FLOAT, GL_FALSE, 4 * sizeof(float), reinterpret_cast<void*>(2 * sizeof(float)));
        glBindVertexArray(0);

        cache_uniforms();
        has_cur_ = false;
        has_prev_ = false;
        history_valid_ = false;
        last_uploaded_seq_ = 0;
        fsr3_frame_idx_ = 0;
        return true;
    }

    void resize(int surface_w, int surface_h) {
        if (surface_w <= 0 || surface_h <= 0) return;
        surface_w_ = surface_w;
        surface_h_ = surface_h;
    }

    void render(const uint32_t* rgba, int w, int h,
                int vp_x, int vp_y, int vp_w, int vp_h,
                int filter_mode) {
        if (!prog_ || surface_w_ <= 0 || surface_h_ <= 0) return;

        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glColorMask(GL_TRUE, GL_TRUE, GL_TRUE, GL_TRUE);
        glDisable(GL_SCISSOR_TEST);
        glDisable(GL_BLEND);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glViewport(0, 0, surface_w_, surface_h_);
        glClearColor(0.0f, 0.0f, 0.0f, 1.0f);
        glClear(GL_COLOR_BUFFER_BIT);

        if (!rgba || w <= 0 || h <= 0 || vp_w <= 0 || vp_h <= 0) return;

        if (w != last_w_ || h != last_h_) {
            has_cur_ = false;
            has_prev_ = false;
            history_valid_ = false;
            last_uploaded_seq_ = 0;
            fsr3_frame_idx_ = 0;
            last_w_ = w;
            last_h_ = h;
        }

        const PostProcessParams post = get_post_process_params();
        const bool fg_midpoint = post.frame_gen_enabled &&
                                 post.frame_gen_alpha > 0.01f &&
                                 post.frame_gen_alpha < 0.99f;

        const uint64_t cur_seq = pp_get_frame_seq();
        const bool need_upload = !has_cur_ || !has_prev_ || (last_uploaded_seq_ != cur_seq) ||
                                 (tex_w_[cur_tex_] != w) || (tex_h_[cur_tex_] != h);
        if (need_upload) {
            if (has_cur_) cur_tex_ ^= 1;
            int prev_idx = cur_tex_ ^ 1;
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, tex_[cur_tex_]);
            if (tex_w_[cur_tex_] != w || tex_h_[cur_tex_] != h) {
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
                tex_w_[cur_tex_] = w;
                tex_h_[cur_tex_] = h;
            } else {
                glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
            }
            has_cur_ = true;
            last_uploaded_seq_ = cur_seq;
            if (!has_prev_ || tex_w_[prev_idx] != w || tex_h_[prev_idx] != h) {
                glBindTexture(GL_TEXTURE_2D, tex_[prev_idx]);
                if (tex_w_[prev_idx] != w || tex_h_[prev_idx] != h) {
                    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
                    tex_w_[prev_idx] = w;
                    tex_h_[prev_idx] = h;
                } else {
                    glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
                }
                has_prev_ = true;
            }
        }

        int prev = cur_tex_ ^ 1;
        GLuint input_tex = tex_[cur_tex_];

        if (fg_midpoint && prog_fg_ && ensure_fg_fbo(w, h)) {
            glBindFramebuffer(GL_FRAMEBUFFER, fbo_fg_);
            glViewport(0, 0, w, h);
            glUseProgram(prog_fg_);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, tex_[prev]);
            if (fg_loc_prev_ >= 0) glUniform1i(fg_loc_prev_, 0);
            glActiveTexture(GL_TEXTURE1);
            glBindTexture(GL_TEXTURE_2D, tex_[cur_tex_]);
            if (fg_loc_cur_ >= 0) glUniform1i(fg_loc_cur_, 1);
            if (fg_loc_texel_ >= 0) glUniform2f(fg_loc_texel_, 1.0f / static_cast<float>(w), 1.0f / static_cast<float>(h));
            if (fg_loc_alpha_ >= 0) glUniform1f(fg_loc_alpha_, post.frame_gen_alpha);
            glBindVertexArray(vao_fbo_);
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
            input_tex = tex_fg_;
        }

        const bool want_3d = (post.depth_3d_mode > 0 && post.depth_3d_factor > 0.01f && prog_3d_);

        if (!want_3d && librashader_apply_gl(input_tex, static_cast<uint32_t>(w), static_cast<uint32_t>(h),
                                             vp_x, vp_y, static_cast<uint32_t>(vp_w), static_cast<uint32_t>(vp_h), 0)) {
            return;
        }

        int eff_fsr = post.fsr_mode;
        if (eff_fsr == 0) {
            if (filter_mode == STORM_VIDEO_FILTER_FSR1) eff_fsr = 1;
            else if (filter_mode == STORM_VIDEO_FILTER_FSR3) eff_fsr = 2;
        }

        if (eff_fsr >= 1 && eff_fsr <= 5 && prog_rcas_) {
            const int eff_fsr_kind = (eff_fsr == 1) ? 1 : 2;
            float q_scale = fsr_quality_scale(post.fsr_quality);
            int st_w = std::max(1, std::clamp(static_cast<int>(std::lround(static_cast<float>(vp_w) * q_scale)), std::min(w, vp_w), std::max(w, vp_w)));
            int st_h = std::max(1, std::clamp(static_cast<int>(std::lround(static_cast<float>(vp_h) * q_scale)), std::min(h, vp_h), std::max(h, vp_h)));
            float sharp = std::clamp(post.rcas_sharpness + fsr_quality_sharpness_bias(post.fsr_quality), 0.0f, 1.0f);

            if (eff_fsr_kind == 1 && prog_easu_ && ensure_stage_fbos(st_w, st_h, false)) {
                glBindFramebuffer(GL_FRAMEBUFFER, fbo_stage1_);
                glViewport(0, 0, st_w, st_h);
                glUseProgram(prog_easu_);
                glActiveTexture(GL_TEXTURE0);
                glBindTexture(GL_TEXTURE_2D, input_tex);
                if (easu_loc_tex_ >= 0) glUniform1i(easu_loc_tex_, 0);
                if (easu_loc_src_size_ >= 0) glUniform2f(easu_loc_src_size_, static_cast<float>(w), static_cast<float>(h));
                if (easu_loc_inv_src_ >= 0) glUniform2f(easu_loc_inv_src_, 1.0f / static_cast<float>(w), 1.0f / static_cast<float>(h));
                glBindVertexArray(vao_fbo_);
                glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);

                if (want_3d && ensure_3d_fbo(vp_w, vp_h)) {
                    draw_rcas_to_fbo(fbo_3d_, vp_w, vp_h, st_w, st_h, sharp);
                    draw_3d_to_screen(tex_3d_, vp_x, vp_y, vp_w, vp_h, post);
                } else {
                    draw_rcas_to_screen(vp_x, vp_y, vp_w, vp_h, st_w, st_h, sharp);
                }
                return;
            }

            if (eff_fsr == 2 && prog_temporal_ && ensure_stage_fbos(st_w, st_h, true)) {
                float jx = (halton_seq((fsr3_frame_idx_ & 15) + 1, 2) - 0.5f) * 0.5f;
                float jy = (halton_seq((fsr3_frame_idx_ & 15) + 1, 3) - 0.5f) * 0.5f;

                glBindFramebuffer(GL_FRAMEBUFFER, fbo_stage1_);
                glViewport(0, 0, st_w, st_h);
                glUseProgram(prog_temporal_);
                glActiveTexture(GL_TEXTURE0);
                glBindTexture(GL_TEXTURE_2D, input_tex);
                if (temp_loc_tex_ >= 0) glUniform1i(temp_loc_tex_, 0);
                glActiveTexture(GL_TEXTURE1);
                glBindTexture(GL_TEXTURE_2D, tex_[prev]);
                if (temp_loc_prev_ >= 0) glUniform1i(temp_loc_prev_, 1);
                glActiveTexture(GL_TEXTURE2);
                glBindTexture(GL_TEXTURE_2D, tex_history_);
                if (temp_loc_history_ >= 0) glUniform1i(temp_loc_history_, 2);
                if (temp_loc_src_size_ >= 0) glUniform2f(temp_loc_src_size_, static_cast<float>(w), static_cast<float>(h));
                if (temp_loc_inv_src_ >= 0) glUniform2f(temp_loc_inv_src_, 1.0f / static_cast<float>(w), 1.0f / static_cast<float>(h));
                if (temp_loc_jitter_ >= 0) glUniform2f(temp_loc_jitter_, jx, jy);
                if (temp_loc_reset_ >= 0) glUniform1f(temp_loc_reset_, history_valid_ ? 0.0f : 1.0f);
                glBindVertexArray(vao_fbo_);
                glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);

                if (want_3d && ensure_3d_fbo(vp_w, vp_h)) {
                    draw_rcas_to_fbo(fbo_3d_, vp_w, vp_h, st_w, st_h, sharp);
                    draw_3d_to_screen(tex_3d_, vp_x, vp_y, vp_w, vp_h, post);
                } else {
                    draw_rcas_to_screen(vp_x, vp_y, vp_w, vp_h, st_w, st_h, sharp);
                }

                std::swap(fbo_stage1_, fbo_history_);
                std::swap(tex_stage1_, tex_history_);
                history_valid_ = true;
                fsr3_frame_idx_ = (fsr3_frame_idx_ + 1) & 15;
                return;
            }
        }

        if (want_3d && ensure_3d_fbo(vp_w, vp_h)) {
            glBindFramebuffer(GL_FRAMEBUFFER, fbo_3d_);
            glViewport(0, 0, vp_w, vp_h);
            glUseProgram(prog_);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, input_tex);
            if (loc_tex_ >= 0) glUniform1i(loc_tex_, 0);
            if (loc_src_size_ >= 0) glUniform2f(loc_src_size_, static_cast<float>(w), static_cast<float>(h));
            if (loc_render_size_ >= 0) glUniform2f(loc_render_size_, static_cast<float>(vp_w), static_cast<float>(vp_h));
            if (loc_display_mode_ >= 0) glUniform1i(loc_display_mode_, filter_mode);
            glBindVertexArray(vao_fbo_);
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);

            draw_3d_to_screen(tex_3d_, vp_x, vp_y, vp_w, vp_h, post);
            return;
        }

        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glViewport(vp_x, vp_y, vp_w, vp_h);
        glEnable(GL_SCISSOR_TEST);
        glScissor(vp_x, vp_y, vp_w, vp_h);
        glUseProgram(prog_);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, input_tex);
        if (loc_tex_ >= 0) glUniform1i(loc_tex_, 0);
        if (loc_src_size_ >= 0) glUniform2f(loc_src_size_, static_cast<float>(w), static_cast<float>(h));
        if (loc_render_size_ >= 0) glUniform2f(loc_render_size_, static_cast<float>(vp_w), static_cast<float>(vp_h));
        if (loc_display_mode_ >= 0) glUniform1i(loc_display_mode_, filter_mode);
        glBindVertexArray(vao_);
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        glDisable(GL_SCISSOR_TEST);
    }

    void destroy() {
        librashader_reset_gl();
        destroy_fbos();
        if (vbo_fbo_) { glDeleteBuffers(1, &vbo_fbo_); vbo_fbo_ = 0; }
        if (vao_fbo_) { glDeleteVertexArrays(1, &vao_fbo_); vao_fbo_ = 0; }
        if (vbo_) { glDeleteBuffers(1, &vbo_); vbo_ = 0; }
        if (vao_) { glDeleteVertexArrays(1, &vao_); vao_ = 0; }
        if (tex_[0] || tex_[1]) { glDeleteTextures(2, tex_); tex_[0] = tex_[1] = 0; }
        if (prog_3d_) { glDeleteProgram(prog_3d_); prog_3d_ = 0; }
        if (prog_fg_) { glDeleteProgram(prog_fg_); prog_fg_ = 0; }
        if (prog_easu_) { glDeleteProgram(prog_easu_); prog_easu_ = 0; }
        if (prog_temporal_) { glDeleteProgram(prog_temporal_); prog_temporal_ = 0; }
        if (prog_rcas_) { glDeleteProgram(prog_rcas_); prog_rcas_ = 0; }
        if (prog_) { glDeleteProgram(prog_); prog_ = 0; }
        has_cur_ = false;
        has_prev_ = false;
        history_valid_ = false;
        last_uploaded_seq_ = 0;
        fsr3_frame_idx_ = 0;
        last_w_ = 0;
        last_h_ = 0;
        tex_w_[0] = tex_w_[1] = 0;
        tex_h_[0] = tex_h_[1] = 0;
    }

private:
    void cache_uniforms() {
        if (prog_) {
            loc_tex_ = glGetUniformLocation(prog_, "u_tex");
            loc_src_size_ = glGetUniformLocation(prog_, "u_src_size");
            loc_render_size_ = glGetUniformLocation(prog_, "u_render_size");
            loc_display_mode_ = glGetUniformLocation(prog_, "u_display_mode");
        }
        if (prog_fg_) {
            fg_loc_prev_ = glGetUniformLocation(prog_fg_, "u_prev_tex");
            fg_loc_cur_ = glGetUniformLocation(prog_fg_, "u_cur_tex");
            fg_loc_texel_ = glGetUniformLocation(prog_fg_, "u_texel_size");
            fg_loc_alpha_ = glGetUniformLocation(prog_fg_, "u_alpha");
        }
        if (prog_easu_) {
            easu_loc_tex_ = glGetUniformLocation(prog_easu_, "u_tex");
            easu_loc_src_size_ = glGetUniformLocation(prog_easu_, "u_src_size");
            easu_loc_inv_src_ = glGetUniformLocation(prog_easu_, "u_inv_src_size");
        }
        if (prog_temporal_) {
            temp_loc_tex_ = glGetUniformLocation(prog_temporal_, "u_tex");
            temp_loc_prev_ = glGetUniformLocation(prog_temporal_, "u_prev_tex");
            temp_loc_history_ = glGetUniformLocation(prog_temporal_, "u_history_tex");
            temp_loc_src_size_ = glGetUniformLocation(prog_temporal_, "u_src_size");
            temp_loc_inv_src_ = glGetUniformLocation(prog_temporal_, "u_inv_src_size");
            temp_loc_jitter_ = glGetUniformLocation(prog_temporal_, "u_jitter");
            temp_loc_reset_ = glGetUniformLocation(prog_temporal_, "u_reset_history");
        }
        if (prog_rcas_) {
            rcas_loc_tex_ = glGetUniformLocation(prog_rcas_, "u_tex");
            rcas_loc_inv_tex_ = glGetUniformLocation(prog_rcas_, "u_inv_tex_size");
            rcas_loc_sharp_ = glGetUniformLocation(prog_rcas_, "u_sharpness");
        }
        if (prog_3d_) {
            d3d_loc_tex_ = glGetUniformLocation(prog_3d_, "u_tex");
            d3d_loc_inv_tex_ = glGetUniformLocation(prog_3d_, "u_inv_tex_size");
            d3d_loc_mode_ = glGetUniformLocation(prog_3d_, "u_mode");
            d3d_loc_strength_ = glGetUniformLocation(prog_3d_, "u_strength");
            d3d_loc_tilt_ = glGetUniformLocation(prog_3d_, "u_tilt");
            d3d_loc_convergence_ = glGetUniformLocation(prog_3d_, "u_convergence");
        }
    }

    static bool create_fbo_tex(GLuint& fbo, GLuint& tex, int w, int h, GLenum filter) {
        if (w <= 0 || h <= 0) return false;
        if (!fbo) glGenFramebuffers(1, &fbo);
        if (!tex) glGenTextures(1, &tex);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, tex);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, tex, 0);
        GLenum st = glCheckFramebufferStatus(GL_FRAMEBUFFER);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        return st == GL_FRAMEBUFFER_COMPLETE;
    }

    bool ensure_fg_fbo(int w, int h) {
        if (fbo_fg_ && tex_fg_ && fg_w_ == w && fg_h_ == h) return true;
        if (!create_fbo_tex(fbo_fg_, tex_fg_, w, h, GL_NEAREST)) return false;
        fg_w_ = w;
        fg_h_ = h;
        return true;
    }

    bool ensure_3d_fbo(int w, int h) {
        if (fbo_3d_ && tex_3d_ && d3d_w_ == w && d3d_h_ == h) return true;
        if (!create_fbo_tex(fbo_3d_, tex_3d_, w, h, GL_LINEAR)) return false;
        d3d_w_ = w;
        d3d_h_ = h;
        return true;
    }

    bool ensure_stage_fbos(int w, int h, bool need_history) {
        if (stage_w_ != w || stage_h_ != h || !fbo_stage1_ || !tex_stage1_) {
            if (!create_fbo_tex(fbo_stage1_, tex_stage1_, w, h, GL_LINEAR)) return false;
            stage_w_ = w;
            stage_h_ = h;
            if (need_history && (!create_fbo_tex(fbo_history_, tex_history_, w, h, GL_LINEAR))) {
                return false;
            }
            if (need_history) {
                history_w_ = w;
                history_h_ = h;
            }
            history_valid_ = false;
            return true;
        }
        if (need_history && (!fbo_history_ || !tex_history_ || history_w_ != w || history_h_ != h)) {
            if (!create_fbo_tex(fbo_history_, tex_history_, w, h, GL_LINEAR)) return false;
            history_w_ = w;
            history_h_ = h;
            history_valid_ = false;
        }
        return true;
    }

    void draw_rcas_to_screen(int vp_x, int vp_y, int vp_w, int vp_h, int st_w, int st_h, float sharp) {
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glViewport(vp_x, vp_y, vp_w, vp_h);
        glEnable(GL_SCISSOR_TEST);
        glScissor(vp_x, vp_y, vp_w, vp_h);
        glUseProgram(prog_rcas_);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, tex_stage1_);
        if (rcas_loc_tex_ >= 0) glUniform1i(rcas_loc_tex_, 0);
        if (rcas_loc_inv_tex_ >= 0) glUniform2f(rcas_loc_inv_tex_, 1.0f / static_cast<float>(st_w), 1.0f / static_cast<float>(st_h));
        if (rcas_loc_sharp_ >= 0) glUniform1f(rcas_loc_sharp_, sharp);
        glBindVertexArray(vao_);
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        glDisable(GL_SCISSOR_TEST);
    }

    void draw_rcas_to_fbo(GLuint target_fbo, int w, int h, int st_w, int st_h, float sharp) {
        glBindFramebuffer(GL_FRAMEBUFFER, target_fbo);
        glViewport(0, 0, w, h);
        glUseProgram(prog_rcas_);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, tex_stage1_);
        if (rcas_loc_tex_ >= 0) glUniform1i(rcas_loc_tex_, 0);
        if (rcas_loc_inv_tex_ >= 0) glUniform2f(rcas_loc_inv_tex_, 1.0f / static_cast<float>(st_w), 1.0f / static_cast<float>(st_h));
        if (rcas_loc_sharp_ >= 0) glUniform1f(rcas_loc_sharp_, sharp);
        glBindVertexArray(vao_fbo_);
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
    }

    void draw_3d_to_screen(GLuint src_tex, int vp_x, int vp_y, int vp_w, int vp_h, const PostProcessParams& post) {
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glViewport(vp_x, vp_y, vp_w, vp_h);
        glEnable(GL_SCISSOR_TEST);
        glScissor(vp_x, vp_y, vp_w, vp_h);
        glUseProgram(prog_3d_);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, src_tex);
        if (d3d_loc_tex_ >= 0) glUniform1i(d3d_loc_tex_, 0);
        if (d3d_loc_inv_tex_ >= 0) glUniform2f(d3d_loc_inv_tex_, 1.0f / static_cast<float>(std::max(1, d3d_w_)), 1.0f / static_cast<float>(std::max(1, d3d_h_)));
        if (d3d_loc_mode_ >= 0) glUniform1i(d3d_loc_mode_, post.depth_3d_mode);
        if (d3d_loc_strength_ >= 0) glUniform1f(d3d_loc_strength_, post.depth_3d_factor);
        if (d3d_loc_tilt_ >= 0) {
            glUniform2f(d3d_loc_tilt_,
                        post.gyro_tilt_x * post.gyro_3d_sensitivity,
                        post.gyro_tilt_y * post.gyro_3d_sensitivity);
        }
        if (d3d_loc_convergence_ >= 0) glUniform1f(d3d_loc_convergence_, post.depth_3d_convergence);
        glBindVertexArray(vao_);
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        glDisable(GL_SCISSOR_TEST);
    }

    void destroy_fbos() {
        if (fbo_fg_) { glDeleteFramebuffers(1, &fbo_fg_); fbo_fg_ = 0; }
        if (tex_fg_) { glDeleteTextures(1, &tex_fg_); tex_fg_ = 0; }
        if (fbo_3d_) { glDeleteFramebuffers(1, &fbo_3d_); fbo_3d_ = 0; }
        if (tex_3d_) { glDeleteTextures(1, &tex_3d_); tex_3d_ = 0; }
        if (fbo_stage1_) { glDeleteFramebuffers(1, &fbo_stage1_); fbo_stage1_ = 0; }
        if (tex_stage1_) { glDeleteTextures(1, &tex_stage1_); tex_stage1_ = 0; }
        if (fbo_history_) { glDeleteFramebuffers(1, &fbo_history_); fbo_history_ = 0; }
        if (tex_history_) { glDeleteTextures(1, &tex_history_); tex_history_ = 0; }
        fg_w_ = fg_h_ = 0;
        d3d_w_ = d3d_h_ = 0;
        stage_w_ = stage_h_ = 0;
        history_w_ = history_h_ = 0;
    }

    GLuint prog_ = 0;
    GLuint prog_fg_ = 0;
    GLuint prog_easu_ = 0;
    GLuint prog_temporal_ = 0;
    GLuint prog_rcas_ = 0;
    GLuint prog_3d_ = 0;

    GLuint tex_[2] = {0, 0};
    GLuint vao_ = 0, vbo_ = 0;
    GLuint vao_fbo_ = 0, vbo_fbo_ = 0;

    GLuint fbo_fg_ = 0, tex_fg_ = 0;
    int fg_w_ = 0, fg_h_ = 0;

    GLuint fbo_3d_ = 0, tex_3d_ = 0;
    int d3d_w_ = 0, d3d_h_ = 0;

    GLuint fbo_stage1_ = 0, tex_stage1_ = 0;
    GLuint fbo_history_ = 0, tex_history_ = 0;
    int stage_w_ = 0, stage_h_ = 0;
    int history_w_ = 0, history_h_ = 0;

    int cur_tex_ = 0;
    bool has_cur_ = false;
    bool has_prev_ = false;
    bool history_valid_ = false;
    uint64_t last_uploaded_seq_ = 0;
    int fsr3_frame_idx_ = 0;
    int last_w_ = 0, last_h_ = 0;
    int tex_w_[2] = {0, 0}, tex_h_[2] = {0, 0};
    int surface_w_ = 1, surface_h_ = 1;

    GLint loc_tex_ = -1, loc_src_size_ = -1, loc_render_size_ = -1, loc_display_mode_ = -1;
    GLint fg_loc_prev_ = -1, fg_loc_cur_ = -1, fg_loc_texel_ = -1, fg_loc_alpha_ = -1;
    GLint easu_loc_tex_ = -1, easu_loc_src_size_ = -1, easu_loc_inv_src_ = -1;
    GLint temp_loc_tex_ = -1, temp_loc_prev_ = -1, temp_loc_history_ = -1;
    GLint temp_loc_src_size_ = -1, temp_loc_inv_src_ = -1, temp_loc_jitter_ = -1, temp_loc_reset_ = -1;
    GLint rcas_loc_tex_ = -1, rcas_loc_inv_tex_ = -1, rcas_loc_sharp_ = -1;
    GLint d3d_loc_tex_ = -1, d3d_loc_inv_tex_ = -1, d3d_loc_mode_ = -1, d3d_loc_strength_ = -1, d3d_loc_tilt_ = -1, d3d_loc_convergence_ = -1;
};

static Gles3Renderer g_gles3;

bool gles_init() { return g_gles3.init(); }
void gles_resize(int w, int h) { g_gles3.resize(w, h); }
void gles_render(const uint32_t* rgba, int w, int h, int vp_x, int vp_y, int vp_w, int vp_h, int filter_mode) {
    g_gles3.render(rgba, w, h, vp_x, vp_y, vp_w, vp_h, filter_mode);
}
void gles_destroy() { g_gles3.destroy(); }

} // namespace storm

#endif // ANDROID
