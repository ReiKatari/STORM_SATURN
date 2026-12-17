// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Globalization;
using System.IO.Compression;
using System.Text;
using System.Text.RegularExpressions;
using SkiaSharp;
using StormSaturn.Core.Paths;

namespace StormSaturn.UI.Views.Emulation;

/// <summary>
/// Universal RetroArch (.slangp / .glslp / .slang / .glsl / .zip) shader preset loader &amp; GPU SkSL transpiler for Windows.
/// Supports dot.glsl, LCD grid, CRT aperture, LUT textures, #include resolution, Pass Filter (Default/Nearest/Linear),
/// Pass Scale (Default/1x..5x), and multi-pass filter chains via SkiaSharp SKRuntimeEffect.
/// </summary>
public static partial class RetroArchSkslShaderEngine
{
    public sealed record ShaderPassSpec(
        string Path,
        bool FilterLinear,
        string ScaleTypeX,
        string ScaleTypeY,
        float ScaleX,
        float ScaleY,
        SKRuntimeEffect? Effect,
        Dictionary<string, float> Params,
        Dictionary<string, SKImage> Luts);

    private sealed record CachedPreset(
        DateTime LastWriteUtc,
        List<ShaderPassSpec> Passes);

    private static readonly object s_cacheLock = new();
    private static readonly Dictionary<string, CachedPreset> s_presetCache = new(StringComparer.OrdinalIgnoreCase);

    public static string CustomShadersDirectory
    {
        get
        {
            string dir = SaturnPaths.CustomShadersDirectory;
            Directory.CreateDirectory(dir);
            return dir;
        }
    }

    public static void InvalidateCache()
    {
        lock (s_cacheLock)
        {
            foreach (var preset in s_presetCache.Values)
            {
                foreach (var pass in preset.Passes)
                {
                    pass.Effect?.Dispose();
                    foreach (var lut in pass.Luts.Values)
                    {
                        lut.Dispose();
                    }
                }
            }
            s_presetCache.Clear();
        }
    }

    private static readonly HashSet<string> s_internalPassFiles = new(StringComparer.OrdinalIgnoreCase)
    {
        "stock.slang",
        "fsr1-easu.slang",
        "fsr1-rcas.slang",
        "fsr3-temporal.slang",
        "rewind.slang",
    };

    private static readonly Dictionary<string, string> s_aliasCanonicalStems = new(StringComparer.OrdinalIgnoreCase)
    {
        ["dot"] = "handheld/dot",
        ["handheld/dot"] = "handheld/dot",
        ["crt-lottes"] = "crt/crt-lottes",
        ["crt/crt-lottes"] = "crt/crt-lottes",
        ["crt-lottes-fast"] = "crt/crt-lottes-fast",
        ["crt/crt-lottes-fast"] = "crt/crt-lottes-fast",
        ["crt-geom"] = "crt/crt-geom",
        ["crt/crt-geom"] = "crt/crt-geom",
        ["crt-easymode"] = "crt/crt-easymode",
        ["crt/crt-easymode"] = "crt/crt-easymode",
        ["zfast-crt"] = "crt/zfast-crt",
        ["crt/zfast-crt"] = "crt/zfast-crt",
        ["lcd-grid-v2"] = "handheld/lcd-grid-v2",
        ["handheld/lcd-grid-v2"] = "handheld/lcd-grid-v2",
        ["sabr-v3"] = "edge-smoothing/sabr/sabr",
        ["edge-smoothing/sabr/sabr"] = "edge-smoothing/sabr/sabr",
        ["vhs-retro"] = "vhs/vhs",
        ["vhs/vhs"] = "vhs/vhs",
    };

    private static bool IsInternalPassShader(string baseDir, string fullPath)
    {
        string rel = Path.GetRelativePath(baseDir, fullPath).Replace('\\', '/');
        if (rel.Contains("/shaders/", StringComparison.OrdinalIgnoreCase) ||
            rel.StartsWith("shaders/", StringComparison.OrdinalIgnoreCase))
        {
            return true;
        }
        return s_internalPassFiles.Contains(Path.GetFileName(fullPath));
    }

    public static string GetCanonicalShaderKey(string baseDir, string fullPath, bool isCustom)
    {
        if (isCustom)
        {
            return "custom:" + Path.GetFullPath(fullPath).Replace('\\', '/').ToLowerInvariant();
        }
        string rel = Path.GetRelativePath(baseDir, fullPath).Replace('\\', '/').TrimStart('/');
        string ext = Path.GetExtension(rel);
        string noExt = ext.Length > 0 ? rel[..^ext.Length] : rel;
        if (s_aliasCanonicalStems.TryGetValue(noExt, out var canonical))
        {
            return "canonical:" + canonical;
        }
        return "preset:" + noExt.ToLowerInvariant();
    }

    public static int ResolveSelectedShaderIndex(IReadOnlyList<string> candidates, string? currentPath)
    {
        if (string.IsNullOrWhiteSpace(currentPath) || candidates.Count == 0) return -1;
        string trimmed = currentPath.Trim();
        string? normalizedFull = null;
        try { normalizedFull = Path.GetFullPath(trimmed); } catch { }

        if (normalizedFull != null)
        {
            for (int i = 0; i < candidates.Count; i++)
            {
                try
                {
                    if (string.Equals(Path.GetFullPath(candidates[i]), normalizedFull, StringComparison.OrdinalIgnoreCase))
                        return i;
                }
                catch { }
            }
        }

        string normRel = trimmed.Replace('\\', '/').TrimStart('/');
        for (int i = 0; i < candidates.Count; i++)
        {
            string candNorm = candidates[i].Replace('\\', '/');
            if (candNorm.EndsWith("/" + normRel, StringComparison.OrdinalIgnoreCase) ||
                string.Equals(candNorm, normRel, StringComparison.OrdinalIgnoreCase))
            {
                return i;
            }
        }

        string ext = Path.GetExtension(normRel);
        string noExt = ext.Length > 0 ? normRel[..^ext.Length] : normRel;
        string targetStem = s_aliasCanonicalStems.TryGetValue(noExt, out var mapped) ? mapped : noExt;
        for (int i = 0; i < candidates.Count; i++)
        {
            string candNorm = candidates[i].Replace('\\', '/');
            string candExt = Path.GetExtension(candNorm);
            string candNoExt = candExt.Length > 0 ? candNorm[..^candExt.Length] : candNorm;
            if (candNoExt.EndsWith("/" + targetStem, StringComparison.OrdinalIgnoreCase))
                return i;
        }

        return -1;
    }

    public static List<string> DiscoverAllShaders()
    {
        var dirs = new[]
        {
            Path.Combine(AppContext.BaseDirectory, "shaders"),
            Path.Combine(AppContext.BaseDirectory, "assets", "shaders"),
            @"F:\STORM SATURN\windows\assets\shaders",
            SaturnPaths.CustomShadersDirectory,
            SaturnPaths.RetroArchPackDirectory,
        };

        var candidates = new List<(string FullPath, string BaseDir, bool IsCustom, int Rank)>();
        var seenFullPaths = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

        foreach (string d in dirs)
        {
            if (!Directory.Exists(d)) continue;
            bool isCustom = string.Equals(d, SaturnPaths.CustomShadersDirectory, StringComparison.OrdinalIgnoreCase);
            bool isPack = string.Equals(d, SaturnPaths.RetroArchPackDirectory, StringComparison.OrdinalIgnoreCase);
            int dirRank = isCustom ? 30 : (isPack ? 20 : 0);

            foreach (string ext in new[] { "*.slangp", "*.glslp", "*.slang", "*.glsl" })
            {
                int extRank = ext switch
                {
                    "*.slangp" => 0,
                    "*.glslp" => 1,
                    "*.slang" => 2,
                    _ => 3
                };
                foreach (string f in Directory.EnumerateFiles(d, ext, SearchOption.AllDirectories).OrderBy(p => p, StringComparer.OrdinalIgnoreCase))
                {
                    string full = Path.GetFullPath(f);
                    if (!seenFullPaths.Add(full)) continue;
                    if (!isCustom && IsInternalPassShader(d, full)) continue;
                    string rel = Path.GetRelativePath(d, full).Replace('\\', '/');
                    int subDirBias = rel.Contains('/') ? 0 : 5;
                    candidates.Add((full, d, isCustom, dirRank + extRank + subDirBias));
                }
            }
        }

        var found = new List<string>();
        var seenCanonicalKeys = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach (var item in candidates.OrderBy(c => c.Rank).ThenBy(c => c.FullPath, StringComparer.OrdinalIgnoreCase))
        {
            string key = GetCanonicalShaderKey(item.BaseDir, item.FullPath, item.IsCustom);
            if (seenCanonicalKeys.Add(key))
            {
                found.Add(item.FullPath);
            }
        }

        return found;
    }

    public static string? ImportCustomShader(string sourcePath)
    {
        if (string.IsNullOrWhiteSpace(sourcePath) || !File.Exists(sourcePath)) return null;
        try
        {
            string ext = Path.GetExtension(sourcePath).ToLowerInvariant();
            if (ext == ".zip")
            {
                string baseName = Path.GetFileNameWithoutExtension(sourcePath);
                string packDir = Path.Combine(CustomShadersDirectory, SaturnPaths.SanitizeFileKey(baseName));
                Directory.CreateDirectory(packDir);
                ExtractZipSafely(sourcePath, packDir);
                InvalidateCache();
                return Directory.EnumerateFiles(packDir, "*.slangp", SearchOption.AllDirectories)
                    .Concat(Directory.EnumerateFiles(packDir, "*.glslp", SearchOption.AllDirectories))
                    .Concat(Directory.EnumerateFiles(packDir, "*.slang", SearchOption.AllDirectories))
                    .Concat(Directory.EnumerateFiles(packDir, "*.glsl", SearchOption.AllDirectories))
                    .FirstOrDefault();
            }

            if (ext is ".slangp" or ".glslp")
            {
                string srcDir = Path.GetDirectoryName(sourcePath) ?? string.Empty;
                string stem = SaturnPaths.SanitizeFileKey(Path.GetFileNameWithoutExtension(sourcePath));
                string destDir = Path.Combine(CustomShadersDirectory, stem);
                Directory.CreateDirectory(destDir);
                string dstPreset = Path.Combine(destDir, Path.GetFileName(sourcePath));
                File.Copy(sourcePath, dstPreset, overwrite: true);

                var kv = ParsePresetIni(File.ReadAllLines(sourcePath));
                foreach (var pair in kv)
                {
                    if ((pair.Key.StartsWith("shader", StringComparison.OrdinalIgnoreCase) && !string.Equals(pair.Key, "shaders", StringComparison.OrdinalIgnoreCase))
                        || pair.Value.EndsWith(".png", StringComparison.OrdinalIgnoreCase)
                        || pair.Value.EndsWith(".jpg", StringComparison.OrdinalIgnoreCase)
                        || pair.Value.EndsWith(".webp", StringComparison.OrdinalIgnoreCase))
                    {
                        CopyRelativeShaderAsset(srcDir, destDir, pair.Value);
                    }
                }
                InvalidateCache();
                return dstPreset;
            }

            if (ext is ".glsl" or ".slang")
            {
                string dst = Path.Combine(CustomShadersDirectory, Path.GetFileName(sourcePath));
                File.Copy(sourcePath, dst, overwrite: true);
                string srcDir = Path.GetDirectoryName(sourcePath) ?? string.Empty;
                string content = File.ReadAllText(sourcePath);
                foreach (Match m in IncludeDirectiveRegex().Matches(content))
                {
                    CopyRelativeShaderAsset(srcDir, CustomShadersDirectory, m.Groups[1].Value.Trim());
                }
                InvalidateCache();
                return dst;
            }

            return null;
        }
        catch
        {
            return null;
        }
    }

    public static bool TryRenderPreset(
        SKCanvas targetCanvas,
        GRContext? gr,
        SKImage sourceImage,
        int origW,
        int origH,
        int outW,
        int outH,
        SKRect dstRect,
        long frameCount,
        string? shaderPath,
        string? passFilter = null,
        int passScale = 0)
    {
        if (string.IsNullOrWhiteSpace(shaderPath) || !File.Exists(shaderPath)) return false;

        var preset = GetOrCompilePreset(shaderPath);
        if (preset == null || preset.Passes.Count == 0) return false;
        if (preset.Passes.Any(p => p.Effect == null)) return false;

        int clampedScale = Math.Clamp(passScale, 0, 5);
        string normFilter = (passFilter ?? "default").Trim().ToLowerInvariant();

        SKImage curr = sourceImage;
        var ownedImages = new List<SKImage>();

        try
        {
            for (int i = 0; i < preset.Passes.Count; i++)
            {
                var pass = preset.Passes[i];
                bool isLast = i == preset.Passes.Count - 1;
                bool useExplicitScale = clampedScale >= 1;

                int passOutW;
                int passOutH;
                if (useExplicitScale)
                {
                    passOutW = Math.Clamp(origW * clampedScale, 1, 3840);
                    passOutH = Math.Clamp(origH * clampedScale, 1, 2160);
                }
                else
                {
                    passOutW = isLast ? outW : ComputePassDim(curr.Width, origW, outW, pass.ScaleTypeX, pass.ScaleX);
                    passOutH = isLast ? outH : ComputePassDim(curr.Height, origH, outH, pass.ScaleTypeY, pass.ScaleY);
                }

                bool filterLinear = normFilter switch
                {
                    "nearest" => false,
                    "linear" => true,
                    _ => pass.FilterLinear,
                };
                var sampling = filterLinear ? new SKSamplingOptions(SKFilterMode.Linear) : new SKSamplingOptions(SKFilterMode.Nearest);
                using var srcShader = curr.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, sampling);
                using var origShader = sourceImage.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, sampling);

                bool drawDirectlyToDst = isLast && !useExplicitScale;
                float outUniformW = drawDirectlyToDst ? dstRect.Width : passOutW;
                float outUniformH = drawDirectlyToDst ? dstRect.Height : passOutH;

                var uniforms = new SKRuntimeEffectUniforms(pass.Effect!)
                {
                    ["SourceSize"] = new float[] { curr.Width, curr.Height, 1f / Math.Max(1, curr.Width), 1f / Math.Max(1, curr.Height) },
                    ["OriginalSize"] = new float[] { origW, origH, 1f / Math.Max(1, origW), 1f / Math.Max(1, origH) },
                    ["OutputSize"] = new float[]
                    {
                        outUniformW,
                        outUniformH,
                        1f / Math.Max(1f, outUniformW),
                        1f / Math.Max(1f, outUniformH)
                    },
                    ["FrameCount"] = (float)(frameCount & 0xFFFFF),
                };

                var children = new SKRuntimeEffectChildren(pass.Effect!)
                {
                    ["uSource"] = srcShader,
                    ["uOriginal"] = origShader,
                };
                var lutShaders = new List<SKShader>();
                try
                {
                    foreach (var kv in pass.Luts)
                    {
                        var ls = kv.Value.ToShader(SKShaderTileMode.Clamp, SKShaderTileMode.Clamp, new SKSamplingOptions(SKFilterMode.Linear));
                        lutShaders.Add(ls);
                        children[kv.Key] = ls;
                    }

                    using var effShader = pass.Effect!.ToShader(uniforms, children);
                    if (effShader == null) return false;

                    if (drawDirectlyToDst)
                    {
                        using var paint = new SKPaint { Shader = effShader };
                        targetCanvas.Save();
                        targetCanvas.Translate(dstRect.Left, dstRect.Top);
                        targetCanvas.DrawRect(SKRect.Create(0, 0, dstRect.Width, dstRect.Height), paint);
                        targetCanvas.Restore();
                        return true;
                    }
                    else
                    {
                        var info = new SKImageInfo(Math.Max(1, passOutW), Math.Max(1, passOutH), SKColorType.Bgra8888, SKAlphaType.Premul);
                        using var surf = gr != null ? SKSurface.Create(gr, false, info) : SKSurface.Create(info);
                        if (surf == null) return false;
                        using var paint = new SKPaint { Shader = effShader };
                        surf.Canvas.Clear(SKColors.Black);
                        surf.Canvas.DrawRect(SKRect.Create(0, 0, passOutW, passOutH), paint);
                        var snap = surf.Snapshot();
                        if (snap == null) return false;
                        ownedImages.Add(snap);
                        curr = snap;

                        if (isLast)
                        {
                            targetCanvas.DrawImage(curr, dstRect, sampling, null);
                            return true;
                        }
                    }
                }
                finally
                {
                    foreach (var ls in lutShaders) ls.Dispose();
                    children.Dispose();
                    uniforms.Dispose();
                }
            }
            return false;
        }
        finally
        {
            foreach (var img in ownedImages) img.Dispose();
        }
    }

    private static void ExtractZipSafely(string zipPath, string targetDir)
    {
        string fullRoot = Path.GetFullPath(targetDir).TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar)
            + Path.DirectorySeparatorChar;
        using var archive = ZipFile.OpenRead(zipPath);
        foreach (var entry in archive.Entries)
        {
            string cleanRel = entry.FullName.Replace('\\', Path.DirectorySeparatorChar)
                .Replace('/', Path.DirectorySeparatorChar)
                .TrimStart(Path.DirectorySeparatorChar);
            if (string.IsNullOrWhiteSpace(cleanRel)) continue;

            string destFull = Path.GetFullPath(Path.Combine(fullRoot, cleanRel));
            if (!destFull.StartsWith(fullRoot, StringComparison.OrdinalIgnoreCase)) continue;

            if (string.IsNullOrEmpty(entry.Name))
            {
                Directory.CreateDirectory(destFull);
                continue;
            }
            Directory.CreateDirectory(Path.GetDirectoryName(destFull)!);
            entry.ExtractToFile(destFull, overwrite: true);
        }
    }

    private static void CopyRelativeShaderAsset(string srcDir, string destDir, string relPath)
    {
        try
        {
            string cleanRel = relPath.Replace('/', Path.DirectorySeparatorChar).Replace('\\', Path.DirectorySeparatorChar).TrimStart(Path.DirectorySeparatorChar);
            string srcFile = Path.GetFullPath(Path.Combine(srcDir, cleanRel));
            if (!File.Exists(srcFile)) return;
            string dstFile = Path.GetFullPath(Path.Combine(destDir, cleanRel));
            if (!dstFile.StartsWith(destDir, StringComparison.OrdinalIgnoreCase))
            {
                dstFile = Path.Combine(destDir, Path.GetFileName(srcFile));
            }
            Directory.CreateDirectory(Path.GetDirectoryName(dstFile)!);
            File.Copy(srcFile, dstFile, overwrite: true);
        }
        catch
        {
        }
    }

    private static int ComputePassDim(int srcDim, int origDim, int outDim, string scaleType, float scale)
    {
        return scaleType.ToLowerInvariant() switch
        {
            "viewport" => Math.Clamp((int)Math.Round(outDim * scale), 1, 3840),
            "absolute" => Math.Clamp((int)Math.Round(scale), 1, 3840),
            "original" => Math.Clamp((int)Math.Round(origDim * scale), 1, 3840),
            _ => Math.Clamp((int)Math.Round(srcDim * scale), 1, 3840),
        };
    }

    private static CachedPreset? GetOrCompilePreset(string shaderPath)
    {
        DateTime mtime = File.GetLastWriteTimeUtc(shaderPath);
        lock (s_cacheLock)
        {
            if (s_presetCache.TryGetValue(shaderPath, out var cached) && cached.LastWriteUtc == mtime)
            {
                return cached;
            }
        }

        var compiled = LoadAndCompilePreset(shaderPath, mtime);
        lock (s_cacheLock)
        {
            if (compiled != null)
            {
                s_presetCache[shaderPath] = compiled;
            }
        }
        return compiled;
    }

    private static CachedPreset? LoadAndCompilePreset(string shaderPath, DateTime mtime)
    {
        try
        {
            string ext = Path.GetExtension(shaderPath).ToLowerInvariant();
            string baseDir = Path.GetDirectoryName(shaderPath) ?? AppContext.BaseDirectory;
            var passes = new List<ShaderPassSpec>();

            if (ext is ".slang" or ".glsl")
            {
                string src = ExpandIncludes(shaderPath, 0, []);
                var eff = CompileFragmentToSksl(src, new Dictionary<string, float>(), new Dictionary<string, SKImage>(), out _);
                passes.Add(new ShaderPassSpec(shaderPath, false, "viewport", "viewport", 1f, 1f, eff, [], []));
                return new CachedPreset(mtime, passes);
            }

            var kv = ParsePresetIni(File.ReadAllLines(shaderPath));
            if (!kv.TryGetValue("shaders", out string? countStr) || !int.TryParse(countStr, out int count) || count <= 0)
            {
                return null;
            }

            var presetParams = new Dictionary<string, float>(StringComparer.Ordinal);
            foreach (var pair in kv)
            {
                if (float.TryParse(pair.Value, NumberStyles.Float, CultureInfo.InvariantCulture, out float fv))
                {
                    presetParams[pair.Key] = fv;
                }
            }

            var luts = new Dictionary<string, SKImage>(StringComparer.Ordinal);
            if (kv.TryGetValue("textures", out string? texList))
            {
                foreach (string texName in texList.Split(';', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
                {
                    if (kv.TryGetValue(texName, out string? relTex))
                    {
                        string lutPath = Path.GetFullPath(Path.Combine(baseDir, relTex.Replace('/', Path.DirectorySeparatorChar)));
                        if (File.Exists(lutPath))
                        {
                            using var bmp = SKBitmap.Decode(lutPath);
                            if (bmp != null)
                            {
                                var img = SKImage.FromBitmap(bmp);
                                if (img != null) luts[texName] = img;
                            }
                        }
                    }
                }
            }

            for (int i = 0; i < count; i++)
            {
                if (!kv.TryGetValue($"shader{i}", out string? relPass)) return null;
                string passPath = Path.GetFullPath(Path.Combine(baseDir, relPass.Replace('/', Path.DirectorySeparatorChar)));
                if (!File.Exists(passPath)) return null;

                bool lin = kv.TryGetValue($"filter_linear{i}", out string? ls) && ls.Equals("true", StringComparison.OrdinalIgnoreCase);
                string st = kv.TryGetValue($"scale_type{i}", out string? stv) ? stv : "source";
                string stx = kv.TryGetValue($"scale_type_x{i}", out string? stxv) ? stxv : st;
                string sty = kv.TryGetValue($"scale_type_y{i}", out string? styv) ? styv : st;
                float sx = kv.TryGetValue($"scale_x{i}", out string? sxv) && float.TryParse(sxv, NumberStyles.Float, CultureInfo.InvariantCulture, out float px) ? px
                         : (kv.TryGetValue($"scale{i}", out string? sv) && float.TryParse(sv, NumberStyles.Float, CultureInfo.InvariantCulture, out float ps) ? ps : 1f);
                float sy = kv.TryGetValue($"scale_y{i}", out string? syv) && float.TryParse(syv, NumberStyles.Float, CultureInfo.InvariantCulture, out float py) ? py
                         : (kv.TryGetValue($"scale{i}", out string? sv2) && float.TryParse(sv2, NumberStyles.Float, CultureInfo.InvariantCulture, out float ps2) ? ps2 : 1f);

                string passSource = ExpandIncludes(passPath, 0, []);
                var eff = CompileFragmentToSksl(passSource, presetParams, luts, out _);
                passes.Add(new ShaderPassSpec(passPath, lin, stx, sty, sx, sy, eff, presetParams, luts));
            }

            return new CachedPreset(mtime, passes);
        }
        catch
        {
            return null;
        }
    }

    private static string ExpandIncludes(string filePath, int depth, HashSet<string> stack)
    {
        if (depth > 16 || !File.Exists(filePath)) return string.Empty;
        string full = Path.GetFullPath(filePath);
        if (!stack.Add(full)) return string.Empty;

        try
        {
            string dir = Path.GetDirectoryName(full) ?? string.Empty;
            string text = File.ReadAllText(full);
            return IncludeDirectiveRegex().Replace(text, m =>
            {
                string rel = m.Groups[1].Value.Trim().Replace('/', Path.DirectorySeparatorChar).Replace('\\', Path.DirectorySeparatorChar);
                string incPath = Path.GetFullPath(Path.Combine(dir, rel));
                return File.Exists(incPath) ? ExpandIncludes(incPath, depth + 1, stack) : string.Empty;
            });
        }
        finally
        {
            stack.Remove(full);
        }
    }

    private static Dictionary<string, string> ParsePresetIni(string[] lines)
    {
        var map = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        foreach (string raw in lines)
        {
            string line = raw.Trim();
            if (line.Length == 0 || line.StartsWith('#') || line.StartsWith("//")) continue;
            int eq = line.IndexOf('=');
            if (eq <= 0) continue;
            string k = line[..eq].Trim();
            string v = line[(eq + 1)..].Trim();
            int hash = v.IndexOf('#');
            if (hash >= 0 && !v.StartsWith('"')) v = v[..hash].Trim();
            v = v.Trim().Trim('"');
            map[k] = v;
        }
        return map;
    }

    public static SKRuntimeEffect? CompileFragmentToSksl(
        string rawSource,
        Dictionary<string, float> overrides,
        Dictionary<string, SKImage> luts,
        out string errorMsg)
    {
        errorMsg = string.Empty;
        string normalized = rawSource.Replace("\r\n", "\n");

        var paramDefaults = new Dictionary<string, string>(StringComparer.Ordinal);
        foreach (Match m in PragmaParamRegex().Matches(normalized))
        {
            string pName = m.Groups[1].Value;
            string defVal = overrides.TryGetValue(pName, out float ov)
                ? ov.ToString("0.0#####", CultureInfo.InvariantCulture)
                : EnsureFloatLiteral(m.Groups[2].Value);
            paramDefaults[pName] = defVal;
        }

        string fragBlock = ExtractFragmentSection(normalized);

        var cleanLines = new List<string>();
        int paramDepth = 0;
        bool skipElse = false;
        foreach (string rawLine in fragBlock.Split('\n'))
        {
            string t = rawLine.Trim();
            if (t.StartsWith("#version") ||
                t.StartsWith("#extension") ||
                t.StartsWith("#pragma") ||
                t.StartsWith("precision ") ||
                t.StartsWith("layout(") ||
                t.StartsWith("attribute ") ||
                t.StartsWith("varying ") ||
                t.StartsWith("COMPAT_VARYING ") ||
                t.StartsWith("uniform ") ||
                t.StartsWith("#define COMPAT_") ||
                t.StartsWith("#define texture"))
            {
                continue;
            }
            if (t == "#ifdef PARAMETER_UNIFORM")
            {
                paramDepth++;
                skipElse = false;
                continue;
            }
            if (paramDepth > 0 && t == "#else")
            {
                skipElse = true;
                continue;
            }
            if (paramDepth > 0 && t == "#endif")
            {
                paramDepth--;
                skipElse = false;
                continue;
            }
            if (skipElse) continue;
            if (t.StartsWith("#if") || t.StartsWith("#else") || t.StartsWith("#endif") || t.StartsWith("#define MVPMatrix") || t.StartsWith("#define Frame") || t.StartsWith("#define OutputSize") || t.StartsWith("#define TextureSize") || t.StartsWith("#define InputSize"))
            {
                continue;
            }
            cleanLines.Add(rawLine);
        }

        string code = string.Join("\n", cleanLines);

        foreach (var p in paramDefaults)
        {
            code = Regex.Replace(code, $@"\bparams\.{Regex.Escape(p.Key)}\b", p.Value);
            code = Regex.Replace(code, $@"\b{Regex.Escape(p.Key)}\b", p.Value);
        }

        code = code
            .Replace("params.SourceSize", "SourceSize")
            .Replace("params.OriginalSize", "OriginalSize")
            .Replace("params.OutputSize", "OutputSize")
            .Replace("params.FrameCount", "FrameCount")
            .Replace("TextureSize", "SourceSize.xy")
            .Replace("InputSize", "SourceSize.xy")
            .Replace("OrigTextureSize", "OriginalSize.xy")
            .Replace("gl_FragCoord", "float4(fragCoord, 0.0, 1.0)")
            .Replace("COMPAT_PRECISION", "");

        code = Regex.Replace(code, @"\bvec([234])\b", "float$1");
        code = Regex.Replace(code, @"\bivec([234])\b", "int$1");
        code = Regex.Replace(code, @"\buvec([234])\b", "int$1");
        code = Regex.Replace(code, @"\buint\b", "float");
        code = Regex.Replace(code, @"\bmat2\b", "float2x2");
        code = Regex.Replace(code, @"\bmat3\b", "float3x3");
        code = Regex.Replace(code, @"\bmat4\b", "float4x4");

        code = RewriteTextureCalls(code, luts);

        code = Regex.Replace(
            code,
            @"void\s+main\s*\(\s*(?:void)?\s*\)\s*\{",
            "half4 main(float2 fragCoord) {\n    float2 vTexCoord = fragCoord * OutputSize.zw;\n    float2 TEX0 = vTexCoord;\n    float2 pixel_no = vTexCoord * SourceSize.xy;\n");

        code = Regex.Replace(code, @"\b(?:FragColor|gl_FragColor)\s*=\s*([^;]+);\s*return;", "return half4($1);");
        code = Regex.Replace(code, @"\b(?:FragColor|gl_FragColor)\s*=\s*([^;]+);", "return half4($1);");

        var header = new StringBuilder();
        header.AppendLine("uniform shader uSource;");
        header.AppendLine("uniform shader uOriginal;");
        foreach (var lut in luts)
        {
            header.AppendLine($"uniform shader {lut.Key};");
        }
        header.AppendLine("uniform float4 SourceSize;");
        header.AppendLine("uniform float4 OriginalSize;");
        header.AppendLine("uniform float4 OutputSize;");
        header.AppendLine("uniform float FrameCount;");
        header.AppendLine();
        header.Append(code);

        return SKRuntimeEffect.CreateShader(header.ToString(), out errorMsg);
    }

    private static string ExtractFragmentSection(string src)
    {
        int slangFrag = src.IndexOf("#pragma stage fragment", StringComparison.Ordinal);
        if (slangFrag >= 0)
        {
            return src[(slangFrag + "#pragma stage fragment".Length)..];
        }

        var sb = new StringBuilder();
        int sec = 0; // 0=common, 1=vertex, 2=frag
        int secDepth = -1;
        int depth = 0;
        foreach (string line in src.Split('\n'))
        {
            string t = line.Trim();
            if (t.StartsWith("#if"))
            {
                if (sec == 0 && (t.Contains("defined(VERTEX)") || t == "#ifdef VERTEX")) { sec = 1; secDepth = depth++; continue; }
                if (sec == 0 && (t.Contains("defined(FRAGMENT)") || t == "#ifdef FRAGMENT")) { sec = 2; secDepth = depth++; continue; }
                depth++;
            }
            else if (t.StartsWith("#elif") && depth - 1 == secDepth)
            {
                if (t.Contains("FRAGMENT")) { sec = 2; continue; }
                if (t.Contains("VERTEX")) { sec = 1; continue; }
            }
            else if (t.StartsWith("#else") && depth - 1 == secDepth && sec != 0)
            {
                sec = sec == 1 ? 2 : 1;
                continue;
            }
            else if (t.StartsWith("#endif"))
            {
                depth = Math.Max(0, depth - 1);
                if (sec != 0 && depth == secDepth) { sec = 0; secDepth = -1; continue; }
            }

            if (sec != 1) sb.AppendLine(line);
        }
        return sb.ToString();
    }

    private static string RewriteTextureCalls(string code, Dictionary<string, SKImage> luts)
    {
        var callPattern = TextureCallRegex();
        var sb = new StringBuilder(code.Length);
        int cursor = 0;

        while (cursor < code.Length)
        {
            var m = callPattern.Match(code, cursor);
            if (!m.Success)
            {
                sb.Append(code, cursor, code.Length - cursor);
                break;
            }

            sb.Append(code, cursor, m.Index - cursor);
            int argStart = m.Index + m.Length;
            int depth = 1;
            int commaIdx = -1;
            int endIdx = argStart;
            while (endIdx < code.Length && depth > 0)
            {
                char ch = code[endIdx];
                if (ch == '(') depth++;
                else if (ch == ')') depth--;
                else if (ch == ',' && depth == 1 && commaIdx < 0) commaIdx = endIdx;
                endIdx++;
            }

            if (depth != 0 || commaIdx < 0)
            {
                sb.Append(code, m.Index, m.Length);
                cursor = argStart;
                continue;
            }

            string sampler = code[argStart..commaIdx].Trim();
            string uvExpr = code[(commaIdx + 1)..(endIdx - 1)].Trim();

            string mapped = sampler switch
            {
                "Original" or "OrigTexture" => $"uOriginal.eval(({uvExpr}) * OriginalSize.xy)",
                _ when luts.TryGetValue(sampler, out var lutImg) =>
                    $"{sampler}.eval(({uvExpr}) * float2({lutImg.Width}.0, {lutImg.Height}.0))",
                _ => $"uSource.eval(({uvExpr}) * SourceSize.xy)",
            };

            sb.Append(mapped);
            cursor = endIdx;
        }
        return sb.ToString();
    }

    private static string EnsureFloatLiteral(string raw)
    {
        string s = raw.Trim();
        return s.Contains('.') ? s : $"{s}.0";
    }

    [GeneratedRegex(@"^\s*#pragma\s+parameter\s+([A-Za-z_][A-Za-z0-9_]*)\s+""[^""]*""\s+([^\s]+)", RegexOptions.Multiline)]
    private static partial Regex PragmaParamRegex();

    [GeneratedRegex(@"\b(?:COMPAT_TEXTURE|texture2D|texture)\s*\(")]
    private static partial Regex TextureCallRegex();

    [GeneratedRegex(@"^\s*#include\s+""([^""]+)""\s*$", RegexOptions.Multiline)]
    private static partial Regex IncludeDirectiveRegex();
}
