// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using StormSaturn.Core.Configuration;
using StormSaturn.Core.Library;
using StormSaturn.Core.Native;

namespace StormSaturn.Core.Subsystems;

public static class SgwDirectPlayService
{
    public const long MaxStreamCacheBytes = 2L * 1024L * 1024L * 1024L; // 2 GB
    private const string CompleteMarkerName = ".storm_stream_complete";
    private static readonly string[] s_playablePriority = [".m3u", ".chd", ".cue", ".ccd", ".mds", ".iso", ".bin", ".img"];

    public static string StreamCacheRoot => Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
        "StormSaturn",
        "sgw_stream_cache");

    public static string GetGameStreamCacheDirectory(SaturnGameRecord game)
    {
        string seg = "0";
        if (!string.IsNullOrWhiteSpace(game.FilePath))
        {
            int lastSlash = game.FilePath.LastIndexOf('/');
            if (lastSlash >= 0 && lastSlash + 1 < game.FilePath.Length)
            {
                seg = game.FilePath[(lastSlash + 1)..];
            }
        }
        string dirName = $"{game.SgwPlatformId}_{game.SgwGameId}_{SgwStoreService.SanitizeFileName(seg)}";
        return Path.Combine(StreamCacheRoot, dirName);
    }

    public static string? FindCachedPlayableFile(SaturnGameRecord game)
    {
        if (!game.IsCloudSgw) return null;
        string dir = GetGameStreamCacheDirectory(game);
        string marker = Path.Combine(dir, CompleteMarkerName);
        if (!Directory.Exists(dir) || !File.Exists(marker)) return null;

        bool isStv = game.PlatformKind == SaturnPlatformKind.SegaStv;
        string? match = PickPlayableInDir(dir, isStv);
        if (!string.IsNullOrWhiteSpace(match) && File.Exists(match))
        {
            try
            {
                DateTime now = DateTime.UtcNow;
                File.SetLastWriteTimeUtc(marker, now);
                Directory.SetLastWriteTimeUtc(dir, now);
            }
            catch { }
            return match;
        }
        return null;
    }

    public static void EnforceLruQuota(string cacheRoot, long maxBytes = MaxStreamCacheBytes, string? protectedDir = null)
    {
        if (!Directory.Exists(cacheRoot)) return;
        try
        {
            var subDirs = new DirectoryInfo(cacheRoot).GetDirectories();
            if (subDirs.Length == 0) return;

            static long ComputeDirSize(DirectoryInfo dir)
            {
                try
                {
                    return dir.EnumerateFiles("*", new EnumerationOptions
                    {
                        RecurseSubdirectories = true,
                        IgnoreInaccessible = true
                    }).Sum(f => f.Length);
                }
                catch { return 0L; }
            }

            static DateTime LastTouchUtc(DirectoryInfo dir)
            {
                string marker = Path.Combine(dir.FullName, CompleteMarkerName);
                try
                {
                    return File.Exists(marker) ? File.GetLastWriteTimeUtc(marker) : dir.LastWriteTimeUtc;
                }
                catch { return dir.LastWriteTimeUtc; }
            }

            long total = subDirs.Sum(ComputeDirSize);
            if (total <= maxBytes) return;

            string? normProtected = string.IsNullOrWhiteSpace(protectedDir) ? null : Path.GetFullPath(protectedDir).TrimEnd('\\');
            foreach (var dir in subDirs.OrderBy(LastTouchUtc))
            {
                if (total <= maxBytes) break;
                string full = Path.GetFullPath(dir.FullName).TrimEnd('\\');
                if (normProtected != null && string.Equals(full, normProtected, StringComparison.OrdinalIgnoreCase))
                {
                    continue;
                }
                long sz = ComputeDirSize(dir);
                try
                {
                    dir.Delete(recursive: true);
                    total = Math.Max(0L, total - sz);
                }
                catch { }
            }
        }
        catch { }
    }

    public static List<SaturnGameRecord> BuildCloudRecords(
        IReadOnlyList<SaturnGameRecord> localGames,
        IReadOnlyList<SgwSaturnItem> catalog,
        SgwStoreService storeService,
        SaturnSettings settings)
    {
        var result = new List<SaturnGameRecord>();
        if (catalog.Count == 0) return result;

        var matched = storeService.MatchLibraryToCatalog(localGames, catalog);
        var favSet = new HashSet<string>(settings.FavoriteGames, StringComparer.OrdinalIgnoreCase);
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

        foreach (var item in catalog)
        {
            if (item.GameId <= 0) continue;
            if (!item.FileExists && string.IsNullOrWhiteSpace(item.DownloadUrl)) continue;
            if (matched.InstalledByGameId.ContainsKey(item.GameId) || matched.UpdatesByGameId.ContainsKey(item.GameId))
            {
                continue;
            }
            string dedupKey = $"{item.PlatformId}|{item.GameId}|{item.IsRussianTranslation}";
            if (!seen.Add(dedupKey)) continue;

            bool isStv = item.PlatformId == SgwStoreService.StvPlatformId;
            string platSlug = isStv ? "stv" : "saturn";
            int relId = Math.Max(0, item.TranslationReleaseId);
            string virtualPath = $"sgw://game/{platSlug}/{item.GameId}/{relId}";
            string regionCode = item.Regions.FirstOrDefault()?.Trim().ToUpperInvariant() switch
            {
                { Length: > 0 } r => SaturnLibraryService.ResolveCanonicalRegion(r, item.OriginalTitle),
                _ => SaturnLibraryService.ResolveCanonicalRegion(null, item.OriginalTitle),
            };

            string fileName = BuildVirtualFileName(item, regionCode, isStv);
            string? cachedCover = FindCachedCatalogCoverPath(item, regionCode);

            var candidates = SgwStoreService.BuildMirrorCandidates(item, null).Distinct(StringComparer.OrdinalIgnoreCase).ToList();

            result.Add(new SaturnGameRecord
            {
                FilePath = virtualPath,
                FileName = fileName,
                Title = item.Title,
                ProductId = !string.IsNullOrWhiteSpace(item.SerialId) ? item.SerialId : item.CodeName,
                Version = item.CleanVersion,
                Region = regionCode,
                Maker = isStv ? "Sega ST-V" : "Sega",
                Format = isStv ? "STV" : "SGW",
                DiscNumber = 1,
                DiscTotal = 1,
                RaHash = string.Empty,
                RaGameId = item.HasRetroAchievements ? item.GameId : 0,
                PlatformKind = isStv ? SaturnPlatformKind.SegaStv : SaturnPlatformKind.SegaSaturn,
                FileSizeBytes = (ulong)Math.Max(0L, item.FileSizeBytes),
                CoverLocalPath = cachedCover,
                IsFavorite = favSet.Contains(virtualPath),
                IsRussianTranslation = item.IsRussianTranslation,
                IsCloudSgw = true,
                SgwGameId = item.GameId,
                SgwPlatformId = item.PlatformId,
                SgwDownloadUrl = candidates.FirstOrDefault() ?? item.DownloadUrl,
                SgwFallbackUrls = candidates,
                SgwCoverUrl = item.CoverUrl,
                SgwVersion = item.CleanVersion,
                SgwIsStormTeam = item.IsStormTeam,
                SgwTranslator = item.TranslationAuthor,
            });
        }
        return result;
    }

    public static async Task<string> StreamToCacheAsync(
        SaturnGameRecord game,
        SgwStoreService storeService,
        IProgress<SgwDownloadProgress>? progress,
        CancellationToken ct)
    {
        string? existing = FindCachedPlayableFile(game);
        if (!string.IsNullOrWhiteSpace(existing))
        {
            return existing;
        }

        Directory.CreateDirectory(StreamCacheRoot);
        string gameDir = GetGameStreamCacheDirectory(game);
        EnforceLruQuota(StreamCacheRoot, MaxStreamCacheBytes);

        if (Directory.Exists(gameDir))
        {
            try { Directory.Delete(gameDir, recursive: true); } catch { }
        }
        Directory.CreateDirectory(gameDir);

        string partPath = Path.Combine(gameDir, "stream.part");
        try
        {
            string? prefFmt = game.SgwGameId > 0
                ? await storeService.FetchPreferredVariantFormatAsync(SgwStoreService.PrimaryHost, game.SgwGameId, ct).ConfigureAwait(false)
                : null;

            var urls = new List<string>();
            if (!string.IsNullOrWhiteSpace(prefFmt) && game.SgwGameId > 0)
            {
                urls.Add($"{SgwStoreService.PrimaryHost}/api/games/{game.SgwGameId}/download?format={Uri.EscapeDataString(prefFmt.ToLowerInvariant())}");
                urls.Add($"{SgwStoreService.FallbackHost}/api/games/{game.SgwGameId}/download?format={Uri.EscapeDataString(prefFmt.ToLowerInvariant())}");
            }
            urls.AddRange(game.SgwFallbackUrls);
            if (!string.IsNullOrWhiteSpace(game.SgwDownloadUrl)) urls.Add(game.SgwDownloadUrl);

            string? headerFileName = null;
            bool downloaded = false;
            string? lastErr = null;
            int urlIdx = 0;

            foreach (string url in urls.Where(u => !string.IsNullOrWhiteSpace(u)).Distinct(StringComparer.OrdinalIgnoreCase))
            {
                ct.ThrowIfCancellationRequested();
                if (urlIdx > 0 && File.Exists(partPath))
                {
                    try { File.Delete(partPath); } catch { }
                }
                urlIdx++;
                try
                {
                    headerFileName = await storeService.StreamDownloadWithResumeAsync(
                        url,
                        partPath,
                        (long)game.FileSizeBytes,
                        progress,
                        ct).ConfigureAwait(false);
                    downloaded = true;
                    break;
                }
                catch (OperationCanceledException)
                {
                    throw;
                }
                catch (Exception ex)
                {
                    lastErr = ex.Message;
                }
            }

            if (!downloaded || !File.Exists(partPath) || new FileInfo(partPath).Length < 512)
            {
                throw new InvalidOperationException(lastErr ?? "Stream download failed");
            }
            if (SgwStoreService.LooksLikeHtmlResponse(partPath))
            {
                throw new InvalidOperationException("Server returned HTML instead of disc image");
            }

            bool isStv = game.PlatformKind == SaturnPlatformKind.SegaStv;
            string? playable = null;
            if (SgwStoreService.IsZipArchiveMagic(partPath) && !isStv)
            {
                progress?.Report(new SgwDownloadProgress(1, 1, 0, "Extracting ZIP..."));
                playable = SgwStoreService.ExtractZipSafe(partPath, gameDir);
                try { File.Delete(partPath); } catch { }
            }
            else if (SgwStoreService.IsSevenZipMagic(partPath))
            {
                progress?.Report(new SgwDownloadProgress(1, 1, 0, "Extracting 7z..."));
                playable = SgwStoreService.Extract7zSafe(partPath, gameDir);
                try { File.Delete(partPath); } catch { }
            }
            else
            {
                string rawName = SgwStoreService.SanitizeFileName(
                    !string.IsNullOrWhiteSpace(headerFileName)
                        ? headerFileName
                        : game.FileName);
                if (isStv && SgwStoreService.IsZipArchiveMagic(partPath) && !rawName.EndsWith(".zip", StringComparison.OrdinalIgnoreCase))
                {
                    rawName = Path.GetFileNameWithoutExtension(rawName) + ".zip";
                }
                playable = Path.Combine(gameDir, rawName);
                File.Move(partPath, playable, overwrite: true);
            }

            if (string.IsNullOrWhiteSpace(playable) || !File.Exists(playable))
            {
                throw new InvalidOperationException("No playable Saturn disc image found in stream");
            }

            File.WriteAllText(Path.Combine(gameDir, CompleteMarkerName), DateTime.UtcNow.ToString("O"));
            EnforceLruQuota(StreamCacheRoot, MaxStreamCacheBytes, protectedDir: gameDir);
            return playable;
        }
        catch
        {
            try { if (Directory.Exists(gameDir)) Directory.Delete(gameDir, recursive: true); } catch { }
            throw;
        }
    }

    private static string? PickPlayableInDir(string dir, bool isStv)
    {
        try
        {
            var files = Directory.EnumerateFiles(dir, "*.*", new EnumerationOptions
            {
                RecurseSubdirectories = true,
                IgnoreInaccessible = true,
                AttributesToSkip = FileAttributes.System | FileAttributes.Hidden
            }).Where(f => !string.Equals(Path.GetFileName(f), CompleteMarkerName, StringComparison.OrdinalIgnoreCase)).ToList();

            if (isStv)
            {
                string? zip = files.FirstOrDefault(f => string.Equals(Path.GetExtension(f), ".zip", StringComparison.OrdinalIgnoreCase));
                if (!string.IsNullOrWhiteSpace(zip)) return zip;
            }
            foreach (string ext in s_playablePriority)
            {
                string? match = files.FirstOrDefault(f => string.Equals(Path.GetExtension(f), ext, StringComparison.OrdinalIgnoreCase));
                if (!string.IsNullOrWhiteSpace(match)) return match;
            }
        }
        catch { }
        return null;
    }

    private static string BuildVirtualFileName(SgwSaturnItem item, string regionCode, bool isStv)
    {
        string cleanTitle = SgwStoreService.SanitizeFileName(item.Title);
        string reg = !string.IsNullOrWhiteSpace(regionCode) ? $" ({regionCode})" : string.Empty;
        string plat = isStv ? " [ST-V]" : string.Empty;
        string rus = item.IsStormTeam && item.IsRussianTranslation
            ? " [MOD - M. RUS]"
            : (item.IsRussianTranslation ? " [RUS]" : string.Empty);
        string ver = !string.IsNullOrWhiteSpace(item.CleanVersion) ? $" ({item.CleanVersion})" : string.Empty;
        string ext = isStv ? ".zip" : ".chd";
        return $"{cleanTitle}{reg}{plat}{rus}{ver}{ext}";
    }

    private static string? FindCachedCatalogCoverPath(SgwSaturnItem item, string regionTag)
    {
        string path = Path.Combine(SgwStoreService.CatalogCoversDirectory, $"sgw_sat_{item.GameId}_{regionTag}.img");
        return File.Exists(path) && new FileInfo(path).Length > 256 ? path : null;
    }
}
