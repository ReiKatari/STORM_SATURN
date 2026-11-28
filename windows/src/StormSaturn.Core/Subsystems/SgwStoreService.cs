// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Diagnostics;
using System.Globalization;
using System.IO.Compression;
using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;
using System.Text.RegularExpressions;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Library;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Paths;

namespace StormSaturn.Core.Subsystems;

public enum SgwUpdateKind
{
    VersionUpdate = 0,
    TranslationAvailable = 1,
}

public sealed class SgwSaturnItem
{
    public int GameId { get; set; }
    public int PlatformId { get; set; } = SgwStoreService.SaturnPlatformId;
    public string Title { get; set; } = string.Empty;
    public string OriginalTitle { get; set; } = string.Empty;
    public string Version { get; set; } = "1.0";
    public string InternalBuild { get; set; } = string.Empty;
    public long FileSizeBytes { get; set; }
    public string SizeText { get; set; } = string.Empty;
    public bool FileExists { get; set; } = true;
    public List<string> TextLangs { get; set; } = [];
    public List<string> Regions { get; set; } = [];
    public string CoverUrl { get; set; } = string.Empty;
    public string Description { get; set; } = string.Empty;
    public string Changelog { get; set; } = string.Empty;
    public string Fixes { get; set; } = string.Empty;
    public bool HasRetroAchievements { get; set; }
    public int Downloads { get; set; }
    public double AverageRating { get; set; }
    public bool IsTranslationRelease { get; set; }
    public int TranslationReleaseId { get; set; }
    public string TranslationAuthor { get; set; } = string.Empty;
    public string TranslationFileName { get; set; } = string.Empty;
    public string DownloadUrl { get; set; } = string.Empty;
    public string BaseHost { get; set; } = SgwStoreService.PrimaryHost;
    public bool IsRussianTranslation { get; set; }
    public string CreatedAt { get; set; } = string.Empty;

    [JsonIgnore]
    public string CleanVersion => SgwStoreService.CleanVersionString(Version);

    [JsonIgnore]
    public string DisplaySize => LocalizationService.FormatFileSize(FileSizeBytes, SizeText);
}

public sealed record SgwSaturnUpdateInfo(
    SaturnGameRecord LocalGame,
    SgwSaturnItem RemoteGame,
    SgwUpdateKind Kind,
    string LocalVersion,
    string RemoteVersion,
    string Summary
);

public sealed class SgwSaturnInstalledMeta
{
    public string FilePath { get; set; } = string.Empty;
    public int GameId { get; set; }
    public int ReleaseId { get; set; }
    public string Version { get; set; } = string.Empty;
    public string InternalBuild { get; set; } = string.Empty;
    public bool IsTranslation { get; set; }
    public DateTime InstalledAtUtc { get; set; } = DateTime.UtcNow;
}

public sealed record SgwDownloadProgress(
    long DownloadedBytes,
    long TotalBytes,
    double SpeedMbPerSec,
    string StatusText
);

public sealed record SgwDownloadResult(
    bool Success,
    SaturnGameRecord? NewRecord,
    string FinalFilePath,
    string? ErrorMessage = null
);

public sealed class SgwSaturnCatalogCache
{
    public DateTime FetchedAtUtc { get; set; }
    public string BaseHost { get; set; } = SgwStoreService.PrimaryHost;
    public List<SgwSaturnItem> Games { get; set; } = [];
}

[JsonSourceGenerationOptions(WriteIndented = true)]
[JsonSerializable(typeof(SgwSaturnCatalogCache))]
[JsonSerializable(typeof(SgwSaturnItem))]
[JsonSerializable(typeof(List<SgwSaturnItem>))]
[JsonSerializable(typeof(SgwSaturnInstalledMeta))]
[JsonSerializable(typeof(Dictionary<string, SgwSaturnInstalledMeta>))]
internal partial class SgwSaturnJsonContext : JsonSerializerContext
{
}

/// <summary>
/// Connects to https://stormgamesworld.ru (fallback https://storm-games.world) for Sega Saturn (platformId = 246):
/// fetches games and STORM TEAM translations, checks updates against local library,
/// supports HTTP Range resume downloads and automatic archive extraction (.zip / .7z).
/// </summary>
public sealed class SgwStoreService
{
    public const string PrimaryHost = "https://stormgamesworld.ru";
    public const string FallbackHost = "https://storm-games.world";
    public const int SaturnPlatformId = 246;

    private static readonly TimeSpan s_cacheTtl = TimeSpan.FromMinutes(15);
    private static readonly Regex s_bracketTagRegex = new(@"\s*[\(\[][^\)\]]*[\)\]]", RegexOptions.Compiled);
    private static readonly Regex s_versionTagRegex = new(@"(?:^|[\s._\-\(\[])v?(\d+(?:\.\d+){1,3})(?:$|[\s._\-\)\]])", RegexOptions.IgnoreCase | RegexOptions.Compiled);
    private static readonly Regex s_nonAlnumRegex = new(@"[^a-z0-9\u0400-\u04ff]+", RegexOptions.Compiled);

    private readonly HttpClient _http;
    private readonly SemaphoreSlim _fetchLock = new(1, 1);
    private readonly object _metaLock = new();
    private Dictionary<string, SgwSaturnInstalledMeta>? _installedCache;

    public static string CatalogCachePath => Path.Combine(SaturnPaths.CacheDirectory, "sgw_saturn_catalog.json");
    public static string InstalledMetaPath => Path.Combine(SaturnPaths.CacheDirectory, "sgw_saturn_installed.json");
    public static string CatalogCoversDirectory => Path.Combine(SaturnPaths.CacheDirectory, "sgw_covers");

    public SgwStoreService()
    {
        _http = new HttpClient { Timeout = TimeSpan.FromSeconds(45) };
        _http.DefaultRequestHeaders.UserAgent.ParseAdd("STORM_SATURN/1.0.0 (Windows; Desktop)");
    }

    public async Task<IReadOnlyList<SgwSaturnItem>> GetCatalogAsync(bool forceRefresh = false, CancellationToken ct = default)
    {
        await _fetchLock.WaitAsync(ct).ConfigureAwait(false);
        try
        {
            if (!forceRefresh)
            {
                var cached = TryReadCatalogCache(allowExpired: false);
                if (cached != null && cached.Count > 0) return cached;
            }

            foreach (string host in new[] { PrimaryHost, FallbackHost })
            {
                try
                {
                    var live = await FetchFromHostAsync(host, ct).ConfigureAwait(false);
                    if (live.Count > 0)
                    {
                        SaveCatalogCache(host, live);
                        return live;
                    }
                }
                catch (OperationCanceledException)
                {
                    throw;
                }
                catch
                {
                }
            }

            return TryReadCatalogCache(allowExpired: true) ?? [];
        }
        finally
        {
            _fetchLock.Release();
        }
    }

    private async Task<List<SgwSaturnItem>> FetchFromHostAsync(string host, CancellationToken ct)
    {
        var gamesTask = FetchSaturnGamesAsync(host, ct);
        var transTask = FetchSaturnTranslationsAsync(host, ct);
        await Task.WhenAll(gamesTask, transTask).ConfigureAwait(false);

        var merged = new Dictionary<int, SgwSaturnItem>();
        foreach (var g in await gamesTask.ConfigureAwait(false))
        {
            if (g.GameId > 0) merged[g.GameId] = g;
        }

        foreach (var tr in await transTask.ConfigureAwait(false))
        {
            if (tr.GameId <= 0) continue;
            if (merged.TryGetValue(tr.GameId, out var existing))
            {
                if (string.IsNullOrWhiteSpace(tr.Description)) tr.Description = existing.Description;
                if (string.IsNullOrWhiteSpace(tr.CoverUrl)) tr.CoverUrl = existing.CoverUrl;
                if (tr.AverageRating <= 0) tr.AverageRating = existing.AverageRating;
                if (tr.Downloads <= 0) tr.Downloads = existing.Downloads;
                tr.HasRetroAchievements = tr.HasRetroAchievements || existing.HasRetroAchievements;
                if (tr.TextLangs.Count == 0 && existing.TextLangs.Count > 0) tr.TextLangs = existing.TextLangs;
                if (tr.Regions.Count == 0 && existing.Regions.Count > 0) tr.Regions = existing.Regions;
            }
            merged[tr.GameId] = tr;
        }

        return merged.Values
            .OrderByDescending(g => g.IsTranslationRelease)
            .ThenByDescending(g => g.Downloads)
            .ThenBy(g => g.Title, StringComparer.OrdinalIgnoreCase)
            .ToList();
    }

    private async Task<List<SgwSaturnItem>> FetchSaturnGamesAsync(string host, CancellationToken ct)
    {
        var list = new List<SgwSaturnItem>();
        string[] endpoints =
        [
            $"{host}/api/games?platformId={SaturnPlatformId}",
            $"{host}/api/games/index?platformId={SaturnPlatformId}"
        ];

        foreach (string endpoint in endpoints)
        {
            try
            {
                using var resp = await _http.GetAsync(endpoint, ct).ConfigureAwait(false);
                if (!resp.IsSuccessStatusCode) continue;

                await using var stream = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false);
                using var doc = await JsonDocument.ParseAsync(stream, cancellationToken: ct).ConfigureAwait(false);
                JsonElement arr = UnwrapArray(doc.RootElement, "data", "games");
                if (arr.ValueKind != JsonValueKind.Array) continue;

                foreach (var item in arr.EnumerateArray())
                {
                    int platId = GetInt(item, "platformId");
                    if (platId > 0 && platId != SaturnPlatformId) continue;

                    int id = GetInt(item, "id");
                    if (id <= 0) continue;

                    string rawTitle = GetString(item, "title");
                    string displayTitle = FirstNonEmpty(GetString(item, "correctTitle"), GetString(item, "finalTitle"), rawTitle);
                    if (string.IsNullOrWhiteSpace(displayTitle)) continue;

                    var langs = GetStringList(item, "textLangs");
                    var regions = GetStringList(item, "regions");
                    string ver = CleanVersionString(GetString(item, "version"));

                    list.Add(new SgwSaturnItem
                    {
                        GameId = id,
                        PlatformId = SaturnPlatformId,
                        Title = displayTitle,
                        OriginalTitle = rawTitle,
                        Version = string.IsNullOrWhiteSpace(ver) ? "1.0" : ver,
                        FileSizeBytes = GetLong(item, "fileSizeBytes"),
                        SizeText = GetString(item, "size"),
                        FileExists = GetBool(item, "fileExists", true),
                        TextLangs = langs,
                        Regions = regions,
                        CoverUrl = ResolveHostUrl(host, GetString(item, "cover")),
                        Description = GetString(item, "description"),
                        HasRetroAchievements = HasRaFlag(item),
                        Downloads = GetInt(item, "downloads"),
                        AverageRating = GetDouble(item, "averageRating"),
                        IsTranslationRelease = false,
                        DownloadUrl = $"{host}/api/games/{id}/download",
                        BaseHost = host,
                        IsRussianTranslation = IsRussianMeta(displayTitle, rawTitle, langs, regions)
                    });
                }

                if (list.Count > 0) break;
            }
            catch (OperationCanceledException)
            {
                throw;
            }
            catch
            {
            }
        }
        return list;
    }

    private async Task<List<SgwSaturnItem>> FetchSaturnTranslationsAsync(string host, CancellationToken ct)
    {
        var list = new List<SgwSaturnItem>();
        try
        {
            string url = $"{host}/api/translations?mode=games&platformId={SaturnPlatformId}&onlyTranslated=true";
            using var resp = await _http.GetAsync(url, ct).ConfigureAwait(false);
            if (!resp.IsSuccessStatusCode) return list;

            await using var stream = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false);
            using var doc = await JsonDocument.ParseAsync(stream, cancellationToken: ct).ConfigureAwait(false);
            JsonElement arr = UnwrapArray(doc.RootElement, "translatedGames", "games", "data");
            if (arr.ValueKind != JsonValueKind.Array) return list;

            foreach (var item in arr.EnumerateArray())
            {
                int gameId = GetInt(item, "id");
                if (gameId <= 0) continue;

                JsonElement chosenRel = default;
                bool hasRel = false;
                if (item.TryGetProperty("translationReleases", out var relArr) && relArr.ValueKind == JsonValueKind.Array)
                {
                    foreach (var rel in relArr.EnumerateArray())
                    {
                        if (!hasRel || GetBool(rel, "isCurrent", false))
                        {
                            chosenRel = rel;
                            hasRel = true;
                            if (GetBool(rel, "isCurrent", false)) break;
                        }
                    }
                }

                if (!hasRel)
                {
                    chosenRel = await FetchLatestTranslationReleaseAsync(host, gameId, ct).ConfigureAwait(false);
                    hasRel = chosenRel.ValueKind == JsonValueKind.Object;
                }

                if (!hasRel) continue;
                int releaseId = GetInt(chosenRel, "id");
                string fUrl = ResolveHostUrl(host, GetString(chosenRel, "fileUrl"));
                if (string.IsNullOrWhiteSpace(fUrl) && releaseId > 0)
                {
                    fUrl = $"{host}/dl/{releaseId}";
                }
                if (string.IsNullOrWhiteSpace(fUrl)) continue;

                string rawTitle = GetString(item, "title");
                string displayTitle = FirstNonEmpty(GetString(item, "correctTitle"), GetString(item, "finalTitle"), rawTitle, GetString(chosenRel, "title"));
                string relVer = CleanVersionString(GetString(chosenRel, "version"));
                long fileSize = GetLong(chosenRel, "fileSize");

                var sgw = new SgwSaturnItem
                {
                    GameId = gameId,
                    PlatformId = SaturnPlatformId,
                    Title = displayTitle,
                    OriginalTitle = rawTitle,
                    Version = string.IsNullOrWhiteSpace(relVer) ? "1.0" : relVer,
                    InternalBuild = GetString(chosenRel, "internalBuild"),
                    FileSizeBytes = fileSize,
                    SizeText = fileSize > 0 ? FormatSize(fileSize, string.Empty) : string.Empty,
                    FileExists = true,
                    TextLangs = GetStringList(item, "textLangs"),
                    Regions = GetStringList(item, "regions"),
                    CoverUrl = ResolveHostUrl(host, GetString(item, "cover")),
                    Description = FirstNonEmpty(GetString(chosenRel, "changelog"), GetString(chosenRel, "fixes")),
                    Changelog = GetString(chosenRel, "changelog"),
                    Fixes = GetString(chosenRel, "fixes"),
                    HasRetroAchievements = HasRaFlag(item),
                    Downloads = GetInt(chosenRel, "downloads"),
                    IsTranslationRelease = true,
                    TranslationReleaseId = releaseId,
                    TranslationAuthor = FirstNonEmpty(GetString(chosenRel, "author"), "STORM TEAM"),
                    TranslationFileName = GetString(chosenRel, "fileName"),
                    DownloadUrl = releaseId > 0 ? $"{host}/dl/{releaseId}" : fUrl,
                    BaseHost = host,
                    IsRussianTranslation = true,
                    CreatedAt = GetString(chosenRel, "createdAt")
                };
                if (!sgw.TextLangs.Any(l => l.Contains("ru", StringComparison.OrdinalIgnoreCase)))
                {
                    sgw.TextLangs.Add("ru");
                }
                list.Add(sgw);
            }
        }
        catch (OperationCanceledException)
        {
            throw;
        }
        catch
        {
        }
        return list;
    }

    private async Task<JsonElement> FetchLatestTranslationReleaseAsync(string host, int gameId, CancellationToken ct)
    {
        try
        {
            using var resp = await _http.GetAsync($"{host}/api/translations/releases?gameId={gameId}", ct).ConfigureAwait(false);
            if (!resp.IsSuccessStatusCode) return default;

            await using var stream = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false);
            using var doc = await JsonDocument.ParseAsync(stream, cancellationToken: ct).ConfigureAwait(false);
            JsonElement arr = UnwrapArray(doc.RootElement, "releases", "data");
            if (arr.ValueKind != JsonValueKind.Array) return default;

            JsonElement best = default;
            foreach (var rel in arr.EnumerateArray())
            {
                if (best.ValueKind != JsonValueKind.Object || GetBool(rel, "isCurrent", false))
                {
                    best = rel.Clone();
                    if (GetBool(rel, "isCurrent", false)) break;
                }
            }
            return best;
        }
        catch
        {
            return default;
        }
    }

    public IReadOnlyDictionary<string, SgwSaturnUpdateInfo> FindUpdatesForLibrary(
        IReadOnlyList<SaturnGameRecord> library,
        IReadOnlyList<SgwSaturnItem> catalog)
    {
        var result = new Dictionary<string, SgwSaturnUpdateInfo>(StringComparer.OrdinalIgnoreCase);
        if (library.Count == 0 || catalog.Count == 0) return result;

        var metaMap = LoadInstalledMetaMap();
        foreach (var game in library)
        {
            if (string.IsNullOrWhiteSpace(game.FilePath)) continue;
            metaMap.TryGetValue(game.FilePath, out var meta);

            var match = FindBestCatalogMatch(game, meta, catalog);
            if (match == null || !match.FileExists || string.IsNullOrWhiteSpace(match.DownloadUrl)) continue;

            if (meta != null)
            {
                bool sameRel = !match.IsTranslationRelease || match.TranslationReleaseId <= 0 || meta.ReleaseId == match.TranslationReleaseId;
                bool sameVer = string.Equals(CleanVersionString(meta.Version), match.CleanVersion, StringComparison.OrdinalIgnoreCase);
                bool sameBuild = string.IsNullOrWhiteSpace(match.InternalBuild) || string.Equals(meta.InternalBuild, match.InternalBuild, StringComparison.OrdinalIgnoreCase);
                if (sameRel && sameVer && sameBuild) continue;
            }

            if (!game.IsRussianTranslation && match.IsRussianTranslation)
            {
                string localVer = ExtractLocalVersion(game, meta);
                string remoteVer = match.CleanVersion;
                result[game.FilePath] = new SgwSaturnUpdateInfo(
                    game,
                    match,
                    SgwUpdateKind.TranslationAvailable,
                    string.IsNullOrWhiteSpace(localVer) ? "ENG" : localVer,
                    string.IsNullOrWhiteSpace(remoteVer) ? "RUS" : remoteVer,
                    $"{match.TranslationAuthor} ({remoteVer})"
                );
                continue;
            }

            string curVerStr = ExtractLocalVersion(game, meta);
            string remVerStr = match.CleanVersion;
            bool newer = false;
            if (TryCompareVersions(remVerStr, curVerStr, out int cmp))
            {
                if (cmp > 0) newer = true;
                else if (cmp == 0 && meta != null &&
                         ((match.TranslationReleaseId > 0 && meta.ReleaseId > 0 && match.TranslationReleaseId > meta.ReleaseId) ||
                          (!string.IsNullOrWhiteSpace(match.InternalBuild) && !string.Equals(meta.InternalBuild, match.InternalBuild, StringComparison.OrdinalIgnoreCase))))
                {
                    newer = true;
                }
            }
            else if (meta != null && match.TranslationReleaseId > 0 && meta.ReleaseId > 0 && match.TranslationReleaseId > meta.ReleaseId)
            {
                newer = true;
            }

            if (newer)
            {
                result[game.FilePath] = new SgwSaturnUpdateInfo(
                    game,
                    match,
                    SgwUpdateKind.VersionUpdate,
                    string.IsNullOrWhiteSpace(curVerStr) ? "1.0" : curVerStr,
                    remVerStr,
                    !string.IsNullOrWhiteSpace(match.Changelog) ? match.Changelog : $"{curVerStr} -> {remVerStr}"
                );
            }
        }
        return result;
    }

    public bool IsCatalogGameInstalled(SgwSaturnItem item, IReadOnlyList<SaturnGameRecord> library)
    {
        var metaMap = LoadInstalledMetaMap();
        foreach (var g in library)
        {
            if (metaMap.TryGetValue(g.FilePath, out var meta) && meta.GameId == item.GameId && item.GameId > 0)
            {
                return true;
            }
        }
        return library.Any(g => TitlesMatch(g, item));
    }

    public async Task<SgwDownloadResult> DownloadOrUpdateGameAsync(
        SgwSaturnItem item,
        SaturnSettings settings,
        SaturnLibraryService library,
        SaturnGameRecord? replacingGame = null,
        IProgress<SgwDownloadProgress>? progress = null,
        CancellationToken ct = default)
    {
        if (string.IsNullOrWhiteSpace(item.DownloadUrl))
        {
            return new SgwDownloadResult(false, null, string.Empty, "Missing download URL");
        }

        string downloadsDir = Path.Combine(SaturnPaths.CacheDirectory, "downloads");
        Directory.CreateDirectory(downloadsDir);
        string partialPath = Path.Combine(downloadsDir, $"sgw_saturn_{item.GameId}_{Math.Max(0, item.TranslationReleaseId)}.part");

        try
        {
            string? headerFileName = null;
            bool downloaded = false;
            string? lastErr = null;

            foreach (string url in BuildMirrorCandidates(item))
            {
                ct.ThrowIfCancellationRequested();
                try
                {
                    headerFileName = await StreamDownloadWithResumeAsync(url, partialPath, item.FileSizeBytes, progress, ct).ConfigureAwait(false);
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

            if (!downloaded || !File.Exists(partialPath) || new FileInfo(partialPath).Length == 0)
            {
                return new SgwDownloadResult(false, null, string.Empty, lastErr ?? "Download failed");
            }

            if (LooksLikeHtmlResponse(partialPath))
            {
                try { File.Delete(partialPath); } catch { }
                return new SgwDownloadResult(false, null, string.Empty, "Server returned HTML instead of disc image");
            }

            string targetRoot = ResolveTargetDirectory(settings, replacingGame);
            Directory.CreateDirectory(targetRoot);

            string folderName = SanitizeFileName(item.Title);
            string gameDir = replacingGame != null && !string.IsNullOrWhiteSpace(Path.GetDirectoryName(replacingGame.FilePath))
                ? Path.GetDirectoryName(replacingGame.FilePath)!
                : Path.Combine(targetRoot, folderName);
            Directory.CreateDirectory(gameDir);

            string? finalDiscPath = null;
            if (IsZipArchiveMagic(partialPath))
            {
                progress?.Report(new SgwDownloadProgress(1, 1, 0, "Extracting ZIP archive..."));
                finalDiscPath = ExtractZipSafe(partialPath, gameDir);
            }
            else if (IsSevenZipMagic(partialPath))
            {
                progress?.Report(new SgwDownloadProgress(1, 1, 0, "Extracting 7z archive..."));
                finalDiscPath = Extract7zSafe(partialPath, gameDir);
            }
            else
            {
                string rawName = SanitizeFileName(FirstNonEmpty(headerFileName, item.TranslationFileName, folderName + ".chd"));
                finalDiscPath = Path.Combine(gameDir, rawName);
                File.Move(partialPath, finalDiscPath, overwrite: true);
            }

            if (File.Exists(partialPath))
            {
                try { File.Delete(partialPath); } catch { }
            }

            if (string.IsNullOrWhiteSpace(finalDiscPath) || !File.Exists(finalDiscPath))
            {
                return new SgwDownloadResult(false, null, string.Empty, "No valid Saturn disc image (.chd/.cue/.iso/.m3u) found in download");
            }

            var rec = library.ImportSingleFile(finalDiscPath);
            if (rec == null)
            {
                return new SgwDownloadResult(false, null, finalDiscPath, "Failed to inspect downloaded Saturn disc");
            }

            if (item.IsRussianTranslation) rec.IsRussianTranslation = true;
            RecordInstalledMeta(finalDiscPath, item);
            SaturnConfigService.Save(settings);

            return new SgwDownloadResult(true, rec, finalDiscPath);
        }
        catch (OperationCanceledException)
        {
            throw;
        }
        catch (Exception ex)
        {
            return new SgwDownloadResult(false, null, string.Empty, ex.Message);
        }
    }

    public async Task<string?> EnsureCatalogCoverCachedAsync(SgwSaturnItem item, CancellationToken ct = default)
    {
        if (item.GameId <= 0 || string.IsNullOrWhiteSpace(item.CoverUrl)) return null;
        Directory.CreateDirectory(CatalogCoversDirectory);
        string localPath = Path.Combine(CatalogCoversDirectory, $"sgw_sat_{item.GameId}.img");
        if (File.Exists(localPath) && new FileInfo(localPath).Length > 256) return localPath;

        string tmpPath = localPath + ".tmp";
        try
        {
            using var resp = await _http.GetAsync(item.CoverUrl, HttpCompletionOption.ResponseHeadersRead, ct).ConfigureAwait(false);
            if (!resp.IsSuccessStatusCode) return null;
            byte[] bytes = await resp.Content.ReadAsByteArrayAsync(ct).ConfigureAwait(false);
            if (bytes.Length < 128 || bytes[0] == '<') return null;
            await File.WriteAllBytesAsync(tmpPath, bytes, ct).ConfigureAwait(false);
            File.Move(tmpPath, localPath, overwrite: true);
            return localPath;
        }
        catch
        {
            try { if (File.Exists(tmpPath)) File.Delete(tmpPath); } catch { }
            return null;
        }
    }

    private async Task<string?> StreamDownloadWithResumeAsync(
        string url,
        string destinationPath,
        long expectedSize,
        IProgress<SgwDownloadProgress>? progress,
        CancellationToken ct)
    {
        long existingBytes = File.Exists(destinationPath) ? new FileInfo(destinationPath).Length : 0;
        using var req = new HttpRequestMessage(HttpMethod.Get, url);
        if (existingBytes > 0)
        {
            req.Headers.Range = new RangeHeaderValue(existingBytes, null);
        }

        using var resp = await _http.SendAsync(req, HttpCompletionOption.ResponseHeadersRead, ct).ConfigureAwait(false);
        if (resp.StatusCode == System.Net.HttpStatusCode.RequestedRangeNotSatisfiable && existingBytes > 0)
        {
            return null;
        }
        resp.EnsureSuccessStatusCode();

        bool isPartial = resp.StatusCode == System.Net.HttpStatusCode.PartialContent;
        if (!isPartial) existingBytes = 0;

        long contentLen = resp.Content.Headers.ContentLength ?? 0;
        long total = contentLen > 0 ? existingBytes + contentLen : expectedSize;
        string? fileName = resp.Content.Headers.ContentDisposition?.FileNameStar
            ?? resp.Content.Headers.ContentDisposition?.FileName?.Trim('"');

        await using var inStream = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false);
        await using var outStream = new FileStream(destinationPath, isPartial ? FileMode.Append : FileMode.Create, FileAccess.Write, FileShare.None);

        var buffer = new byte[131072];
        long totalRead = existingBytes;
        long lastBytes = existingBytes;
        long lastTicks = Environment.TickCount64;
        double emaSpeed = 0.0;

        int read;
        while ((read = await inStream.ReadAsync(buffer, ct).ConfigureAwait(false)) > 0)
        {
            await outStream.WriteAsync(buffer.AsMemory(0, read), ct).ConfigureAwait(false);
            totalRead += read;

            long now = Environment.TickCount64;
            long dt = now - lastTicks;
            if (dt >= 250 || (total > 0 && totalRead >= total))
            {
                if (dt > 0)
                {
                    double inst = ((totalRead - lastBytes) / (1024.0 * 1024.0)) / (dt / 1000.0);
                    emaSpeed = emaSpeed <= 0.01 ? inst : (emaSpeed * 0.65 + inst * 0.35);
                    lastTicks = now;
                    lastBytes = totalRead;
                }
                progress?.Report(new SgwDownloadProgress(totalRead, total, emaSpeed, "Downloading..."));
            }
        }
        await outStream.FlushAsync(ct).ConfigureAwait(false);
        return fileName;
    }

    private static string? ExtractZipSafe(string zipPath, string destDir)
    {
        string fullDest = Path.GetFullPath(destDir).TrimEnd(Path.DirectorySeparatorChar) + Path.DirectorySeparatorChar;
        using var archive = ZipFile.OpenRead(zipPath);
        foreach (var entry in archive.Entries)
        {
            if (string.IsNullOrEmpty(entry.Name)) continue;
            string outPath = Path.GetFullPath(Path.Combine(destDir, entry.FullName));
            if (!outPath.StartsWith(fullDest, StringComparison.OrdinalIgnoreCase)) continue;
            Directory.CreateDirectory(Path.GetDirectoryName(outPath)!);
            entry.ExtractToFile(outPath, overwrite: true);
        }
        return PickPrimarySaturnDisc(destDir);
    }

    private static string? Extract7zSafe(string archivePath, string destDir)
    {
        string? sevenZip = new[]
        {
            Path.Combine(AppContext.BaseDirectory, "7z.exe"),
            @"F:\STORM SWITCH BOX\tools\7z.exe",
            @"C:\Program Files\7-Zip\7z.exe",
            @"C:\Program Files (x86)\7-Zip\7z.exe"
        }.FirstOrDefault(File.Exists);

        if (string.IsNullOrEmpty(sevenZip)) return null;
        var psi = new ProcessStartInfo(sevenZip, $"x \"{archivePath}\" -o\"{destDir}\" -y")
        {
            CreateNoWindow = true,
            UseShellExecute = false
        };
        using var proc = Process.Start(psi);
        proc?.WaitForExit(120000);
        return PickPrimarySaturnDisc(destDir);
    }

    private static string? PickPrimarySaturnDisc(string dir)
    {
        string[] priorityExts = [".m3u", ".chd", ".cue", ".ccd", ".mds", ".iso"];
        var files = Directory.EnumerateFiles(dir, "*.*", SearchOption.AllDirectories).ToList();
        foreach (string ext in priorityExts)
        {
            var match = files.FirstOrDefault(f => string.Equals(Path.GetExtension(f), ext, StringComparison.OrdinalIgnoreCase));
            if (match != null) return match;
        }
        return null;
    }

    private static string ResolveTargetDirectory(SaturnSettings settings, SaturnGameRecord? replacingGame)
    {
        if (replacingGame != null && !string.IsNullOrWhiteSpace(replacingGame.FilePath))
        {
            string? dir = Path.GetDirectoryName(replacingGame.FilePath);
            if (!string.IsNullOrWhiteSpace(dir)) return dir;
        }
        string? configured = settings.GameDirectories.FirstOrDefault(d => !string.IsNullOrWhiteSpace(d) && Directory.Exists(d));
        return !string.IsNullOrWhiteSpace(configured) ? configured : SaturnPaths.GamesDirectory;
    }

    private static IEnumerable<string> BuildMirrorCandidates(SgwSaturnItem item)
    {
        yield return item.DownloadUrl;
        if (item.DownloadUrl.StartsWith(PrimaryHost, StringComparison.OrdinalIgnoreCase))
        {
            yield return FallbackHost + item.DownloadUrl[PrimaryHost.Length..];
        }
        else if (item.DownloadUrl.StartsWith(FallbackHost, StringComparison.OrdinalIgnoreCase))
        {
            yield return PrimaryHost + item.DownloadUrl[FallbackHost.Length..];
        }
    }

    private static SgwSaturnItem? FindBestCatalogMatch(
        SaturnGameRecord local,
        SgwSaturnInstalledMeta? meta,
        IReadOnlyList<SgwSaturnItem> catalog)
    {
        if (meta != null && meta.GameId > 0)
        {
            var byId = catalog.FirstOrDefault(g => g.GameId == meta.GameId);
            if (byId != null) return byId;
        }

        string localNorm = NormalizeTitleKey(local.GetCleanTitle());
        if (string.IsNullOrWhiteSpace(localNorm)) return null;

        return catalog
            .Where(g => NormalizeTitleKey(g.Title) == localNorm || NormalizeTitleKey(g.OriginalTitle) == localNorm)
            .OrderByDescending(g => g.IsTranslationRelease)
            .FirstOrDefault();
    }

    private static bool TitlesMatch(SaturnGameRecord local, SgwSaturnItem remote)
    {
        string a = NormalizeTitleKey(local.GetCleanTitle());
        if (string.IsNullOrWhiteSpace(a)) return false;
        return a == NormalizeTitleKey(remote.Title) || a == NormalizeTitleKey(remote.OriginalTitle);
    }

    private static string NormalizeTitleKey(string raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return string.Empty;
        string stripped = s_bracketTagRegex.Replace(raw, string.Empty);
        stripped = s_versionTagRegex.Replace(stripped, " ");
        return s_nonAlnumRegex.Replace(stripped.ToLowerInvariant(), string.Empty);
    }

    private static string ExtractLocalVersion(SaturnGameRecord game, SgwSaturnInstalledMeta? meta)
    {
        if (meta != null && !string.IsNullOrWhiteSpace(meta.Version))
        {
            return CleanVersionString(meta.Version);
        }
        var m = s_versionTagRegex.Match(game.FileName);
        if (m.Success) return CleanVersionString(m.Groups[1].Value);
        return CleanVersionString(game.Version);
    }

    private static bool TryCompareVersions(string aRaw, string bRaw, out int result)
    {
        result = 0;
        if (string.IsNullOrWhiteSpace(aRaw) || string.IsNullOrWhiteSpace(bRaw)) return false;
        string aClean = NormalizeVersionForCompare(aRaw);
        string bClean = NormalizeVersionForCompare(bRaw);
        if (Version.TryParse(aClean, out var va) && Version.TryParse(bClean, out var vb))
        {
            result = va.CompareTo(vb);
            return true;
        }
        return false;
    }

    private static string NormalizeVersionForCompare(string raw)
    {
        string c = CleanVersionString(raw);
        if (c.Count(ch => ch == '.') == 0) c += ".0";
        return c;
    }

    public static string CleanVersionString(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return string.Empty;
        return raw.Trim().TrimStart('v', 'V').Trim();
    }

    public static string FormatSize(long bytes, string fallbackText)
    {
        if (bytes <= 0) return fallbackText;
        if (bytes >= 1024L * 1024L * 1024L) return $"{bytes / (1024.0 * 1024.0 * 1024.0):0.00} GB";
        if (bytes >= 1024L * 1024L) return $"{bytes / (1024.0 * 1024.0):0.0} MB";
        return $"{Math.Max(1, bytes / 1024)} KB";
    }

    private static bool IsRussianMeta(string t1, string t2, List<string> langs, List<string> regions)
    {
        if (langs.Any(l => l.Contains("ru", StringComparison.OrdinalIgnoreCase))) return true;
        if (regions.Any(r => r.Contains("ru", StringComparison.OrdinalIgnoreCase))) return true;
        return t1.Contains("RUS", StringComparison.OrdinalIgnoreCase) || t2.Contains("RUS", StringComparison.OrdinalIgnoreCase);
    }

    private static bool LooksLikeHtmlResponse(string path)
    {
        try
        {
            byte[] buf = new byte[16];
            using var fs = File.OpenRead(path);
            int read = fs.Read(buf, 0, buf.Length);
            if (read < 4) return false;
            string head = Encoding.ASCII.GetString(buf, 0, read).TrimStart();
            return head.StartsWith("<!DOCTYPE", StringComparison.OrdinalIgnoreCase) ||
                   head.StartsWith("<html", StringComparison.OrdinalIgnoreCase);
        }
        catch
        {
            return false;
        }
    }

    private static bool IsZipArchiveMagic(string path)
    {
        try
        {
            byte[] h = new byte[4];
            using var fs = File.OpenRead(path);
            return fs.Read(h, 0, 4) == 4 && h[0] == 0x50 && h[1] == 0x4B && h[2] == 0x03 && h[3] == 0x04;
        }
        catch { return false; }
    }

    private static bool IsSevenZipMagic(string path)
    {
        try
        {
            byte[] h = new byte[6];
            using var fs = File.OpenRead(path);
            return fs.Read(h, 0, 6) == 6 && h[0] == 0x37 && h[1] == 0x7A && h[2] == 0xBC && h[3] == 0xAF && h[4] == 0x27 && h[5] == 0x1C;
        }
        catch { return false; }
    }

    private List<SgwSaturnItem>? TryReadCatalogCache(bool allowExpired)
    {
        if (!File.Exists(CatalogCachePath)) return null;
        try
        {
            string json = File.ReadAllText(CatalogCachePath, Encoding.UTF8);
            var cache = JsonSerializer.Deserialize(json, SgwSaturnJsonContext.Default.SgwSaturnCatalogCache);
            if (cache == null) return null;
            if (!allowExpired && DateTime.UtcNow - cache.FetchedAtUtc > s_cacheTtl) return null;
            return cache.Games;
        }
        catch { return null; }
    }

    private void SaveCatalogCache(string host, List<SgwSaturnItem> games)
    {
        try
        {
            Directory.CreateDirectory(Path.GetDirectoryName(CatalogCachePath)!);
            var cache = new SgwSaturnCatalogCache { FetchedAtUtc = DateTime.UtcNow, BaseHost = host, Games = games };
            File.WriteAllText(CatalogCachePath, JsonSerializer.Serialize(cache, SgwSaturnJsonContext.Default.SgwSaturnCatalogCache), Encoding.UTF8);
        }
        catch { }
    }

    private Dictionary<string, SgwSaturnInstalledMeta> LoadInstalledMetaMap()
    {
        lock (_metaLock)
        {
            if (_installedCache != null) return _installedCache;
            if (File.Exists(InstalledMetaPath))
            {
                try
                {
                    string json = File.ReadAllText(InstalledMetaPath, Encoding.UTF8);
                    _installedCache = JsonSerializer.Deserialize(json, SgwSaturnJsonContext.Default.DictionaryStringSgwSaturnInstalledMeta)
                        ?? new Dictionary<string, SgwSaturnInstalledMeta>(StringComparer.OrdinalIgnoreCase);
                    return _installedCache;
                }
                catch { }
            }
            _installedCache = new Dictionary<string, SgwSaturnInstalledMeta>(StringComparer.OrdinalIgnoreCase);
            return _installedCache;
        }
    }

    private void RecordInstalledMeta(string path, SgwSaturnItem item)
    {
        lock (_metaLock)
        {
            var map = LoadInstalledMetaMap();
            map[path] = new SgwSaturnInstalledMeta
            {
                FilePath = path,
                GameId = item.GameId,
                ReleaseId = item.TranslationReleaseId,
                Version = item.CleanVersion,
                InternalBuild = item.InternalBuild,
                IsTranslation = item.IsTranslationRelease,
                InstalledAtUtc = DateTime.UtcNow
            };
            try
            {
                Directory.CreateDirectory(Path.GetDirectoryName(InstalledMetaPath)!);
                File.WriteAllText(InstalledMetaPath, JsonSerializer.Serialize(map, SgwSaturnJsonContext.Default.DictionaryStringSgwSaturnInstalledMeta), Encoding.UTF8);
            }
            catch { }
        }
    }

    private static string ResolveHostUrl(string host, string raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return string.Empty;
        string t = raw.Trim();
        if (t.StartsWith("http://", StringComparison.OrdinalIgnoreCase) || t.StartsWith("https://", StringComparison.OrdinalIgnoreCase)) return t;
        if (t.StartsWith('/')) return host + t;
        return $"{host}/{t}";
    }

    private static JsonElement UnwrapArray(JsonElement root, params string[] props)
    {
        if (root.ValueKind == JsonValueKind.Array) return root;
        if (root.ValueKind == JsonValueKind.Object)
        {
            foreach (string p in props)
            {
                if (root.TryGetProperty(p, out var child) && child.ValueKind == JsonValueKind.Array)
                {
                    return child;
                }
            }
        }
        return default;
    }

    private static string FirstNonEmpty(params string?[] vals) => vals.FirstOrDefault(v => !string.IsNullOrWhiteSpace(v)) ?? string.Empty;
    private static string SanitizeFileName(string raw)
    {
        char[] invalid = Path.GetInvalidFileNameChars();
        char[] chars = (raw ?? "SaturnGame").Trim().ToCharArray();
        for (int i = 0; i < chars.Length; i++) if (Array.IndexOf(invalid, chars[i]) >= 0) chars[i] = '_';
        return new string(chars);
    }

    private static string GetString(JsonElement el, string prop)
        => el.ValueKind == JsonValueKind.Object && el.TryGetProperty(prop, out var v) && v.ValueKind == JsonValueKind.String
            ? (v.GetString() ?? string.Empty)
            : string.Empty;

    private static int GetInt(JsonElement el, string prop)
    {
        if (el.ValueKind != JsonValueKind.Object || !el.TryGetProperty(prop, out var v)) return 0;
        if (v.ValueKind == JsonValueKind.Number && v.TryGetInt32(out int n)) return n;
        if (v.ValueKind == JsonValueKind.String && int.TryParse(v.GetString(), out int s)) return s;
        return 0;
    }

    private static long GetLong(JsonElement el, string prop)
    {
        if (el.ValueKind != JsonValueKind.Object || !el.TryGetProperty(prop, out var v)) return 0;
        if (v.ValueKind == JsonValueKind.Number && v.TryGetInt64(out long n)) return n;
        if (v.ValueKind == JsonValueKind.String && long.TryParse(v.GetString(), out long s)) return s;
        return 0;
    }

    private static double GetDouble(JsonElement el, string prop)
    {
        if (el.ValueKind != JsonValueKind.Object || !el.TryGetProperty(prop, out var v)) return 0;
        if (v.ValueKind == JsonValueKind.Number && v.TryGetDouble(out double d)) return d;
        if (v.ValueKind == JsonValueKind.String && double.TryParse(v.GetString(), NumberStyles.Float, CultureInfo.InvariantCulture, out double sd)) return sd;
        return 0;
    }

    private static bool GetBool(JsonElement el, string prop, bool defaultValue)
    {
        if (el.ValueKind != JsonValueKind.Object || !el.TryGetProperty(prop, out var v)) return defaultValue;
        if (v.ValueKind == JsonValueKind.True) return true;
        if (v.ValueKind == JsonValueKind.False) return false;
        if (v.ValueKind == JsonValueKind.Number && v.TryGetInt32(out int n)) return n != 0;
        return defaultValue;
    }

    private static List<string> GetStringList(JsonElement el, string prop)
    {
        var list = new List<string>();
        if (el.ValueKind == JsonValueKind.Object && el.TryGetProperty(prop, out var arr) && arr.ValueKind == JsonValueKind.Array)
        {
            foreach (var item in arr.EnumerateArray())
            {
                if (item.ValueKind == JsonValueKind.String && !string.IsNullOrWhiteSpace(item.GetString()))
                {
                    list.Add(item.GetString()!);
                }
            }
        }
        return list;
    }

    private static bool HasRaFlag(JsonElement el)
    {
        if (GetBool(el, "hasRetroAchievements", false) || GetBool(el, "hasRa", false)) return true;
        return GetInt(el, "raGameId") > 0;
    }
}
