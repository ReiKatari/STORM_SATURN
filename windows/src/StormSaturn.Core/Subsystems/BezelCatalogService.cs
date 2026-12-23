// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;
using System.Text.RegularExpressions;
using SkiaSharp;
using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;

namespace StormSaturn.Core.Subsystems;

public sealed class BezelEntry
{
    public string Id { get; set; } = string.Empty;
    public string Platform { get; set; } = "saturn";
    public string System { get; set; } = "ALL";
    public string VariantStyle { get; set; } = "hardware_art";
    public string Title { get; set; } = string.Empty;
    public string AssetFile { get; set; } = string.Empty;
    public string PortraitAssetFile { get; set; } = string.Empty;
    public int CutLeft { get; set; }
    public int CutTop { get; set; }
    public int CutRight { get; set; }
    public int CutBottom { get; set; }
    public int CanvasW { get; set; } = 1600;
    public int CanvasH { get; set; } = 900;
    public int PortraitCutLeft { get; set; }
    public int PortraitCutTop { get; set; }
    public int PortraitCutRight { get; set; }
    public int PortraitCutBottom { get; set; }
    public int PortraitCanvasW { get; set; } = 720;
    public int PortraitCanvasH { get; set; } = 1600;
    public float PortraitCutoutLeft { get; set; }
    public float PortraitCutoutTop { get; set; }
    public float PortraitCutoutRight { get; set; }
    public float PortraitCutoutBottom { get; set; }
    public string AccentHex { get; set; } = "#38BDF8";

    [JsonIgnore]
    public bool IsCustom { get; set; }

    [JsonIgnore]
    public string FullPath { get; set; } = string.Empty;

    [JsonIgnore]
    public string PortraitFullPath { get; set; } = string.Empty;
}

[JsonSourceGenerationOptions(PropertyNameCaseInsensitive = true, WriteIndented = true)]
[JsonSerializable(typeof(BezelEntry))]
[JsonSerializable(typeof(List<BezelEntry>))]
internal partial class BezelCatalogJsonContext : JsonSerializerContext
{
}

/// <summary>
/// Loads bundled artistic Sega Saturn / ST-V bezels from bezels/bezels_catalog.json
/// and custom user .png/.webp/.cfg bezels from SaturnPaths.CustomBezelsDirectory with automatic
/// transparent alpha cutout scanning, RetroArch .cfg overlay0_overlay parsing, and JSON sidecars.
/// </summary>
public sealed class BezelCatalogService
{
    private static readonly Lazy<BezelCatalogService> s_instance = new(() => new BezelCatalogService());
    public static BezelCatalogService Instance => s_instance.Value;

    private static readonly Regex s_cfgOverlayRegex = new(
        @"^\s*overlay0_overlay\s*=\s*""?([^""\r\n]+)""?",
        RegexOptions.IgnoreCase | RegexOptions.Compiled | RegexOptions.Multiline);

    private readonly object _lock = new();
    private readonly List<BezelEntry> _entries = [];
    private readonly Dictionary<string, SKBitmap?> _bitmapCache = new(StringComparer.OrdinalIgnoreCase);
    private bool _loaded;

    private BezelCatalogService()
    {
    }

    public IReadOnlyList<BezelEntry> GetAllBezels()
    {
        EnsureLoaded();
        lock (_lock)
        {
            return [.. _entries];
        }
    }

    public IReadOnlyList<BezelEntry> GetBezelsForPlatform(SaturnPlatformKind platform)
    {
        EnsureLoaded();
        string sysCode = MapPlatformCode(platform);
        lock (_lock)
        {
            var platMatches = _entries.Where(e => string.Equals(e.System, sysCode, StringComparison.OrdinalIgnoreCase)).ToList();
            var universal = _entries.Where(e => string.Equals(e.System, "ALL", StringComparison.OrdinalIgnoreCase)).ToList();
            var custom = _entries.Where(e => e.IsCustom).ToList();
            var result = new List<BezelEntry>(platMatches.Count + universal.Count + custom.Count);
            result.AddRange(platMatches);
            foreach (var u in universal)
            {
                if (!result.Any(r => string.Equals(r.Id, u.Id, StringComparison.OrdinalIgnoreCase)))
                    result.Add(u);
            }
            foreach (var c in custom)
            {
                if (!result.Any(r => string.Equals(r.Id, c.Id, StringComparison.OrdinalIgnoreCase)))
                    result.Add(c);
            }
            return result;
        }
    }

    public bool IsImageBezelKey(string? key)
    {
        if (string.IsNullOrWhiteSpace(key) || string.Equals(key.Trim(), "none", StringComparison.OrdinalIgnoreCase))
        {
            return false;
        }

        EnsureLoaded();
        string trimmed = key.Trim();
        lock (_lock)
        {
            if (_entries.Any(e => string.Equals(e.Id, trimmed, StringComparison.OrdinalIgnoreCase)))
                return true;
        }
        return File.Exists(trimmed);
    }

    private static readonly Dictionary<string, string> s_legacyBezelStyleMap = new(StringComparer.OrdinalIgnoreCase)
    {
        ["side_saturn_jp_hw"] = "hardware_art",
        ["side_saturn_skeleton"] = "classic_cartridge",
        ["bp_saturn_classic"] = "retro_magazine",
        ["duimon_saturn_gray"] = "super_border",
        ["duimon_saturn_white"] = "hardware_art",
        ["duimon_saturn_gold"] = "retro_magazine",
        ["side_stv_titan"] = "hardware_art",
        ["duimon_stv_arcade"] = "cyber_arcade",
        ["duimon_pvm20"] = "museum_dark",
        ["univ_storm_carbon"] = "super_border",
    };

    public BezelEntry? FindBezel(string? key, SaturnPlatformKind? platform = null)
    {
        if (string.IsNullOrWhiteSpace(key) || string.Equals(key.Trim(), "none", StringComparison.OrdinalIgnoreCase))
        {
            return null;
        }

        EnsureLoaded();
        string trimmed = key.Trim();
        lock (_lock)
        {
            var found = _entries.FirstOrDefault(e => string.Equals(e.Id, trimmed, StringComparison.OrdinalIgnoreCase));
            if (found != null) return found;
            found = _entries.FirstOrDefault(e => string.Equals(e.FullPath, trimmed, StringComparison.OrdinalIgnoreCase));
            if (found != null) return found;

            string pKey = MapPlatformKey(platform ?? SaturnPlatformKind.SegaSaturn);
            string mappedStyle = s_legacyBezelStyleMap.TryGetValue(trimmed, out var legacyStyle) ? legacyStyle : trimmed;
            found = _entries.FirstOrDefault(e => string.Equals(e.Id, $"{pKey}__{mappedStyle}", StringComparison.OrdinalIgnoreCase))
                 ?? _entries.FirstOrDefault(e => string.Equals(e.Platform, pKey, StringComparison.OrdinalIgnoreCase)
                                               && string.Equals(e.VariantStyle, mappedStyle, StringComparison.OrdinalIgnoreCase));
            if (found != null) return found;
        }

        if (File.Exists(trimmed))
        {
            var adhoc = BuildCustomEntryFromFile(trimmed);
            if (adhoc != null)
            {
                lock (_lock)
                {
                    if (!_entries.Any(e => string.Equals(e.Id, adhoc.Id, StringComparison.OrdinalIgnoreCase)))
                        _entries.Add(adhoc);
                }
            }
            return adhoc;
        }

        return null;
    }

    public SKBitmap? LoadBezelBitmap(string key, bool isPortrait = false, SaturnPlatformKind? platform = null)
    {
        if (string.IsNullOrWhiteSpace(key) || string.Equals(key.Trim(), "none", StringComparison.OrdinalIgnoreCase))
        {
            return null;
        }

        var entry = FindBezel(key, platform);
        string path = isPortrait && entry != null && !string.IsNullOrWhiteSpace(entry.PortraitFullPath) && File.Exists(entry.PortraitFullPath)
            ? entry.PortraitFullPath
            : (entry?.FullPath ?? (File.Exists(key) ? key : string.Empty));
        if (string.IsNullOrEmpty(path) || !File.Exists(path))
        {
            return null;
        }

        lock (_lock)
        {
            if (_bitmapCache.TryGetValue(path, out var cached))
            {
                return cached;
            }
        }

        SKBitmap? bmp = null;
        try
        {
            bmp = SKBitmap.Decode(path);
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"[BezelCatalogService] Failed to decode bezel '{path}': {ex.Message}");
        }

        lock (_lock)
        {
            if (_bitmapCache.TryGetValue(path, out var existing))
            {
                bmp?.Dispose();
                return existing;
            }
            _bitmapCache[path] = bmp;
            return bmp;
        }
    }

    public BezelEntry? ImportCustomBezel(string sourceFilePath)
    {
        if (string.IsNullOrWhiteSpace(sourceFilePath) || !File.Exists(sourceFilePath))
        {
            return null;
        }

        SaturnPaths.EnsureDirectories();
        string customDir = SaturnPaths.CustomBezelsDirectory;
        string ext = Path.GetExtension(sourceFilePath).ToLowerInvariant();
        string destPath = Path.Combine(customDir, Path.GetFileName(sourceFilePath));

        try
        {
            string? resolvedDestImage = null;
            string? stemOverride = null;

            if (ext == ".cfg")
            {
                string cfgText = File.ReadAllText(sourceFilePath);
                File.Copy(sourceFilePath, destPath, overwrite: true);
                stemOverride = Path.GetFileNameWithoutExtension(destPath);

                string? overlayRel = ParseCfgOverlayImagePath(cfgText);
                if (!string.IsNullOrWhiteSpace(overlayRel))
                {
                    string srcDir = Path.GetDirectoryName(sourceFilePath) ?? string.Empty;
                    string resolvedImg = Path.IsPathRooted(overlayRel)
                        ? overlayRel
                        : Path.GetFullPath(Path.Combine(srcDir, overlayRel));
                    if (File.Exists(resolvedImg))
                    {
                        string imgDest = Path.Combine(customDir, Path.GetFileName(resolvedImg));
                        File.Copy(resolvedImg, imgDest, overwrite: true);
                        resolvedDestImage = imgDest;
                        if (!string.Equals(Path.GetFileName(resolvedImg), overlayRel, StringComparison.Ordinal))
                        {
                            string rewritten = s_cfgOverlayRegex.Replace(cfgText, $"overlay0_overlay = \"{Path.GetFileName(resolvedImg)}\"");
                            File.WriteAllText(destPath, rewritten);
                        }
                    }
                }
            }
            else if (ext is ".png" or ".webp" or ".jpg" or ".jpeg")
            {
                File.Copy(sourceFilePath, destPath, overwrite: true);
                resolvedDestImage = destPath;
                stemOverride = Path.GetFileNameWithoutExtension(destPath);
            }
            else
            {
                return null;
            }

            // Copy an existing JSON sidecar from source directory if present; otherwise generate one
            string srcSidecar = Path.ChangeExtension(sourceFilePath, ".json");
            string dstSidecar = Path.Combine(customDir, (stemOverride ?? Path.GetFileNameWithoutExtension(destPath)) + ".json");
            if (File.Exists(srcSidecar) && !string.Equals(srcSidecar, dstSidecar, StringComparison.OrdinalIgnoreCase))
            {
                File.Copy(srcSidecar, dstSidecar, overwrite: true);
            }
            else if (!string.IsNullOrEmpty(resolvedDestImage) && File.Exists(resolvedDestImage) && !File.Exists(dstSidecar))
            {
                var probed = BuildCustomEntryFromFile(resolvedDestImage, stemOverride);
                if (probed != null)
                {
                    string json = JsonSerializer.Serialize(probed, BezelCatalogJsonContext.Default.BezelEntry);
                    File.WriteAllText(dstSidecar, json, Encoding.UTF8);
                }
            }

            ReloadCatalog();
            string expectedKey = "custom:" + (stemOverride ?? Path.GetFileNameWithoutExtension(destPath));
            return FindBezel(expectedKey)
                ?? _entries.FirstOrDefault(e => e.IsCustom && string.Equals(Path.GetFileNameWithoutExtension(e.FullPath), Path.GetFileNameWithoutExtension(destPath), StringComparison.OrdinalIgnoreCase));
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"[BezelCatalogService] Failed importing bezel '{sourceFilePath}': {ex.Message}");
            return null;
        }
    }

    public void ReloadCatalog()
    {
        lock (_lock)
        {
            _loaded = false;
            foreach (var bmp in _bitmapCache.Values)
            {
                bmp?.Dispose();
            }
            _bitmapCache.Clear();
            _entries.Clear();
        }
        EnsureLoaded();
    }

    private void EnsureLoaded()
    {
        lock (_lock)
        {
            if (_loaded) return;
            _loaded = true;
            LoadBundledCatalogLocked();
            LoadCustomBezelsLocked();
        }
    }

    private void LoadBundledCatalogLocked()
    {
        string? assetsDir = ResolveBundledBezelsDir();
        if (string.IsNullOrEmpty(assetsDir)) return;

        string catalogPath = Path.Combine(assetsDir, "bezels_catalog.json");
        if (!File.Exists(catalogPath)) return;

        try
        {
            string json = File.ReadAllText(catalogPath, Encoding.UTF8);
            var list = JsonSerializer.Deserialize(json, BezelCatalogJsonContext.Default.ListBezelEntry);
            if (list == null) return;

            string assetsRoot = Directory.GetParent(assetsDir)?.FullName ?? assetsDir;
            foreach (var item in list)
            {
                if (string.IsNullOrWhiteSpace(item.Id) || string.IsNullOrWhiteSpace(item.AssetFile))
                    continue;
                string full = ResolveBundledAssetPath(assetsDir, assetsRoot, item.AssetFile);
                if (File.Exists(full))
                {
                    item.FullPath = full;
                    if (!string.IsNullOrWhiteSpace(item.PortraitAssetFile))
                    {
                        string pFull = ResolveBundledAssetPath(assetsDir, assetsRoot, item.PortraitAssetFile);
                        if (File.Exists(pFull))
                            item.PortraitFullPath = pFull;
                    }
                    item.IsCustom = false;
                    _entries.Add(item);
                }
            }
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"[BezelCatalogService] Failed reading bezels_catalog.json: {ex.Message}");
        }
    }

    private void LoadCustomBezelsLocked()
    {
        var scanDirs = new[]
        {
            SaturnPaths.CustomBezelsDirectory,
            SaturnPaths.OverlaysDirectory
        };

        var claimedImages = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

        foreach (string dir in scanDirs)
        {
            if (!Directory.Exists(dir)) continue;

            foreach (string cfgFile in Directory.EnumerateFiles(dir, "*.cfg", SearchOption.TopDirectoryOnly))
            {
                try
                {
                    string cfgText = File.ReadAllText(cfgFile);
                    string? overlayRel = ParseCfgOverlayImagePath(cfgText);
                    if (string.IsNullOrWhiteSpace(overlayRel)) continue;

                    string imgPath = Path.IsPathRooted(overlayRel)
                        ? overlayRel
                        : Path.GetFullPath(Path.Combine(dir, overlayRel));
                    if (!File.Exists(imgPath)) continue;

                    claimedImages.Add(imgPath);
                    var entry = BuildCustomEntryFromFile(imgPath, Path.GetFileNameWithoutExtension(cfgFile));
                    if (entry != null && !_entries.Any(e => string.Equals(e.Id, entry.Id, StringComparison.OrdinalIgnoreCase)))
                    {
                        _entries.Add(entry);
                    }
                }
                catch
                {
                }
            }

            foreach (string imgFile in Directory.EnumerateFiles(dir, "*.*", SearchOption.TopDirectoryOnly)
                .Where(f => f.EndsWith(".png", StringComparison.OrdinalIgnoreCase)
                         || f.EndsWith(".webp", StringComparison.OrdinalIgnoreCase)
                         || f.EndsWith(".jpg", StringComparison.OrdinalIgnoreCase)
                         || f.EndsWith(".jpeg", StringComparison.OrdinalIgnoreCase)))
            {
                if (claimedImages.Contains(imgFile)) continue;
                var entry = BuildCustomEntryFromFile(imgFile);
                if (entry != null && !_entries.Any(e => string.Equals(e.Id, entry.Id, StringComparison.OrdinalIgnoreCase)))
                {
                    _entries.Add(entry);
                }
            }
        }
    }

    private static string? ParseCfgOverlayImagePath(string cfgText)
    {
        var m = s_cfgOverlayRegex.Match(cfgText);
        return m.Success ? m.Groups[1].Value.Trim() : null;
    }

    private static BezelEntry? BuildCustomEntryFromFile(string imagePath, string? titleOverride = null)
    {
        try
        {
            using var bmp = SKBitmap.Decode(imagePath);
            if (bmp == null || bmp.Width < 32 || bmp.Height < 32) return null;

            string stem = titleOverride ?? Path.GetFileNameWithoutExtension(imagePath);
            BezelEntry? sidecar = TryReadSidecar(imagePath, stem);

            int cutL, cutT, cutR, cutB;
            if (sidecar != null && sidecar.CutRight > sidecar.CutLeft + 16 && sidecar.CutBottom > sidecar.CutTop + 16)
            {
                cutL = Math.Clamp(sidecar.CutLeft, 0, bmp.Width - 16);
                cutT = Math.Clamp(sidecar.CutTop, 0, bmp.Height - 16);
                cutR = Math.Clamp(sidecar.CutRight, cutL + 16, bmp.Width);
                cutB = Math.Clamp(sidecar.CutBottom, cutT + 16, bmp.Height);
            }
            else
            {
                ScanTransparentCutout(bmp, out cutL, out cutT, out cutR, out cutB);
            }

            return new BezelEntry
            {
                Id = "custom:" + stem,
                System = !string.IsNullOrWhiteSpace(sidecar?.System) ? sidecar.System : "ALL",
                VariantStyle = !string.IsNullOrWhiteSpace(sidecar?.VariantStyle) ? sidecar.VariantStyle : "custom",
                Title = !string.IsNullOrWhiteSpace(sidecar?.Title) ? sidecar.Title : stem.Replace('_', ' ').Replace('-', ' '),
                AssetFile = Path.GetFileName(imagePath),
                CutLeft = cutL,
                CutTop = cutT,
                CutRight = cutR,
                CutBottom = cutB,
                CanvasW = bmp.Width,
                CanvasH = bmp.Height,
                AccentHex = !string.IsNullOrWhiteSpace(sidecar?.AccentHex) ? sidecar.AccentHex : "#38BDF8",
                IsCustom = true,
                FullPath = imagePath
            };
        }
        catch
        {
            return null;
        }
    }

    private static BezelEntry? TryReadSidecar(string imagePath, string stem)
    {
        string dir = Path.GetDirectoryName(imagePath) ?? string.Empty;
        string[] candidates =
        [
            Path.Combine(dir, stem + ".json"),
            Path.ChangeExtension(imagePath, ".json"),
            imagePath + ".json",
        ];

        foreach (string path in candidates)
        {
            if (!File.Exists(path)) continue;
            try
            {
                string json = File.ReadAllText(path, Encoding.UTF8);
                var parsed = JsonSerializer.Deserialize(json, BezelCatalogJsonContext.Default.BezelEntry);
                if (parsed != null) return parsed;
            }
            catch
            {
            }
        }
        return null;
    }

    /// <summary>
    /// Scans the central region of a bezel bitmap for its transparent cutout rectangle (alpha &lt; 24).
    /// Falls back to a centered 4:3 cutout if the image has no transparent window.
    /// </summary>
    private static void ScanTransparentCutout(SKBitmap bmp, out int cutL, out int cutT, out int cutR, out int cutB)
    {
        int w = bmp.Width;
        int h = bmp.Height;
        int cx = w / 2;
        int cy = h / 2;

        int seedX = -1, seedY = -1;
        for (int dy = -h / 8; dy <= h / 8 && seedX < 0; dy += Math.Max(1, h / 32))
        {
            for (int dx = -w / 8; dx <= w / 8; dx += Math.Max(1, w / 32))
            {
                int px = Math.Clamp(cx + dx, 0, w - 1);
                int py = Math.Clamp(cy + dy, 0, h - 1);
                if (bmp.GetPixel(px, py).Alpha < 24)
                {
                    seedX = px;
                    seedY = py;
                    break;
                }
            }
        }

        if (seedX >= 0)
        {
            int left = seedX;
            while (left > 0 && bmp.GetPixel(left - 1, seedY).Alpha < 24) left--;
            int right = seedX;
            while (right < w - 1 && bmp.GetPixel(right + 1, seedY).Alpha < 24) right++;

            int top = seedY;
            while (top > 0 && bmp.GetPixel(seedX, top - 1).Alpha < 24) top--;
            int bottom = seedY;
            while (bottom < h - 1 && bmp.GetPixel(seedX, bottom + 1).Alpha < 24) bottom++;

            if (right - left >= w * 0.25 && bottom - top >= h * 0.25)
            {
                cutL = left;
                cutT = top;
                cutR = right + 1;
                cutB = bottom + 1;
                return;
            }
        }

        int fallbackH = Math.Max(32, h - 20);
        int fallbackW = Math.Min(w - 20, (int)Math.Round(fallbackH * (4.0 / 3.0)));
        cutL = (w - fallbackW) / 2;
        cutT = (h - fallbackH) / 2;
        cutR = cutL + fallbackW;
        cutB = cutT + fallbackH;
    }

    private static string? ResolveBundledBezelsDir()
    {
        string[] candidates =
        [
            Path.Combine(AppContext.BaseDirectory, "bezels"),
            Path.Combine(AppContext.BaseDirectory, "assets", "bezels"),
            @"F:\STORM SATURN\windows\assets\bezels",
        ];
        return candidates.FirstOrDefault(Directory.Exists);
    }

    private static string ResolveBundledAssetPath(string assetsDir, string assetsRoot, string assetFile)
    {
        string rel = assetFile.Replace('/', Path.DirectorySeparatorChar).Replace('\\', Path.DirectorySeparatorChar);
        string full = Path.Combine(assetsRoot, rel);
        if (File.Exists(full)) return full;
        string prefix = "bezels" + Path.DirectorySeparatorChar;
        if (rel.StartsWith(prefix, StringComparison.OrdinalIgnoreCase))
        {
            string sub = Path.Combine(assetsDir, rel[prefix.Length..]);
            if (File.Exists(sub)) return sub;
        }
        return Path.Combine(assetsDir, Path.GetFileName(rel));
    }

    public static string MapPlatformKey(SaturnPlatformKind platform) => platform switch
    {
        SaturnPlatformKind.VSaturn => "v_saturn",
        SaturnPlatformKind.HiSaturn => "hi_saturn",
        SaturnPlatformKind.SegaStv => "stv",
        _ => "saturn",
    };

    public static string MapPlatformCode(SaturnPlatformKind platform) => platform switch
    {
        SaturnPlatformKind.VSaturn => "V_SATURN",
        SaturnPlatformKind.HiSaturn => "HI_SATURN",
        SaturnPlatformKind.SegaStv => "STV",
        _ => "SATURN",
    };
}
