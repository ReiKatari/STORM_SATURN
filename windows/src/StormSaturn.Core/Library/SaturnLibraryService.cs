// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.IO.Compression;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;
using StormSaturn.Core.Subsystems;

namespace StormSaturn.Core.Library;

public enum SaturnLibraryFilter
{
    All = 0,
    Favorites = 1,
    Recent = 2,
    Unplayed = 3,
    HasSaves = 4,
    MultiDisc = 5,
    RetroAchievements = 6,
    RussianTranslations = 7,
    SegaSaturn = 8,
    SegaStv = 10,
    VSaturn = 11,
    HiSaturn = 12,
}

public enum SaturnSortMode
{
    Title = 0,
    Recent = 1,
    PlayTime = 2,
    Region = 3,
}

/// <summary>
/// Scans Sega Saturn disc images (.chd, .cue, .ccd, .iso, .mds, .m3u, .zip, .7z),
/// inspects IP.BIN headers via storm_saturn_inspect_disc, fetches Libretro box art,
/// and manages favorites, playtime, multi-disc groups, and per-game core overrides.
/// </summary>
public sealed class SaturnLibraryService
{
    private static readonly string[] s_supportedExts = [".m3u", ".chd", ".cue", ".ccd", ".iso", ".mds", ".mdf", ".bin", ".img", ".zip", ".7z", ".rar"];
    private static readonly HttpClient s_coverHttp = new() { Timeout = TimeSpan.FromSeconds(15) };
    private static readonly Regex s_discNumberRegex = new(@"(?:\(|\[|\b)(?:Disc|Disk|CD|Part|Диск)\s*(\d+)(?:\s*(?:of|/)\s*(\d+))?(?:\)|\]|\b)", RegexOptions.IgnoreCase | RegexOptions.Compiled);
    private static readonly Regex s_libretroUnsafeChars = new(@"[&*/:?<>|\\""]", RegexOptions.Compiled);
    private static readonly Dictionary<string, string> s_stvShortnameAliases = new(StringComparer.OrdinalIgnoreCase)
    {
        ["colmns97"] = "Columns '97",
        ["puyosun"] = "Puyo Puyo Sun",
        ["diehard"] = "Die Hard Arcade",
        ["dnmtdeka"] = "Dynamite Deka",
        ["shienryu"] = "Shienryu",
        ["cotton2"] = "Cotton 2",
        ["cottonbm"] = "Cotton Boomerang",
        ["bakubaku"] = "Baku Baku Animal",
        ["vfremix"] = "Virtua Fighter Remix",
        ["vfkids"] = "Virtua Fighter Kids",
        ["gaxeduel"] = "Golden Axe - The Duel",
        ["suikoenb"] = "Suiko Enbu",
        ["soukyug"] = "Soukyugurentai",
        ["smleague"] = "Super Major League",
        ["winterht"] = "Winter Heat",
        ["hanagumi"] = "Hanagumi Taisen Columns",
        ["maruchan"] = "Maru-Chan de Goo!",
        ["groovef"] = "Groove on Fight",
        ["grdforce"] = "Guardian Force",
        ["astrass"] = "Astra Superstars",
        ["sandor"] = "Puzzle & Action: Sand-R",
        ["znpwfv"] = "Zen Nippon Pro Wrestling Featuring Virtua",
        ["shanhigw"] = "Shanghai: The Great Wall",
        ["pblbeach"] = "Pebble Beach - The Great Shot",
        ["decathlt"] = "Decathlete",
        ["othellos"] = "Othello Shiyouyo",
        ["rsgun"] = "Radiant Silvergun",
    };

    private readonly List<SaturnGameRecord> _games = [];
    private readonly object _lock = new();
    private readonly SemaphoreSlim _coverSemaphore = new(4, 4);

    public IReadOnlyList<SaturnGameRecord> AllGames { get { lock (_lock) return _games.ToList(); } }
    public event Action? LibraryChanged;

    public void PopulateVerifyUiSamples(IEnumerable<SaturnGameRecord> samples)
    {
        lock (_lock)
        {
            if (_games.Count > 0) return;
            _games.AddRange(samples);
        }
        LibraryChanged?.Invoke();
    }

    public SaturnLibraryService()
    {
        LoadCache();
    }

    public static bool IsSupportedDiscExtension(string path)
    {
        string ext = Path.GetExtension(path);
        return s_supportedExts.Any(e => string.Equals(e, ext, StringComparison.OrdinalIgnoreCase));
    }

    public static string ResolvePlayableDiscPath(string path, SaturnPlatformKind platformKind)
    {
        if (string.IsNullOrWhiteSpace(path) || !File.Exists(path)) return path;
        string ext = Path.GetExtension(path).ToLowerInvariant();
        if (ext == ".zip" && platformKind == SaturnPlatformKind.SegaStv) return path;
        if (ext is not (".zip" or ".7z" or ".rar")) return path;

        try
        {
            string key = Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(System.Text.Encoding.UTF8.GetBytes(path + "|" + new FileInfo(path).Length)))[..16];
            string outDir = Path.Combine(SaturnPaths.CacheDirectory, "disc_cache", key);
            string marker = Path.Combine(outDir, ".extracted");
            if (!File.Exists(marker))
            {
                if (Directory.Exists(outDir))
                {
                    try { Directory.Delete(outDir, recursive: true); } catch { }
                }
                Directory.CreateDirectory(outDir);
                if (ext == ".zip")
                {
                    System.IO.Compression.ZipFile.ExtractToDirectory(path, outDir, overwriteFiles: true);
                }
                else
                {
                    string? sevenZip = Find7zExecutable();
                    if (sevenZip != null)
                    {
                        using var proc = System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo
                        {
                            FileName = sevenZip,
                            Arguments = $"x -y \"-o{outDir}\" \"{path}\"",
                            CreateNoWindow = true,
                            UseShellExecute = false
                        });
                        proc?.WaitForExit(120000);
                    }
                }
                File.WriteAllText(marker, DateTime.UtcNow.ToString("O"));
            }

            string[] prio = [".m3u", ".cue", ".chd", ".iso", ".ccd", ".mds", ".mdf"];
            var allFiles = Directory.EnumerateFiles(outDir, "*.*", new EnumerationOptions
            {
                RecurseSubdirectories = true,
                IgnoreInaccessible = true,
                AttributesToSkip = FileAttributes.System | FileAttributes.Hidden
            }).ToList();
            foreach (string pe in prio)
            {
                string? match = allFiles.FirstOrDefault(f => string.Equals(Path.GetExtension(f), pe, StringComparison.OrdinalIgnoreCase));
                if (!string.IsNullOrWhiteSpace(match)) return match;
            }
        }
        catch (Exception ex)
        {
            Console.Error.WriteLine($"[SaturnLibraryService] Archive extract error '{path}': {ex.Message}");
        }
        return path;
    }

    private static string? Find7zExecutable()
    {
        string[] candidates = [
            Path.Combine(AppContext.BaseDirectory, "tools", "7z.exe"),
            Path.Combine(AppContext.BaseDirectory, "7z.exe"),
            @"C:\Program Files\7-Zip\7z.exe",
            @"C:\Program Files (x86)\7-Zip\7z.exe",
            "7z.exe"
        ];
        foreach (string c in candidates)
        {
            if (c == "7z.exe" || File.Exists(c)) return c;
        }
        return null;
    }

    public static IReadOnlyList<DriveInfo> EnumerateReadyDrives()
    {
        var drives = new List<DriveInfo>();
        try
        {
            foreach (var d in DriveInfo.GetDrives())
            {
                try
                {
                    if (d.IsReady && d.DriveType is DriveType.Fixed or DriveType.Removable)
                    {
                        drives.Add(d);
                    }
                }
                catch { }
            }
        }
        catch { }
        return drives;
    }

    public async Task ScanDirectoriesAsync(IEnumerable<string> configuredDirs, CancellationToken ct = default)
    {
        var allConfigured = new List<string>();
        var dirs = new List<string>();
        var offlineDirs = new List<string>();
        foreach (string d in SaturnPaths.DiscoverGameDirectories().Concat(configuredDirs ?? []))
        {
            if (string.IsNullOrWhiteSpace(d)) continue;
            if (!allConfigured.Contains(d, StringComparer.OrdinalIgnoreCase))
            {
                allConfigured.Add(d);
            }
            if (Directory.Exists(d))
            {
                if (!dirs.Contains(d, StringComparer.OrdinalIgnoreCase)) dirs.Add(d);
            }
            else
            {
                if (!offlineDirs.Contains(d, StringComparer.OrdinalIgnoreCase)) offlineDirs.Add(d);
            }
        }

        await Task.Run(() =>
        {
            var foundPaths = new List<string>();
            var m3uReferencedDiscs = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            var safeEnumOpts = new EnumerationOptions
            {
                RecurseSubdirectories = true,
                IgnoreInaccessible = true,
                AttributesToSkip = FileAttributes.System | FileAttributes.Hidden
            };

            foreach (string dir in dirs)
            {
                if (ct.IsCancellationRequested) break;
                try
                {
                    foreach (string file in Directory.EnumerateFiles(dir, "*.*", safeEnumOpts))
                    {
                        if (ct.IsCancellationRequested) break;
                        if (!IsSupportedDiscExtension(file)) continue;
                        foundPaths.Add(file);

                        string extLower = Path.GetExtension(file).ToLowerInvariant();
                        string baseDir = Path.GetDirectoryName(file) ?? dir;
                        if (extLower == ".m3u")
                        {
                            try
                            {
                                foreach (string line in File.ReadLines(file))
                                {
                                    string t = line.Trim();
                                    if (string.IsNullOrWhiteSpace(t) || t.StartsWith('#')) continue;
                                    m3uReferencedDiscs.Add(Path.GetFullPath(Path.Combine(baseDir, t)));
                                }
                            }
                            catch { }
                        }
                        else if (extLower == ".cue")
                        {
                            try
                            {
                                foreach (string line in File.ReadLines(file))
                                {
                                    string t = line.Trim();
                                    if (!t.StartsWith("FILE ", StringComparison.OrdinalIgnoreCase)) continue;
                                    string? refName = null;
                                    int q1 = t.IndexOf('"');
                                    if (q1 >= 0)
                                    {
                                        int q2 = t.IndexOf('"', q1 + 1);
                                        if (q2 > q1) refName = t.Substring(q1 + 1, q2 - q1 - 1).Trim();
                                    }
                                    else
                                    {
                                        var parts = t.Split(' ', StringSplitOptions.RemoveEmptyEntries);
                                        if (parts.Length >= 2) refName = parts[1].Trim();
                                    }
                                    if (!string.IsNullOrWhiteSpace(refName))
                                    {
                                        m3uReferencedDiscs.Add(Path.GetFullPath(Path.Combine(baseDir, refName)));
                                    }
                                }
                            }
                            catch { }
                        }
                        else if (extLower == ".ccd")
                        {
                            string stem = Path.GetFileNameWithoutExtension(file);
                            m3uReferencedDiscs.Add(Path.GetFullPath(Path.Combine(baseDir, stem + ".img")));
                            m3uReferencedDiscs.Add(Path.GetFullPath(Path.Combine(baseDir, stem + ".sub")));
                        }
                        else if (extLower == ".mds")
                        {
                            string stem = Path.GetFileNameWithoutExtension(file);
                            m3uReferencedDiscs.Add(Path.GetFullPath(Path.Combine(baseDir, stem + ".mdf")));
                        }
                        else if (extLower == ".gdi")
                        {
                            try
                            {
                                foreach (string line in File.ReadLines(file).Skip(1))
                                {
                                    string t = line.Trim();
                                    if (string.IsNullOrWhiteSpace(t)) continue;
                                    int q1 = t.IndexOf('"');
                                    string? refName = null;
                                    if (q1 >= 0)
                                    {
                                        int q2 = t.IndexOf('"', q1 + 1);
                                        if (q2 > q1) refName = t.Substring(q1 + 1, q2 - q1 - 1).Trim();
                                    }
                                    else
                                    {
                                        var parts = t.Split(' ', StringSplitOptions.RemoveEmptyEntries);
                                        if (parts.Length >= 5) refName = parts[4].Trim();
                                    }
                                    if (!string.IsNullOrWhiteSpace(refName))
                                    {
                                        m3uReferencedDiscs.Add(Path.GetFullPath(Path.Combine(baseDir, refName)));
                                    }
                                }
                            }
                            catch { }
                        }
                    }
                }
                catch { }
            }

            // Hide individual discs referenced inside an .m3u playlist so multi-disc games appear cleanly as one entry
            var filteredPaths = foundPaths
                .Where(p => !m3uReferencedDiscs.Contains(Path.GetFullPath(p)))
                .Distinct(StringComparer.OrdinalIgnoreCase)
                .ToList();

            var inspected = new List<SaturnGameRecord>(filteredPaths.Count);
            var existingMap = AllGames.ToDictionary(g => g.FilePath, StringComparer.OrdinalIgnoreCase);
            var seenPaths = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

            foreach (string path in filteredPaths)
            {
                if (ct.IsCancellationRequested) break;
                seenPaths.Add(path);
                if (existingMap.TryGetValue(path, out var prev) && File.Exists(path) && !string.IsNullOrWhiteSpace(prev.ProductId))
                {
                    inspected.Add(prev);
                    continue;
                }
                var rec = InspectDiscFile(path);
                if (rec != null)
                {
                    if (prev != null)
                    {
                        rec.IsFavorite = prev.IsFavorite;
                        rec.PlayCount = prev.PlayCount;
                        rec.PlayTimeSeconds = prev.PlayTimeSeconds;
                        rec.LastPlayedUtc = prev.LastPlayedUtc;
                        rec.CoverLocalPath = prev.CoverLocalPath;
                        rec.OverrideVideoFilter = prev.OverrideVideoFilter;
                        rec.OverrideScaleMode = prev.OverrideScaleMode;
                        rec.OverrideFastForwardMultiplier = prev.OverrideFastForwardMultiplier;
                        rec.OverrideRewindEnabled = prev.OverrideRewindEnabled;
                    }
                    inspected.Add(rec);
                }
            }

            // Preserve cached ROMs from temporarily unplugged external USB/SD drives
            foreach (var prev in existingMap.Values)
            {
                if (string.IsNullOrWhiteSpace(prev.FilePath) || seenPaths.Contains(prev.FilePath)) continue;
                if (IsPathUnderAnyOfflineDir(prev.FilePath, offlineDirs))
                {
                    inspected.Add(prev);
                }
            }

            lock (_lock)
            {
                _games.Clear();
                _games.AddRange(inspected);
            }
            SaveCache();
        }, ct).ConfigureAwait(false);

        LibraryChanged?.Invoke();
    }

    private static bool IsPathUnderAnyOfflineDir(string filePath, IReadOnlyList<string> offlineDirs)
    {
        if (offlineDirs.Count == 0 || string.IsNullOrWhiteSpace(filePath)) return false;
        string fullFile = filePath.Replace('/', '\\');
        foreach (string off in offlineDirs)
        {
            if (string.IsNullOrWhiteSpace(off)) continue;
            string prefix = off.Replace('/', '\\').TrimEnd('\\') + "\\";
            if (fullFile.StartsWith(prefix, StringComparison.OrdinalIgnoreCase) ||
                string.Equals(fullFile, off.Replace('/', '\\'), StringComparison.OrdinalIgnoreCase))
            {
                return true;
            }
        }
        try
        {
            string? root = Path.GetPathRoot(fullFile);
            if (!string.IsNullOrWhiteSpace(root) && !Directory.Exists(root)) return true;
        }
        catch { }
        return false;
    }

    public SaturnGameRecord? ImportSingleFile(string path)
    {
        if (string.IsNullOrWhiteSpace(path) || !File.Exists(path) || !IsSupportedDiscExtension(path)) return null;
        var rec = InspectDiscFile(path);
        if (rec == null) return null;

        lock (_lock)
        {
            int idx = _games.FindIndex(g => string.Equals(g.FilePath, rec.FilePath, StringComparison.OrdinalIgnoreCase));
            if (idx >= 0)
            {
                rec.IsFavorite = _games[idx].IsFavorite;
                rec.PlayCount = _games[idx].PlayCount;
                rec.PlayTimeSeconds = _games[idx].PlayTimeSeconds;
                rec.LastPlayedUtc = _games[idx].LastPlayedUtc;
                rec.CoverLocalPath = _games[idx].CoverLocalPath;
                rec.OverrideVideoFilter = _games[idx].OverrideVideoFilter;
                rec.OverrideScaleMode = _games[idx].OverrideScaleMode;
                rec.OverrideFastForwardMultiplier = _games[idx].OverrideFastForwardMultiplier;
                rec.OverrideRewindEnabled = _games[idx].OverrideRewindEnabled;
                _games[idx] = rec;
            }
            else
            {
                _games.Add(rec);
            }
        }
        SaveCache();
        LibraryChanged?.Invoke();
        return rec;
    }

    public unsafe SaturnGameRecord? InspectDiscFile(string path)
    {
        if (!File.Exists(path)) return null;

        var rec = new SaturnGameRecord
        {
            FilePath = Path.GetFullPath(path),
            FileName = Path.GetFileName(path),
            Format = Path.GetExtension(path).TrimStart('.').ToUpperInvariant(),
            FileSizeBytes = (ulong)new FileInfo(path).Length,
            DiscNumber = 1,
            DiscTotal = 1
        };

        if (NativeSaturnInterop.IsAvailable)
        {
            try
            {
                StormSaturnDiscInfo info = default;
                if (NativeSaturnInterop.storm_saturn_inspect_disc(rec.FilePath, &info) == 0)
                {
                    string nativeTitle = info.GetTitle();
                    if (!string.IsNullOrWhiteSpace(nativeTitle)) rec.Title = nativeTitle;
                    rec.ProductId = info.GetProductId();
                    rec.Version = info.GetVersion();
                    rec.ReleaseDate = info.GetReleaseDate();
                    rec.Region = string.IsNullOrWhiteSpace(info.GetRegion()) ? "WW" : info.GetRegion();
                    rec.Maker = info.GetMaker();
                    if (!string.IsNullOrWhiteSpace(info.GetFormat())) rec.Format = info.GetFormat();
                    rec.DiscNumber = Math.Max(1, info.disc_number);
                    rec.DiscTotal = Math.Max(1, info.disc_total);
                    rec.RaHash = info.GetRaHash();
                    rec.RecommendedCart = info.recommended_cart;
                    rec.Supports3DPad = info.supports_3d_pad != 0;
                    if (info.file_size_bytes > 0) rec.FileSizeBytes = info.file_size_bytes;
                }
            }
            catch
            {
            }
        }

        // Managed enrichment / fallback for M3U, filenames, RUS tags, and ISO/BIN IP.BIN inspection
        if (string.Equals(Path.GetExtension(path), ".m3u", StringComparison.OrdinalIgnoreCase))
        {
            try
            {
                var lines = File.ReadLines(path)
                    .Select(l => l.Trim())
                    .Where(l => !string.IsNullOrWhiteSpace(l) && !l.StartsWith('#'))
                    .ToList();
                if (lines.Count > 0) rec.DiscTotal = Math.Max(rec.DiscTotal, lines.Count);
            }
            catch { }
        }

        var dm = s_discNumberRegex.Match(rec.FileName);
        if (dm.Success)
        {
            if (int.TryParse(dm.Groups[1].Value, out int dn))
            {
                rec.DiscNumber = Math.Max(1, dn);
                rec.DiscTotal = Math.Max(rec.DiscTotal, Math.Max(2, rec.DiscNumber));
            }
            if (dm.Groups[2].Success && int.TryParse(dm.Groups[2].Value, out int dt)) rec.DiscTotal = Math.Max(rec.DiscTotal, dt);
        }

        if (string.IsNullOrWhiteSpace(rec.Title))
        {
            rec.Title = Path.GetFileNameWithoutExtension(rec.FileName);
        }
        if (rec.Region == "WW" || rec.Region == "World")
        {
            rec.Region = ResolveCanonicalRegion(rec.Region, rec.FileName);
        }
        if (rec.FileName.Contains("RUS", StringComparison.OrdinalIgnoreCase) ||
            rec.FileName.Contains("[RUS]", StringComparison.OrdinalIgnoreCase) ||
            rec.Title.Contains("RUS", StringComparison.OrdinalIgnoreCase))
        {
            rec.IsRussianTranslation = true;
        }

        rec.PlatformKind = DetectPlatformKind(rec);

        string cachedCover = FindCachedCover(rec);
        if (!string.IsNullOrEmpty(cachedCover)) rec.CoverLocalPath = cachedCover;
        return rec;
    }

    public static SaturnPlatformKind DetectPlatformKind(SaturnGameRecord rec)
    {
        string combined = $"{rec.FilePath} {rec.FileName} {rec.Title} {rec.Maker} {rec.ProductId}";
        if (combined.Contains("ST-V", StringComparison.OrdinalIgnoreCase) ||
            combined.Contains("STV", StringComparison.OrdinalIgnoreCase) ||
            combined.Contains("TITAN", StringComparison.OrdinalIgnoreCase) ||
            rec.ProductId.StartsWith("STV", StringComparison.OrdinalIgnoreCase))
        {
            return SaturnPlatformKind.SegaStv;
        }
        if (combined.Contains("V-Saturn", StringComparison.OrdinalIgnoreCase) ||
            combined.Contains("VSaturn", StringComparison.OrdinalIgnoreCase) ||
            combined.Contains("Victor", StringComparison.OrdinalIgnoreCase))
        {
            return SaturnPlatformKind.VSaturn;
        }
        if (combined.Contains("Hi-Saturn", StringComparison.OrdinalIgnoreCase) ||
            combined.Contains("HiSaturn", StringComparison.OrdinalIgnoreCase) ||
            combined.Contains("Hitachi", StringComparison.OrdinalIgnoreCase))
        {
            return SaturnPlatformKind.HiSaturn;
        }
        return SaturnPlatformKind.SegaSaturn;
    }

    public void SyncFromSettings(SaturnSettings settings)
    {
        var favSet = new HashSet<string>(settings.FavoriteGames, StringComparer.OrdinalIgnoreCase);
        lock (_lock)
        {
            foreach (var g in _games)
            {
                g.IsFavorite = favSet.Contains(g.FilePath);
                if (settings.PlayTimeSeconds.TryGetValue(g.FilePath, out long secs))
                {
                    g.PlayTimeSeconds = secs;
                }
            }
        }
    }

    public void ToggleFavorite(SaturnGameRecord game, SaturnSettings settings)
    {
        game.IsFavorite = !game.IsFavorite;
        settings.FavoriteGames.RemoveAll(p => string.Equals(p, game.FilePath, StringComparison.OrdinalIgnoreCase));
        if (game.IsFavorite) settings.FavoriteGames.Add(game.FilePath);
        if (!game.IsCloudSgw) SaveCache();
        LibraryChanged?.Invoke();
    }

    public bool DeleteLocalGame(SaturnGameRecord game, SaturnSettings settings)
    {
        if (game.IsCloudSgw || string.IsNullOrWhiteSpace(game.FilePath)) return false;
        string path = game.FilePath;
        try
        {
            if (File.Exists(path))
            {
                var companionTracks = string.Equals(Path.GetExtension(path), ".cue", StringComparison.OrdinalIgnoreCase)
                    ? FindUnsharedCueTracks(path)
                    : [];
                File.Delete(path);
                foreach (string track in companionTracks)
                {
                    try { if (File.Exists(track)) File.Delete(track); } catch { }
                }
            }
        }
        catch
        {
            return false;
        }

        settings.FavoriteGames.RemoveAll(p => string.Equals(p, path, StringComparison.OrdinalIgnoreCase));
        settings.RecentGames.RemoveAll(p => string.Equals(p, path, StringComparison.OrdinalIgnoreCase));
        settings.PlayTimeSeconds.Remove(path);
        RemoveGame(path);
        return true;
    }

    private static List<string> FindUnsharedCueTracks(string cuePath)
    {
        var result = new List<string>();
        try
        {
            string? dir = Path.GetDirectoryName(cuePath);
            if (string.IsNullOrWhiteSpace(dir) || !Directory.Exists(dir)) return result;
            var ownRefs = ExtractCueReferencedFileNames(File.ReadAllText(cuePath, Encoding.UTF8));
            if (ownRefs.Count == 0) return result;

            var shared = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            foreach (string sibling in Directory.EnumerateFiles(dir, "*.*"))
            {
                if (string.Equals(sibling, cuePath, StringComparison.OrdinalIgnoreCase)) continue;
                string ext = Path.GetExtension(sibling);
                if (!string.Equals(ext, ".cue", StringComparison.OrdinalIgnoreCase) &&
                    !string.Equals(ext, ".m3u", StringComparison.OrdinalIgnoreCase)) continue;
                try
                {
                    foreach (string name in ExtractCueReferencedFileNames(File.ReadAllText(sibling, Encoding.UTF8)))
                    {
                        shared.Add(name);
                    }
                }
                catch { }
            }

            foreach (string r in ownRefs)
            {
                if (shared.Contains(r)) continue;
                string full = Path.Combine(dir, r);
                string ext = Path.GetExtension(full).ToLowerInvariant();
                if (ext is ".bin" or ".img" or ".mdf" or ".sub" or ".iso")
                {
                    result.Add(full);
                }
            }
        }
        catch { }
        return result;
    }

    private static HashSet<string> ExtractCueReferencedFileNames(string cueText)
    {
        var names = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach (Match m in Regex.Matches(cueText, @"FILE\s+""([^""]+)""", RegexOptions.IgnoreCase))
        {
            string clean = Path.GetFileName(m.Groups[1].Value.Trim().Replace('\\', '/'));
            if (!string.IsNullOrWhiteSpace(clean)) names.Add(clean);
        }
        foreach (Match m in Regex.Matches(cueText, @"^\s*FILE\s+([^\s""]\S*)", RegexOptions.IgnoreCase | RegexOptions.Multiline))
        {
            string clean = Path.GetFileName(m.Groups[1].Value.Trim().Replace('\\', '/'));
            if (!string.IsNullOrWhiteSpace(clean)) names.Add(clean);
        }
        return names;
    }

    public void RecordPlayStart(SaturnGameRecord game, SaturnSettings settings)
    {
        game.PlayCount++;
        game.LastPlayedUtc = DateTime.UtcNow;
        settings.RecentGames.RemoveAll(p => string.Equals(p, game.FilePath, StringComparison.OrdinalIgnoreCase));
        settings.RecentGames.Insert(0, game.FilePath);
        if (settings.RecentGames.Count > 30) settings.RecentGames.RemoveRange(30, settings.RecentGames.Count - 30);
        SaveCache();
    }

    public void AddPlayTime(SaturnGameRecord game, long deltaSeconds, SaturnSettings settings)
    {
        if (deltaSeconds <= 0) return;
        game.PlayTimeSeconds += deltaSeconds;
        settings.PlayTimeSeconds[game.FilePath] = game.PlayTimeSeconds;
        SaveCache();
    }

    public IReadOnlyList<SaturnGameRecord> Query(string searchQuery, SaturnLibraryFilter filter, SaturnSortMode sort, string? modFilter = null)
    {
        List<SaturnGameRecord> snap;
        lock (_lock) snap = _games.ToList();
        return QueryFrom(snap, searchQuery, filter, sort, modFilter);
    }

    public static IReadOnlyList<SaturnGameRecord> QueryFrom(
        IEnumerable<SaturnGameRecord> source,
        string searchQuery,
        SaturnLibraryFilter filter,
        SaturnSortMode sort,
        string? modFilter = null)
    {
        IEnumerable<SaturnGameRecord> q = source;
        if (!string.IsNullOrWhiteSpace(searchQuery))
        {
            string s = searchQuery.Trim();
            q = q.Where(g =>
                g.Title.Contains(s, StringComparison.OrdinalIgnoreCase) ||
                g.FileName.Contains(s, StringComparison.OrdinalIgnoreCase) ||
                g.ProductId.Contains(s, StringComparison.OrdinalIgnoreCase));
        }

        q = filter switch
        {
            SaturnLibraryFilter.Favorites => q.Where(g => g.IsFavorite),
            SaturnLibraryFilter.Recent => q.Where(g => g.PlayCount > 0 || g.LastPlayedUtc != null),
            SaturnLibraryFilter.Unplayed => q.Where(g => g.PlayCount == 0 && g.PlayTimeSeconds == 0 && g.LastPlayedUtc == null),
            SaturnLibraryFilter.HasSaves => q.Where(HasSaveData),
            SaturnLibraryFilter.MultiDisc => q.Where(g => g.IsMultiDisc),
            SaturnLibraryFilter.RetroAchievements => q.Where(g => !string.IsNullOrWhiteSpace(g.RaHash) || g.RaGameId > 0),
            SaturnLibraryFilter.RussianTranslations => q.Where(g => g.IsRussianTranslation),
            SaturnLibraryFilter.SegaSaturn => q.Where(g => g.PlatformKind.MatchesLinkedGroup(SaturnPlatformKind.SegaSaturn)),
            SaturnLibraryFilter.VSaturn => q.Where(g => g.PlatformKind.MatchesLinkedGroup(SaturnPlatformKind.VSaturn)),
            SaturnLibraryFilter.HiSaturn => q.Where(g => g.PlatformKind.MatchesLinkedGroup(SaturnPlatformKind.HiSaturn)),
            SaturnLibraryFilter.SegaStv => q.Where(g => g.PlatformKind.MatchesLinkedGroup(SaturnPlatformKind.SegaStv)),
            _ => q,
        };

        if (!string.IsNullOrWhiteSpace(modFilter))
        {
            q = q.Where(g => RomModTagExtractor.MatchesModFilter(RomModTagExtractor.ExtractModTags(g), modFilter));
        }

        q = sort switch
        {
            SaturnSortMode.Recent => q.OrderByDescending(g => g.LastPlayedUtc ?? DateTime.MinValue).ThenBy(g => g.GetDisplayTitle(), StringComparer.OrdinalIgnoreCase),
            SaturnSortMode.PlayTime => q.OrderByDescending(g => g.PlayTimeSeconds).ThenBy(g => g.GetDisplayTitle(), StringComparer.OrdinalIgnoreCase),
            SaturnSortMode.Region => q.OrderBy(g => g.RegionBadgeCode).ThenBy(g => g.GetDisplayTitle(), StringComparer.OrdinalIgnoreCase),
            _ => q.OrderBy(g => g.GetDisplayTitle(), StringComparer.OrdinalIgnoreCase),
        };

        return q.ToList();
    }

    public (int TotalModCount, IReadOnlyList<(string Tag, int Count)> Options) GetAvailableModOptions()
    {
        List<SaturnGameRecord> snap;
        lock (_lock) snap = _games.ToList();

        int totalModCount = 0;
        var counts = new Dictionary<string, int>(StringComparer.OrdinalIgnoreCase);
        foreach (var game in snap)
        {
            var tags = RomModTagExtractor.ExtractModTags(game);
            if (tags.Count == 0) continue;
            totalModCount++;
            foreach (var tag in tags)
            {
                counts[tag] = counts.TryGetValue(tag, out int c) ? c + 1 : 1;
            }
        }

        return (totalModCount, RomModTagExtractor.SortModFilterOptions(counts));
    }

    public async Task PreloadAllMissingCoversAsync(CancellationToken ct = default)
    {
        var missing = AllGames.Where(g => string.IsNullOrWhiteSpace(g.CoverLocalPath) || !File.Exists(g.CoverLocalPath)).ToList();
        if (missing.Count == 0) return;

        bool anyFetched = false;
        foreach (var g in missing)
        {
            if (ct.IsCancellationRequested) break;
            string? path = await EnsureCoverArtAsync(g, ct).ConfigureAwait(false);
            if (!string.IsNullOrEmpty(path)) anyFetched = true;
        }
        if (anyFetched)
        {
            SaveCache();
            LibraryChanged?.Invoke();
        }
    }

    public void RemoveGame(string filePath)
    {
        if (string.IsNullOrWhiteSpace(filePath)) return;
        bool removed;
        lock (_lock)
        {
            removed = _games.RemoveAll(g => string.Equals(g.FilePath, filePath, StringComparison.OrdinalIgnoreCase)) > 0;
        }
        if (removed)
        {
            SaveCache();
            LibraryChanged?.Invoke();
        }
    }

    public async Task<string?> EnsureCoverArtAsync(SaturnGameRecord game, CancellationToken ct = default)
    {
        string existing = FindCachedCover(game);
        if (!string.IsNullOrEmpty(existing))
        {
            game.CoverLocalPath = existing;
            return existing;
        }

        await _coverSemaphore.WaitAsync(ct).ConfigureAwait(false);
        try
        {
            bool isStv = game.PlatformKind == SaturnPlatformKind.SegaStv;
            string rawStem = Path.GetFileNameWithoutExtension(game.FileName);
            string cleanTitle = game.GetCleanTitle();
            string cleanName = EscapeLibretroThumbnailTitle(cleanTitle);
            string rawName = EscapeLibretroThumbnailTitle(rawStem);
            string? stvAlias = ResolveStvShortnameAlias(rawStem, cleanTitle, game.Title, game.ProductId);
            string? stvAliasEsc = !string.IsNullOrWhiteSpace(stvAlias) ? EscapeLibretroThumbnailTitle(stvAlias) : null;
            string regionCode = ResolveCanonicalRegion(game.Region, game.FileName);
            List<string> candidates = BuildRegionalBoxArtCandidates(cleanName, rawName, regionCode, isStv, stvAliasEsc);
            foreach (string sgwUrl in SgwStoreService.ResolveLibraryCoverFallbackUrls(game))
            {
                if (!candidates.Contains(sgwUrl, StringComparer.OrdinalIgnoreCase))
                {
                    candidates.Add(sgwUrl);
                }
            }

            Directory.CreateDirectory(SaturnPaths.CoversDirectory);
            string key = BuildCoverCacheKey(game, regionCode);
            string dest = Path.Combine(SaturnPaths.CoversDirectory, $"{key}.png");

            foreach (string url in candidates)
            {
                try
                {
                    using var resp = await s_coverHttp.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, ct).ConfigureAwait(false);
                    if (!resp.IsSuccessStatusCode) continue;
                    byte[] bytes = await resp.Content.ReadAsByteArrayAsync(ct).ConfigureAwait(false);
                    if (bytes.Length < 512 || bytes[0] == '<') continue;
                    await File.WriteAllBytesAsync(dest, bytes, ct).ConfigureAwait(false);
                    game.CoverLocalPath = dest;
                    return dest;
                }
                catch { }
            }
            return null;
        }
        finally
        {
            _coverSemaphore.Release();
        }
    }

    public static bool HasSaveData(SaturnGameRecord game)
    {
        try
        {
            string baseName = Path.GetFileNameWithoutExtension(game.FileName);
            string cleanTitle = game.GetCleanTitle();
            string prodId = game.ProductId;
            string sanProd = !string.IsNullOrWhiteSpace(prodId) ? SaturnPaths.SanitizeFileKey(prodId) : string.Empty;
            string sanTitle = !string.IsNullOrWhiteSpace(cleanTitle) ? SaturnPaths.SanitizeFileKey(cleanTitle) : string.Empty;

            foreach (string dir in new[] { SaturnPaths.SavesDirectory, SaturnPaths.StatesDirectory })
            {
                if (!Directory.Exists(dir)) continue;
                foreach (string file in Directory.EnumerateFiles(dir, "*", new EnumerationOptions
                {
                    RecurseSubdirectories = true,
                    IgnoreInaccessible = true,
                    AttributesToSkip = FileAttributes.System | FileAttributes.Hidden
                }))
                {
                    string fn = Path.GetFileNameWithoutExtension(file);
                    if (string.IsNullOrWhiteSpace(fn)) continue;
                    if ((!string.IsNullOrWhiteSpace(baseName) && fn.Contains(baseName, StringComparison.OrdinalIgnoreCase)) ||
                        (!string.IsNullOrWhiteSpace(sanProd) && fn.Contains(sanProd, StringComparison.OrdinalIgnoreCase)) ||
                        (!string.IsNullOrWhiteSpace(sanTitle) && fn.Contains(sanTitle, StringComparison.OrdinalIgnoreCase)))
                    {
                        return true;
                    }
                }
            }
        }
        catch { }
        return false;
    }

    public static string SanitizeLibretroThumbnailName(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return string.Empty;
        return s_libretroUnsafeChars.Replace(raw.Trim(), "_");
    }

    public static string EscapeLibretroThumbnailTitle(string? raw)
    {
        string sanitized = SanitizeLibretroThumbnailName(raw);
        return string.IsNullOrEmpty(sanitized) ? string.Empty : Uri.EscapeDataString(sanitized);
    }

    public static string? ResolveStvShortnameAlias(params string?[] texts)
    {
        foreach (string? raw in texts)
        {
            if (string.IsNullOrWhiteSpace(raw)) continue;
            string key = raw.Trim();
            if (s_stvShortnameAliases.TryGetValue(key, out string? alias)) return alias;
            string beforeParen = s_metaTagRegexSafeTrim(key);
            if (!string.IsNullOrWhiteSpace(beforeParen) && s_stvShortnameAliases.TryGetValue(beforeParen, out alias)) return alias;
        }
        return null;
    }

    private static string s_metaTagRegexSafeTrim(string raw)
    {
        int idx = raw.IndexOfAny(['(', '[']);
        return (idx >= 0 ? raw[..idx] : raw).Trim().TrimEnd('-', '_').Trim();
    }

    private static string NormalizePreEscapedLibretroTitle(string? escaped)
    {
        if (string.IsNullOrWhiteSpace(escaped)) return string.Empty;
        try
        {
            string decoded = Uri.UnescapeDataString(escaped);
            return EscapeLibretroThumbnailTitle(decoded);
        }
        catch
        {
            return escaped;
        }
    }

    public static List<string> BuildRegionalBoxArtCandidates(
        string cleanEscaped,
        string rawEscaped,
        string canonicalRegion,
        bool isStv = false,
        string? stvAliasEscaped = null)
    {
        string[] regionOrder = canonicalRegion switch
        {
            "JPN" => ["(Japan)", "(Japan, USA)", "(World)", "(USA)", "(Europe)"],
            "EUR" => ["(Europe)", "(USA, Europe)", "(World)", "(Germany)", "(France)", "(Spain)", "(USA)", "(Japan)"],
            "USA" => ["(USA)", "(USA, Europe)", "(World)", "(Europe)", "(Japan)"],
            "KOR" => ["(Korea)", "(Japan)", "(World)", "(USA)", "(Europe)"],
            "AUS" => ["(Australia)", "(Europe)", "(World)", "(USA)", "(Japan)"],
            _ => ["(USA)", "(Europe)", "(Japan)", "(World)"],
        };

        string cleanNorm = NormalizePreEscapedLibretroTitle(cleanEscaped);
        string rawNorm = NormalizePreEscapedLibretroTitle(rawEscaped);
        string aliasNorm = NormalizePreEscapedLibretroTitle(stvAliasEscaped);

        var list = new List<string>(24);
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        void AddUrl(string url)
        {
            if (seen.Add(url)) list.Add(url);
        }

        if (isStv)
        {
            string[] arcadeSystems = ["MAME", "FBNeo%20-%20Arcade%20Games"];
            string[] arcadeTypes = ["Named_Boxarts", "Named_Titles", "Named_Snaps"];
            string[] arcadeNames = new[] { aliasNorm, cleanNorm, rawNorm }
                .Where(n => !string.IsNullOrWhiteSpace(n))
                .Distinct(StringComparer.OrdinalIgnoreCase)
                .ToArray();

            foreach (string sys in arcadeSystems)
            {
                foreach (string kind in arcadeTypes)
                {
                    foreach (string name in arcadeNames)
                    {
                        AddUrl($"https://thumbnails.libretro.com/{sys}/{kind}/{name}.png");
                    }
                    if (!string.IsNullOrWhiteSpace(cleanNorm))
                    {
                        foreach (string reg in regionOrder.Take(3))
                        {
                            string regEsc = Uri.EscapeDataString(" " + reg);
                            AddUrl($"https://thumbnails.libretro.com/{sys}/{kind}/{cleanNorm}{regEsc}.png");
                        }
                    }
                }
            }
        }

        if (!string.IsNullOrWhiteSpace(rawNorm))
        {
            AddUrl($"https://thumbnails.libretro.com/Sega%20-%20Saturn/Named_Boxarts/{rawNorm}.png");
        }
        if (!string.IsNullOrWhiteSpace(aliasNorm))
        {
            foreach (string reg in regionOrder)
            {
                string regEsc = Uri.EscapeDataString(" " + reg);
                AddUrl($"https://thumbnails.libretro.com/Sega%20-%20Saturn/Named_Boxarts/{aliasNorm}{regEsc}.png");
            }
        }
        if (!string.IsNullOrWhiteSpace(cleanNorm))
        {
            foreach (string reg in regionOrder)
            {
                string regEsc = Uri.EscapeDataString(" " + reg);
                AddUrl($"https://thumbnails.libretro.com/Sega%20-%20Saturn/Named_Boxarts/{cleanNorm}{regEsc}.png");
            }
            string primaryRegEsc = Uri.EscapeDataString(" " + regionOrder[0]);
            AddUrl($"https://thumbnails.libretro.com/Sega%20-%20Saturn/Named_Snaps/{cleanNorm}{primaryRegEsc}.png");
            AddUrl($"https://thumbnails.libretro.com/Sega%20-%20Saturn/Named_Titles/{cleanNorm}{primaryRegEsc}.png");
        }
        return list;
    }

    public static string ResolveCanonicalRegion(string? region, string? fileNameOrTitle)
    {
        string fn = (fileNameOrTitle ?? string.Empty).ToUpperInvariant();
        if (fn.Contains("(JAPAN)") || fn.Contains("[JAPAN]") || fn.Contains("(JPN)") || fn.Contains("[JPN]") || fn.Contains("(JP)") || fn.Contains("[JP]")) return "JPN";
        if (fn.Contains("(EUROPE)") || fn.Contains("[EUROPE]") || fn.Contains("(EUR)") || fn.Contains("[EUR]") || fn.Contains("(EU)") || fn.Contains("[EU]")) return "EUR";
        if (fn.Contains("(USA)") || fn.Contains("[USA]") || fn.Contains("(US)") || fn.Contains("[US]")) return "USA";
        if (fn.Contains("(RUSSIA)") || fn.Contains("[RUSSIA]") || fn.Contains("(RUS)") || fn.Contains("[RUS]")) return "RUS";
        if (fn.Contains("(KOREA)") || fn.Contains("[KOREA]") || fn.Contains("(KOR)") || fn.Contains("[KOR]")) return "KOR";
        if (fn.Contains("(BRAZIL)") || fn.Contains("[BRAZIL]") || fn.Contains("(BRA)") || fn.Contains("[BRA]")) return "BRA";
        if (fn.Contains("(CHINA)") || fn.Contains("[CHINA]") || fn.Contains("(CHN)") || fn.Contains("[CHN]")) return "CHN";
        if (fn.Contains("(GERMANY)") || fn.Contains("[GERMANY]") || fn.Contains("(GER)") || fn.Contains("[GER]")) return "GER";
        if (fn.Contains("(FRANCE)") || fn.Contains("[FRANCE]") || fn.Contains("(FRA)") || fn.Contains("[FRA]")) return "FRA";
        if (fn.Contains("(ITALY)") || fn.Contains("[ITALY]") || fn.Contains("(ITA)") || fn.Contains("[ITA]")) return "ITA";
        if (fn.Contains("(SPAIN)") || fn.Contains("[SPAIN]") || fn.Contains("(SPA)") || fn.Contains("[SPA]")) return "SPA";
        if (fn.Contains("(AUSTRALIA)") || fn.Contains("[AUSTRALIA]") || fn.Contains("(AUS)") || fn.Contains("[AUS]")) return "AUS";
        if (fn.Contains("(TAIWAN)") || fn.Contains("[TAIWAN]") || fn.Contains("(TWN)") || fn.Contains("[TWN]")) return "TWN";
        if (fn.Contains("(WORLD)") || fn.Contains("[WORLD]") || fn.Contains("(WW)") || fn.Contains("[WW]") || fn.Contains("(WLD)") || fn.Contains("[WLD]")) return "WW";

        string r = (region ?? string.Empty).Trim().ToUpperInvariant();
        if (r.Contains("JAPAN") || r == "JP" || r == "JPN") return "JPN";
        if (r.Contains("EUROPE") || r == "EU" || r == "EUR" || r == "PAL") return "EUR";
        if (r.Contains("USA") || r.Contains("AMERICA") || r == "US" || r == "NA") return "USA";
        if (r.Contains("RUSSIA") || r == "RU" || r == "RUS") return "RUS";
        if (r.Contains("KOREA") || r == "KR" || r == "KOR") return "KOR";
        if (r.Contains("BRAZIL") || r == "BR" || r == "BRA") return "BRA";
        if (r.Contains("CHINA") || r == "CN" || r == "CHN") return "CHN";
        if (r.Contains("GERMAN") || r == "DE" || r == "GER") return "GER";
        if (r.Contains("FRANC") || r == "FR" || r == "FRA") return "FRA";
        if (r.Contains("ITAL") || r == "IT" || r == "ITA") return "ITA";
        if (r.Contains("SPAIN") || r == "ES" || r == "SPA") return "SPA";
        if (r.Contains("AUSTRAL") || r == "AU" || r == "AUS") return "AUS";
        if (r.Contains("TAIWAN") || r == "TW" || r == "TWN") return "TWN";
        if (r.Contains("WORLD") || r == "WW" || r == "WLD") return "WW";
        return "WW";
    }

    private static string BuildCoverCacheKey(SaturnGameRecord game, string canonicalRegion)
    {
        string baseKey = SaturnPaths.SanitizeFileKey(!string.IsNullOrWhiteSpace(game.ProductId) ? game.ProductId : game.GetCleanTitle());
        return $"{baseKey}_{canonicalRegion}";
    }

    private static string FindCachedCover(SaturnGameRecord game)
    {
        string regionCode = ResolveCanonicalRegion(game.Region, game.FileName);
        string key = BuildCoverCacheKey(game, regionCode);
        string p = Path.Combine(SaturnPaths.CoversDirectory, $"{key}.png");
        return File.Exists(p) ? p : string.Empty;
    }

    private void LoadCache()
    {
        if (!File.Exists(SaturnPaths.LibraryCachePath)) return;
        try
        {
            string json = File.ReadAllText(SaturnPaths.LibraryCachePath, Encoding.UTF8);
            var list = JsonSerializer.Deserialize(json, SaturnJsonContext.Default.ListSaturnGameRecord);
            if (list != null)
            {
                lock (_lock)
                {
                    _games.Clear();
                    _games.AddRange(list.Where(g =>
                    {
                        if (File.Exists(g.FilePath)) return true;
                        try
                        {
                            string? root = Path.GetPathRoot(g.FilePath);
                            return !string.IsNullOrWhiteSpace(root) && !Directory.Exists(root);
                        }
                        catch { return false; }
                    }));
                }
            }
        }
        catch { }
    }

    public void SaveCache()
    {
        try
        {
            SaturnPaths.EnsureDirectories();
            List<SaturnGameRecord> snap;
            lock (_lock) snap = _games.ToList();
            File.WriteAllText(SaturnPaths.LibraryCachePath, JsonSerializer.Serialize(snap, SaturnJsonContext.Default.ListSaturnGameRecord), Encoding.UTF8);
        }
        catch { }
    }
}
