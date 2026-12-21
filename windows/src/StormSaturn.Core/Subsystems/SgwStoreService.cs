// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Diagnostics;
using System.Globalization;
using System.IO.Compression;
using System.Net;
using System.Net.Http.Headers;
using System.Net.Sockets;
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

public enum SgwPlatformFilter
{
    All = 0,
    Saturn = 1,
    VSaturn = 2,
    Stv = 3,
    HiSaturn = 4,
}

public sealed class SgwTranslationReleaseInfo
{
    public int Id { get; set; }
    public string Version { get; set; } = string.Empty;
    public int InternalBuild { get; set; }
    public long FileSizeBytes { get; set; }
    public bool IsCurrent { get; set; }
    public string Author { get; set; } = string.Empty;
}

public sealed class SgwSaturnItem
{
    public int GameId { get; set; }
    public int PlatformId { get; set; } = SgwStoreService.SaturnPlatformId;
    public string Title { get; set; } = string.Empty;
    public string OriginalTitle { get; set; } = string.Empty;
    public string Version { get; set; } = string.Empty;
    public string CodeName { get; set; } = string.Empty;
    public string SerialId { get; set; } = string.Empty;
    public string Crc { get; set; } = string.Empty;
    public string Md5 { get; set; } = string.Empty;
    public string ChdSha1 { get; set; } = string.Empty;
    public string InternalBuild { get; set; } = string.Empty;
    public List<SgwTranslationReleaseInfo> Releases { get; set; } = [];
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
    public string TranslationVersion { get; set; } = string.Empty;
    public string TranslationType { get; set; } = string.Empty;
    public string TranslationProgress { get; set; } = string.Empty;
    public bool IsStormTeam { get; set; }
    public string TranslationFileName { get; set; } = string.Empty;
    public string DirectFileUrl { get; set; } = string.Empty;
    public string DownloadUrl { get; set; } = string.Empty;
    public List<string> CandidateDownloadUrls { get; set; } = [];
    public string BaseHost { get; set; } = SgwStoreService.PrimaryHost;
    public bool IsRussianTranslation { get; set; }
    public string CreatedAt { get; set; } = string.Empty;

    [JsonIgnore]
    public string CleanVersion => SgwStoreService.CleanVersionString(
        !string.IsNullOrWhiteSpace(TranslationVersion) ? TranslationVersion : Version);

    [JsonIgnore]
    public string CleanGameVersion => SgwStoreService.CleanVersionString(Version);

    [JsonIgnore]
    public string CleanTranslationVersion => SgwStoreService.CleanVersionString(TranslationVersion);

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
    public bool IsStormTeam { get; set; }
    public string Translator { get; set; } = string.Empty;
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

public sealed record SgwGameVariant(
    string Format,
    string FileName,
    long SizeBytes,
    string SizeText,
    string DownloadUrl,
    string Title,
    string Region
);

public sealed class SgwSaturnCatalogCache
{
    public DateTime FetchedAtUtc { get; set; }
    public string BaseHost { get; set; } = SgwStoreService.PrimaryHost;
    public List<SgwSaturnItem> Games { get; set; } = [];
}

[JsonSourceGenerationOptions(WriteIndented = true)]
[JsonSerializable(typeof(SgwSaturnCatalogCache))]
[JsonSerializable(typeof(SgwTranslationReleaseInfo))]
[JsonSerializable(typeof(List<SgwTranslationReleaseInfo>))]
[JsonSerializable(typeof(SgwSaturnItem))]
[JsonSerializable(typeof(List<SgwSaturnItem>))]
[JsonSerializable(typeof(SgwSaturnInstalledMeta))]
[JsonSerializable(typeof(Dictionary<string, SgwSaturnInstalledMeta>))]
internal partial class SgwSaturnJsonContext : JsonSerializerContext
{
}

/// <summary>
/// Connects to https://stormgamesworld.ru (fallback https://storm-games.world) for Sega Saturn (246)
/// and Sega ST-V (259): fetches games and STORM TEAM translations,
/// checks updates against local library, supports HTTP Range resume downloads, multi-variant selection,
/// and automatic archive extraction (.zip / .7z).
/// </summary>
public sealed class SgwStoreService
{
    public const string PrimaryHost = "https://stormgamesworld.ru";
    public const string FallbackHost = "https://storm-games.world";
    private const string SgwFallbackIp = "87.255.6.63";
    public const int SaturnPlatformId = 246;
    public const int StvPlatformId = 259;
    public static readonly int[] AllSaturnPlatformIds = [SaturnPlatformId, StvPlatformId];

    public static bool MatchesPlatform(SgwSaturnItem item, SgwPlatformFilter filter) => filter switch
    {
        SgwPlatformFilter.Saturn or SgwPlatformFilter.VSaturn or SgwPlatformFilter.HiSaturn => item.PlatformId == SaturnPlatformId,
        SgwPlatformFilter.Stv => item.PlatformId == StvPlatformId,
        _ => true,
    };

    public static string GetFullPlatformName(int platformId) => platformId switch
    {
        StvPlatformId => "Sega ST-V",
        _ => "Sega Saturn",
    };

    private static readonly TimeSpan s_cacheTtl = TimeSpan.FromMinutes(15);
    private static readonly Regex s_bracketTagRegex = new(@"\s*[\(\[][^\)\]]*[\)\]]", RegexOptions.Compiled);
    private static readonly Regex s_versionTagRegex = new(@"(?:^|[\s._\-\(\[])(?:(?:rev|ver|version|v)[\s._-]*)?(\d+(?:\.\d+){1,3})(?:$|[\s._\-\)\]])", RegexOptions.IgnoreCase | RegexOptions.Compiled);
    private static readonly Regex s_nonAlnumRegex = new(@"[^a-z0-9\u0400-\u04ff]+", RegexOptions.Compiled);
    private static readonly Regex s_regionTokenRegex = new(@"[\[\(]([A-Za-z\s]{2,24}(?:[,/+][A-Za-z\s]{2,24})*)[\]\)]", RegexOptions.Compiled);
    private static readonly Regex s_serialSaturnRegex = new(@"\b((?:MK|GS|T|HSS|610|810|G|P)-[A-Z0-9]{2,6}(?:-[A-Z0-9]{1,3})?)\b", RegexOptions.IgnoreCase | RegexOptions.Compiled);
    private static readonly Regex s_eightHexCandidateRegex = new(@"(?:^|[\s\-_(\[])([0-9A-Fa-f]{8})(?=$|[\s\-_)\].])", RegexOptions.Compiled);
    private static readonly Regex s_sgwStormModSigRegex = new(@"\[\s*MOD\s*[-:_/]\s*(?:M\.?\s*)?RUS\s*]|\(\s*1G\s*\+\s*\d+M\s*\)", RegexOptions.IgnoreCase | RegexOptions.Compiled);
    private static readonly Regex s_scenarioEditionRegex = new(@"\bscenario\s*(\d+|i{1,3})\b", RegexOptions.IgnoreCase | RegexOptions.Compiled);
    private static readonly Regex s_discEditionRegex = new(@"\bdis[ck]\s*(\d+)\b", RegexOptions.IgnoreCase | RegexOptions.Compiled);
    private static readonly string[] s_knownThirdPartyTranslators =
    [
        "rgr", "kudos", "vector", "piramida", "exclusive", "paradox", "megera", "medved",
        "golden leon", "chief net", "magic team", "shedevr", "lis", "rusbox", "pscd", "consolgames", "tallinn"
    ];
    private static readonly Regex s_dateOnlyRegex = new(@"^\d{1,2}\.\d{1,2}\.\d{2,4}$", RegexOptions.Compiled);
    private static readonly Regex s_dashSplitRegex = new(@"\s*[-\u2013\u2014]\s*", RegexOptions.Compiled);
    private static readonly Regex s_modPrefixRegex = new(@"^(?:перевод|локализация|русификатор)\s*:\s*", RegexOptions.IgnoreCase | RegexOptions.Compiled);
    private static readonly Regex s_htmlTagRegex = new(@"<[^>]+>", RegexOptions.Compiled);
    private static readonly HashSet<string> s_knownRegionCodes = new(StringComparer.OrdinalIgnoreCase)
    {
        "EU", "EUR", "EUROPE", "US", "USA", "JP", "JPN", "JAPAN", "WW", "WLD", "WORLD", "AU", "AUS", "AUSTRALIA",
        "KR", "KOR", "KOREA", "TW", "TWN", "TAIWAN", "CN", "CHN", "CHINA", "RU", "RUS", "RUSSIA",
        "UK", "FR", "FRA", "FRANCE", "DE", "GER", "GERMANY", "ES", "SPA", "SPAIN", "IT", "ITA", "ITALY"
    };

    private readonly HttpClient _http;
    private readonly SemaphoreSlim _fetchLock = new(1, 1);
    private readonly object _metaLock = new();
    private Dictionary<string, SgwSaturnInstalledMeta>? _installedCache;

    public static string CatalogCachePath => Path.Combine(SaturnPaths.CacheDirectory, "sgw_saturn_catalog.json");
    public static string InstalledMetaPath => Path.Combine(SaturnPaths.CacheDirectory, "sgw_saturn_installed.json");
    public static string CatalogCoversDirectory => Path.Combine(SaturnPaths.CacheDirectory, "sgw_covers");

    public SgwStoreService()
    {
        var handler = new SocketsHttpHandler
        {
            AutomaticDecompression = DecompressionMethods.GZip | DecompressionMethods.Deflate,
            ConnectTimeout = TimeSpan.FromSeconds(15),
            PooledConnectionLifetime = TimeSpan.FromMinutes(5),
            ConnectCallback = ConnectWithSgwSmartDnsAsync,
        };
        _http = new HttpClient(handler) { Timeout = TimeSpan.FromSeconds(90) };
        _http.DefaultRequestHeaders.UserAgent.ParseAdd("STORM_SATURN/2.4.11 (Windows; Desktop)");
    }

    private static readonly object s_coverFallbackLock = new();
    private static DateTime s_coverCatalogMtimeUtc;
    private static DateTime s_coverInstalledMtimeUtc;
    private static Dictionary<int, string> s_coverByGameId = [];
    private static Dictionary<string, string> s_coverBySerial = new(StringComparer.OrdinalIgnoreCase);
    private static Dictionary<string, string> s_coverByTitle = new(StringComparer.OrdinalIgnoreCase);
    private static Dictionary<string, int> s_installedGameIdByPath = new(StringComparer.OrdinalIgnoreCase);

    private static void RefreshLibraryCoverFallbackIndexLocked()
    {
        try
        {
            if (File.Exists(CatalogCachePath))
            {
                DateTime catMtime = File.GetLastWriteTimeUtc(CatalogCachePath);
                if (catMtime != s_coverCatalogMtimeUtc)
                {
                    string json = File.ReadAllText(CatalogCachePath, Encoding.UTF8);
                    var cache = JsonSerializer.Deserialize(json, SgwSaturnJsonContext.Default.SgwSaturnCatalogCache);
                    var byId = new Dictionary<int, string>();
                    var bySerial = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
                    var byTitle = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
                    if (cache?.Games != null)
                    {
                        foreach (var g in cache.Games)
                        {
                            if (string.IsNullOrWhiteSpace(g.CoverUrl)) continue;
                            string url = g.CoverUrl.Trim();
                            if (g.GameId > 0) byId.TryAdd(g.GameId, url);
                            string normSerial = NormalizeSerialKey(g.SerialId);
                            if (normSerial.Length >= 5) bySerial.TryAdd(normSerial, url);
                            string hexSerial = ExtractEightHexSerial(g.SerialId, g.OriginalTitle);
                            if (hexSerial.Length == 8) bySerial.TryAdd(hexSerial, url);
                            string normTitle = NormalizeTitleKey(g.Title);
                            if (!string.IsNullOrEmpty(normTitle)) byTitle.TryAdd(normTitle, url);
                            string normOrig = NormalizeTitleKey(g.OriginalTitle);
                            if (!string.IsNullOrEmpty(normOrig)) byTitle.TryAdd(normOrig, url);
                        }
                    }
                    s_coverByGameId = byId;
                    s_coverBySerial = bySerial;
                    s_coverByTitle = byTitle;
                    s_coverCatalogMtimeUtc = catMtime;
                }
            }
            if (File.Exists(InstalledMetaPath))
            {
                DateTime instMtime = File.GetLastWriteTimeUtc(InstalledMetaPath);
                if (instMtime != s_coverInstalledMtimeUtc)
                {
                    string json = File.ReadAllText(InstalledMetaPath, Encoding.UTF8);
                    var map = JsonSerializer.Deserialize(json, SgwSaturnJsonContext.Default.DictionaryStringSgwSaturnInstalledMeta);
                    var byPath = new Dictionary<string, int>(StringComparer.OrdinalIgnoreCase);
                    if (map != null)
                    {
                        foreach (var kv in map)
                        {
                            if (kv.Value.GameId > 0) byPath[kv.Key] = kv.Value.GameId;
                        }
                    }
                    s_installedGameIdByPath = byPath;
                    s_coverInstalledMtimeUtc = instMtime;
                }
            }
        }
        catch
        {
        }
    }

    private static IEnumerable<string> ExpandSgwCoverHostMirrors(string rawUrl)
    {
        if (string.IsNullOrWhiteSpace(rawUrl)) yield break;
        string trimmed = rawUrl.Trim().Replace(" ", "%20");
        yield return trimmed;
        if (trimmed.StartsWith(PrimaryHost, StringComparison.OrdinalIgnoreCase))
        {
            yield return FallbackHost + trimmed[PrimaryHost.Length..];
        }
        else if (trimmed.StartsWith(FallbackHost, StringComparison.OrdinalIgnoreCase))
        {
            yield return PrimaryHost + trimmed[FallbackHost.Length..];
        }
    }

    public static IReadOnlyList<string> ResolveLibraryCoverFallbackUrls(SaturnGameRecord game)
    {
        string? matchedCover = null;
        lock (s_coverFallbackLock)
        {
            RefreshLibraryCoverFallbackIndexLocked();
            if (!string.IsNullOrWhiteSpace(game.FilePath) &&
                s_installedGameIdByPath.TryGetValue(game.FilePath, out int installedId) &&
                s_coverByGameId.TryGetValue(installedId, out string? byIdUrl))
            {
                matchedCover = byIdUrl;
            }
            if (string.IsNullOrEmpty(matchedCover))
            {
                string rawSerial = NormalizeSerialKey(game.ProductId);
                if (rawSerial.Length >= 5 && s_coverBySerial.TryGetValue(rawSerial, out string? bySerialUrl))
                {
                    matchedCover = bySerialUrl;
                }
            }
            if (string.IsNullOrEmpty(matchedCover))
            {
                string hexSerial = ExtractEightHexSerial(game.FileName, game.Title, game.RaHash);
                if (hexSerial.Length == 8 && s_coverBySerial.TryGetValue(hexSerial, out string? byHexUrl))
                {
                    matchedCover = byHexUrl;
                }
            }
            if (string.IsNullOrEmpty(matchedCover))
            {
                string normClean = NormalizeTitleKey(game.GetCleanTitle());
                if (!string.IsNullOrEmpty(normClean) && s_coverByTitle.TryGetValue(normClean, out string? byTitleUrl))
                {
                    matchedCover = byTitleUrl;
                }
            }
            if (string.IsNullOrEmpty(matchedCover))
            {
                string normStem = NormalizeTitleKey(Path.GetFileNameWithoutExtension(game.FileName));
                if (!string.IsNullOrEmpty(normStem) && s_coverByTitle.TryGetValue(normStem, out string? byStemUrl))
                {
                    matchedCover = byStemUrl;
                }
            }
        }
        return string.IsNullOrWhiteSpace(matchedCover) ? [] : ExpandSgwCoverHostMirrors(matchedCover).Distinct(StringComparer.OrdinalIgnoreCase).ToList();
    }

    private static async ValueTask<Stream> ConnectWithSgwSmartDnsAsync(
        SocketsHttpConnectionContext context,
        CancellationToken ct)
    {
        string host = context.DnsEndPoint.Host;
        int port = context.DnsEndPoint.Port;
        bool isSgwHost = host.Equals("stormgamesworld.ru", StringComparison.OrdinalIgnoreCase)
            || host.EndsWith(".stormgamesworld.ru", StringComparison.OrdinalIgnoreCase)
            || host.Equals("storm-games.world", StringComparison.OrdinalIgnoreCase)
            || host.EndsWith(".storm-games.world", StringComparison.OrdinalIgnoreCase);

        var addresses = new List<IPAddress>();
        try
        {
            using var dnsCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            dnsCts.CancelAfter(TimeSpan.FromSeconds(4));
            var resolved = await Dns.GetHostAddressesAsync(host, dnsCts.Token).ConfigureAwait(false);
            foreach (var ip in resolved)
            {
                if (!IPAddress.IsLoopback(ip) && !ip.Equals(IPAddress.Any) && !ip.Equals(IPAddress.IPv6Any))
                {
                    addresses.Add(ip);
                }
            }
        }
        catch
        {
        }

        if (isSgwHost && IPAddress.TryParse(SgwFallbackIp, out var fallbackIp) && !addresses.Contains(fallbackIp))
        {
            addresses.Add(fallbackIp);
        }

        if (addresses.Count == 0)
        {
            throw new SocketException((int)SocketError.HostNotFound);
        }

        Exception? lastError = null;
        foreach (var ip in addresses)
        {
            var socket = new Socket(ip.AddressFamily, SocketType.Stream, ProtocolType.Tcp) { NoDelay = true };
            try
            {
                await socket.ConnectAsync(new IPEndPoint(ip, port), ct).ConfigureAwait(false);
                return new NetworkStream(socket, ownsSocket: true);
            }
            catch (Exception ex)
            {
                socket.Dispose();
                lastError = ex;
            }
        }
        throw lastError ?? new SocketException((int)SocketError.HostUnreachable);
    }

    public IReadOnlyList<SgwSaturnItem> TryLoadCachedCatalogSync() =>
        TryReadCatalogCache(allowExpired: true) ?? [];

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
                if (!string.IsNullOrWhiteSpace(existing.Title)) tr.Title = existing.Title;
                if (string.IsNullOrWhiteSpace(tr.Version) && !string.IsNullOrWhiteSpace(existing.Version)) tr.Version = existing.Version;
                if (string.IsNullOrWhiteSpace(tr.CodeName)) tr.CodeName = existing.CodeName;
                if (string.IsNullOrWhiteSpace(tr.SerialId)) tr.SerialId = existing.SerialId;
                if (string.IsNullOrWhiteSpace(tr.Crc)) tr.Crc = existing.Crc;
                if (string.IsNullOrWhiteSpace(tr.Md5)) tr.Md5 = existing.Md5;
                if (string.IsNullOrWhiteSpace(tr.ChdSha1)) tr.ChdSha1 = existing.ChdSha1;
                if (string.IsNullOrWhiteSpace(tr.Description)) tr.Description = existing.Description;
                if (string.IsNullOrWhiteSpace(tr.CoverUrl)) tr.CoverUrl = existing.CoverUrl;
                if (string.IsNullOrWhiteSpace(tr.SizeText)) tr.SizeText = existing.SizeText;
                if (tr.FileSizeBytes <= 0) tr.FileSizeBytes = existing.FileSizeBytes;
                if (tr.AverageRating <= 0) tr.AverageRating = existing.AverageRating;
                tr.Downloads += existing.Downloads;
                tr.HasRetroAchievements = tr.HasRetroAchievements || existing.HasRetroAchievements;
                if (tr.TextLangs.Count == 0 && existing.TextLangs.Count > 0) tr.TextLangs = existing.TextLangs;
                if (tr.Regions.Count == 0 && existing.Regions.Count > 0) tr.Regions = existing.Regions;
                if (string.IsNullOrWhiteSpace(tr.TranslationAuthor)) tr.TranslationAuthor = existing.TranslationAuthor;
                if (string.IsNullOrWhiteSpace(tr.TranslationVersion)) tr.TranslationVersion = existing.TranslationVersion;
                tr.IsStormTeam = tr.IsStormTeam || existing.IsStormTeam;
                tr.FileExists = tr.FileExists || existing.FileExists;
                if (existing.PlatformId > 0 && Array.IndexOf(AllSaturnPlatformIds, existing.PlatformId) >= 0)
                {
                    tr.PlatformId = existing.PlatformId;
                }
                else if (tr.PlatformId <= 0)
                {
                    tr.PlatformId = SaturnPlatformId;
                }
                tr.CandidateDownloadUrls = BuildDownloadUrls(host, tr.GameId, tr.TranslationReleaseId, tr.DirectFileUrl, existing.FileExists, null);
            }
            merged[tr.GameId] = tr;
        }

        return merged.Values
            .OrderByDescending(g => g.IsRussianTranslation)
            .ThenByDescending(g => g.IsTranslationRelease)
            .ThenByDescending(g => g.Downloads)
            .ThenBy(g => g.Title, StringComparer.OrdinalIgnoreCase)
            .ToList();
    }

    private async Task<List<SgwSaturnItem>> FetchSaturnGamesAsync(string host, CancellationToken ct)
    {
        var byGameId = new Dictionary<int, SgwSaturnItem>();
        foreach (int targetPlatformId in AllSaturnPlatformIds)
        {
            string[] endpoints =
            [
                $"{host}/api/games?platformId={targetPlatformId}",
                $"{host}/api/games/index?platformId={targetPlatformId}"
            ];

            foreach (string endpoint in endpoints)
            {
                bool loadedThisEndpoint = false;
                try
                {
                    using var resp = await _http.GetAsync(endpoint, ct).ConfigureAwait(false);
                    if (!resp.IsSuccessStatusCode) continue;

                    await using var stream = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false);
                    using var doc = await JsonDocument.ParseAsync(stream, cancellationToken: ct).ConfigureAwait(false);
                    JsonElement arr = UnwrapArray(doc.RootElement, "games", "data", "items");
                    if (arr.ValueKind != JsonValueKind.Array) continue;

                    foreach (var item in arr.EnumerateArray())
                    {
                        int platId = GetInt(item, "platformId");
                        if (platId > 0 && Array.IndexOf(AllSaturnPlatformIds, platId) < 0) continue;
                        int effPlatId = platId > 0 ? platId : targetPlatformId;

                        int id = GetInt(item, "id");
                        if (id <= 0) continue;

                        string siteTitle = FirstNonEmpty(
                            GetString(item, "title"),
                            GetString(item, "correctTitle"),
                            GetString(item, "correctTitle2"),
                            GetString(item, "name"),
                            GetString(item, "finalTitle"));
                        if (string.IsNullOrWhiteSpace(siteTitle)) continue;

                        string finalTitle = FirstNonEmpty(GetString(item, "finalTitle"), siteTitle);
                        var langs = GetStringList(item, "textLangs");
                        var regions = GetStringList(item, "regions");
                        if (regions.Count == 0) regions = ExtractRegionsFromTitle(finalTitle);

                        string ver = CleanVersionString(GetString(item, "version"));
                        string codeName = ExtractCodeName(item);
                        if (string.IsNullOrWhiteSpace(codeName)) codeName = ExtractSaturnCodeName(finalTitle);
                        string serialId = ExtractSerialId(item, finalTitle);
                        if (string.IsNullOrWhiteSpace(serialId)) serialId = ExtractEightHexSerial(finalTitle);
                        var (modAuthor, modTrVer, isStormTeam, hasRusMod) = ParseModsTranslationInfo(item);
                        bool fileExists = GetBool(item, "fileExists", false) || GetBool(item, "hasFile", false);
                        bool isRus = hasRusMod || !string.IsNullOrWhiteSpace(modAuthor) || IsRussianMeta(siteTitle, finalTitle, langs, regions);
                        if (!isStormTeam && isRus && string.IsNullOrWhiteSpace(modAuthor) && HasSgwStormModSignature(finalTitle, siteTitle))
                        {
                            isStormTeam = true;
                            modAuthor = "STORM TEAM";
                        }
                        long sizeBytes = GetLong(item, "fileSizeBytes");
                        if (sizeBytes <= 0) sizeBytes = GetLong(item, "sizeBytes");
                        if (sizeBytes <= 0) sizeBytes = GetLong(item, "fileSize");

                        var urls = BuildDownloadUrls(host, id, 0, string.Empty, fileExists, null);
                        byGameId[id] = new SgwSaturnItem
                        {
                            GameId = id,
                            PlatformId = effPlatId,
                            Title = siteTitle,
                            OriginalTitle = finalTitle,
                            Version = ver,
                            CodeName = codeName,
                            SerialId = serialId,
                            Crc = GetString(item, "crc"),
                            Md5 = GetString(item, "md5"),
                            ChdSha1 = FirstNonEmpty(GetString(item, "chdSha1"), GetString(item, "chd_sha1"), GetString(item, "sha1")),
                            FileSizeBytes = sizeBytes,
                            SizeText = GetString(item, "size"),
                            FileExists = fileExists,
                            TextLangs = langs,
                            Regions = regions,
                            CoverUrl = ResolveHostUrl(host, GetString(item, "cover")),
                            Description = GetString(item, "description"),
                            HasRetroAchievements = HasRaFlag(item),
                            Downloads = GetInt(item, "downloads"),
                            AverageRating = GetDouble(item, "averageRating"),
                            IsTranslationRelease = false,
                            TranslationAuthor = modAuthor,
                            TranslationVersion = modTrVer,
                            IsStormTeam = isStormTeam,
                            DownloadUrl = urls.FirstOrDefault() ?? $"{host}/api/games/{id}/download",
                            CandidateDownloadUrls = urls,
                            BaseHost = host,
                            IsRussianTranslation = isRus,
                            CreatedAt = FirstNonEmpty(GetString(item, "updatedAt"), GetString(item, "createdAt"))
                        };
                        loadedThisEndpoint = true;
                    }

                    if (loadedThisEndpoint) break;
                }
                catch (OperationCanceledException)
                {
                    throw;
                }
                catch
                {
                }
            }
        }

        return byGameId.Values.ToList();
    }

    private async Task<List<SgwSaturnItem>> FetchSaturnTranslationsAsync(string host, CancellationToken ct)
    {
        var byGameId = new Dictionary<int, SgwSaturnItem>();
        foreach (int targetPlatformId in AllSaturnPlatformIds)
        {
            await FetchTranslationEndpointIntoAsync(
                host,
                $"{host}/api/translations?mode=games&platformId={targetPlatformId}&onlyTranslated=true",
                targetPlatformId,
                byGameId,
                ct).ConfigureAwait(false);
        }

        // Always merge /api/translations?mode=overview so hashes, sizes, and versions stay complete
        await FetchTranslationEndpointIntoAsync(
            host,
            $"{host}/api/translations?mode=overview",
            SaturnPlatformId,
            byGameId,
            ct).ConfigureAwait(false);

        return byGameId.Values.ToList();
    }

    private async Task FetchTranslationEndpointIntoAsync(
        string host,
        string url,
        int defaultPlatformId,
        Dictionary<int, SgwSaturnItem> byGameId,
        CancellationToken ct)
    {
        try
        {
            using var resp = await _http.GetAsync(url, ct).ConfigureAwait(false);
            if (!resp.IsSuccessStatusCode) return;

            await using var stream = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false);
            using var doc = await JsonDocument.ParseAsync(stream, cancellationToken: ct).ConfigureAwait(false);
            JsonElement arr = UnwrapArray(doc.RootElement, "games", "translatedGames", "releases", "data", "items");
            if (arr.ValueKind != JsonValueKind.Array) return;

            foreach (var item in arr.EnumerateArray())
            {
                int platId = GetInt(item, "platformId");
                if (platId > 0 && Array.IndexOf(AllSaturnPlatformIds, platId) < 0) continue;
                int effPlatId = platId > 0 ? platId : defaultPlatformId;

                int gameId = GetInt(item, "id");
                if (gameId <= 0) gameId = GetInt(item, "gameId");
                if (gameId <= 0) continue;

                JsonElement chosenRel = default;
                bool hasRel = false;
                var releaseInfos = new List<SgwTranslationReleaseInfo>();
                if (item.TryGetProperty("translationReleases", out var relArr) && relArr.ValueKind == JsonValueKind.Array)
                {
                    foreach (var rel in relArr.EnumerateArray())
                    {
                        if (GetBool(rel, "isDeleted", false) || !string.IsNullOrWhiteSpace(GetString(rel, "deletedAt"))) continue;
                        long rSize = GetLong(rel, "fileSizeBytes");
                        if (rSize <= 0) rSize = GetLong(rel, "sizeBytes");
                        if (rSize <= 0) rSize = GetLong(rel, "fileSize");
                        releaseInfos.Add(new SgwTranslationReleaseInfo
                        {
                            Id = GetInt(rel, "id"),
                            Version = CleanVersionString(GetString(rel, "version")),
                            InternalBuild = GetInt(rel, "internalBuild"),
                            FileSizeBytes = rSize,
                            IsCurrent = GetBool(rel, "isCurrent", false),
                            Author = FirstNonEmpty(GetString(rel, "author"), GetString(rel, "translator"), GetString(rel, "team")),
                        });
                        if (!hasRel || GetBool(rel, "isCurrent", false))
                        {
                            chosenRel = rel;
                            hasRel = true;
                        }
                    }
                }
                else if (item.TryGetProperty("latestRelease", out var latestObj) && latestObj.ValueKind == JsonValueKind.Object)
                {
                    chosenRel = latestObj;
                    hasRel = true;
                }

                if (!hasRel)
                {
                    chosenRel = await FetchLatestTranslationReleaseAsync(host, gameId, ct).ConfigureAwait(false);
                    hasRel = chosenRel.ValueKind == JsonValueKind.Object;
                }

                if (!hasRel) continue;
                int releaseId = GetInt(chosenRel, "id");
                string directFileUrl = ResolveHostUrl(host, FirstNonEmpty(GetString(chosenRel, "fileUrl"), GetString(chosenRel, "url")));
                if (string.IsNullOrWhiteSpace(directFileUrl) && releaseId <= 0) continue;

                string siteTitle = FirstNonEmpty(
                    GetString(item, "title"),
                    GetString(item, "correctTitle"),
                    GetString(item, "correctTitle2"),
                    GetString(chosenRel, "title"),
                    GetString(item, "finalTitle"));
                string finalTitle = FirstNonEmpty(GetString(item, "finalTitle"), siteTitle);

                var (modAuthor, modTrVer, modIsStorm, _) = ParseModsTranslationInfo(item);
                string author = FirstNonEmpty(
                    GetString(chosenRel, "author"),
                    GetString(chosenRel, "translator"),
                    GetString(chosenRel, "team"),
                    modAuthor,
                    "STORM TEAM");
                bool isStorm = modIsStorm || author.Contains("STORM", StringComparison.OrdinalIgnoreCase);

                string trVer = CleanVersionString(FirstNonEmpty(GetString(chosenRel, "version"), modTrVer));
                string gameVer = CleanVersionString(FirstNonEmpty(GetString(chosenRel, "gameVersion"), GetString(item, "version")));
                long fileSize = GetLong(chosenRel, "fileSizeBytes");
                if (fileSize <= 0) fileSize = GetLong(chosenRel, "sizeBytes");
                if (fileSize <= 0) fileSize = GetLong(chosenRel, "fileSize");

                string sizeText = FirstNonEmpty(GetString(chosenRel, "fileSize"), GetString(item, "size"));
                if (string.IsNullOrWhiteSpace(sizeText) && fileSize > 0) sizeText = FormatSize(fileSize, string.Empty);

                var regions = GetStringList(item, "regions");
                if (regions.Count == 0) regions = ExtractRegionsFromTitle(finalTitle);

                string progressStr = GetRawScalarString(chosenRel, "progress");
                if (!string.IsNullOrWhiteSpace(progressStr) && !progressStr.EndsWith('%') && progressStr.All(char.IsDigit))
                {
                    progressStr += "%";
                }

                var urls = BuildDownloadUrls(host, gameId, releaseId, directFileUrl, GetBool(item, "fileExists", false), null);
                var sgw = new SgwSaturnItem
                {
                    GameId = gameId,
                    PlatformId = effPlatId,
                    Title = siteTitle,
                    OriginalTitle = finalTitle,
                    Version = gameVer,
                    CodeName = !string.IsNullOrWhiteSpace(ExtractCodeName(item)) ? ExtractCodeName(item) : ExtractSaturnCodeName(finalTitle),
                    SerialId = !string.IsNullOrWhiteSpace(ExtractSerialId(item, finalTitle)) ? ExtractSerialId(item, finalTitle) : ExtractEightHexSerial(finalTitle),
                    Crc = GetString(item, "crc"),
                    Md5 = GetString(item, "md5"),
                    ChdSha1 = FirstNonEmpty(GetString(item, "chdSha1"), GetString(item, "chd_sha1"), GetString(item, "sha1")),
                    InternalBuild = GetRawScalarString(chosenRel, "internalBuild"),
                    Releases = releaseInfos,
                    FileSizeBytes = fileSize,
                    SizeText = sizeText,
                    FileExists = true,
                    TextLangs = GetStringList(item, "textLangs"),
                    Regions = regions,
                    CoverUrl = ResolveHostUrl(host, GetString(item, "cover")),
                    Description = StripHtml(FirstNonEmpty(GetString(chosenRel, "changelog"), GetString(chosenRel, "fixes"), GetString(chosenRel, "notes"))),
                    Changelog = StripHtml(GetString(chosenRel, "changelog")),
                    Fixes = StripHtml(GetString(chosenRel, "fixes")),
                    HasRetroAchievements = HasRaFlag(item),
                    Downloads = GetInt(chosenRel, "downloads"),
                    IsTranslationRelease = true,
                    TranslationReleaseId = releaseId,
                    TranslationAuthor = author,
                    TranslationVersion = trVer,
                    TranslationType = FormatTranslationType(GetString(chosenRel, "translationType")),
                    TranslationProgress = progressStr,
                    IsStormTeam = isStorm,
                    TranslationFileName = GetString(chosenRel, "fileName"),
                    DirectFileUrl = directFileUrl,
                    DownloadUrl = urls.FirstOrDefault() ?? (releaseId > 0 ? $"{host}/dl/{releaseId}" : directFileUrl),
                    CandidateDownloadUrls = urls,
                    BaseHost = host,
                    IsRussianTranslation = true,
                    CreatedAt = FirstNonEmpty(GetString(chosenRel, "updatedAt"), GetString(chosenRel, "createdAt"))
                };
                if (!sgw.TextLangs.Any(l => l.Contains("ru", StringComparison.OrdinalIgnoreCase)))
                {
                    sgw.TextLangs.Add("RUS");
                }
                if (byGameId.TryGetValue(gameId, out var prevTr))
                {
                    if (string.IsNullOrWhiteSpace(prevTr.Crc)) prevTr.Crc = sgw.Crc;
                    if (string.IsNullOrWhiteSpace(prevTr.Md5)) prevTr.Md5 = sgw.Md5;
                    if (string.IsNullOrWhiteSpace(prevTr.ChdSha1)) prevTr.ChdSha1 = sgw.ChdSha1;
                    if (prevTr.FileSizeBytes <= 0) prevTr.FileSizeBytes = sgw.FileSizeBytes;
                    if (string.IsNullOrWhiteSpace(prevTr.TranslationVersion)) prevTr.TranslationVersion = sgw.TranslationVersion;
                    if (prevTr.TranslationReleaseId <= 0) prevTr.TranslationReleaseId = sgw.TranslationReleaseId;
                    if (prevTr.Releases.Count == 0 && sgw.Releases.Count > 0) prevTr.Releases = sgw.Releases;
                    if (prevTr.CandidateDownloadUrls.Count == 0 && sgw.CandidateDownloadUrls.Count > 0) prevTr.CandidateDownloadUrls = sgw.CandidateDownloadUrls;
                }
                else
                {
                    byGameId[gameId] = sgw;
                }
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

    public sealed record SgwLibraryMatchResult(
        IReadOnlyDictionary<int, SaturnGameRecord> InstalledByGameId,
        IReadOnlyDictionary<string, SgwSaturnUpdateInfo> UpdatesByFilePath,
        IReadOnlyDictionary<int, SgwSaturnUpdateInfo> UpdatesByGameId
    );

    private static string BuildRemoteTargetKey(SgwSaturnItem item)
    {
        bool isTrans = item.IsRussianTranslation || item.IsTranslationRelease;
        string idKey = item.GameId > 0
            ? $"id:{item.GameId}"
            : $"title:{NormalizeTitleKey(item.Title)}";
        int relId = isTrans ? item.TranslationReleaseId : 0;
        return $"{item.PlatformId}|{idKey}|{isTrans}|{relId}";
    }

    public SgwLibraryMatchResult MatchLibraryToCatalog(
        IReadOnlyList<SaturnGameRecord> library,
        IReadOnlyList<SgwSaturnItem> catalog)
    {
        var installedByGameId = new Dictionary<int, SaturnGameRecord>();
        var updatesByFilePath = new Dictionary<string, SgwSaturnUpdateInfo>(StringComparer.OrdinalIgnoreCase);
        var updatesByGameId = new Dictionary<int, SgwSaturnUpdateInfo>();
        if (library.Count == 0 || catalog.Count == 0)
        {
            return new SgwLibraryMatchResult(installedByGameId, updatesByFilePath, updatesByGameId);
        }

        var metaMap = LoadInstalledMetaMap();
        var upToDateTargets = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var pendingByTarget = new Dictionary<string, List<(SgwSaturnUpdateInfo Info, int Score, bool IdMatch)>>(StringComparer.OrdinalIgnoreCase);

        foreach (var game in library)
        {
            if (string.IsNullOrWhiteSpace(game.FilePath)) continue;
            metaMap.TryGetValue(game.FilePath, out var meta);

            string localNorm = NormalizeTitleKey(FirstNonEmpty(game.GetCleanTitle(), game.FileName));
            string localHexSerial = ExtractEightHexSerial(game.FileName, game.Title, game.RaHash);
            string localRawSerial = NormalizeSerialKey(game.ProductId);
            string localEdition = ExtractEditionQualifier(game.FileName, game.Title);
            string localRegion = SaturnLibraryService.ResolveCanonicalRegion(game.Region, game.FileName);
            bool localIsRus = game.IsRussianTranslation ||
                (meta?.IsTranslation == true) ||
                HasRussianMarker(game.FileName) ||
                HasRussianMarker(game.Title);
            string localTranslatorNorm = ExtractLocalTranslatorNorm(game, meta);
            bool hasThirdParty = !string.IsNullOrEmpty(localTranslatorNorm) && localTranslatorNorm != "storm team";
            bool hasNonStormMeta = meta != null && meta.IsTranslation && !meta.IsStormTeam &&
                !string.IsNullOrWhiteSpace(meta.Translator) && !HasStormTeamMarker(meta.Translator);
            bool inferredSgwStorm = localIsRus && !hasNonStormMeta && !hasThirdParty &&
                HasSgwStormModSignature(game.FileName, game.Title);
            bool localIsStormTeamBase = localIsRus && (
                (meta?.IsStormTeam == true) ||
                HasStormTeamMarker(game.FileName) ||
                HasStormTeamMarker(game.Title) ||
                HasStormTeamMarker(meta?.Translator) ||
                inferredSgwStorm);
            string baseLocalVer = ExtractLocalVersion(game, meta);
            long localSizeBytes = (long)game.FileSizeBytes;
            if (localSizeBytes <= 0 && File.Exists(game.FilePath))
            {
                try { localSizeBytes = new FileInfo(game.FilePath).Length; } catch { }
            }

            var compatible = catalog.Where(item =>
                IsItemCompatible(meta, localNorm, localHexSerial, localRawSerial, localEdition, item)
            ).ToList();

            if (compatible.Count == 0) continue;

            SgwSaturnItem? bestInstalled = null;
            int bestInstalledScore = int.MinValue;
            SgwSaturnUpdateInfo? bestUpdate = null;
            int bestUpdateScore = int.MinValue;
            bool bestUpdateIdMatch = false;

            foreach (var item in compatible)
            {
                bool idMatch = meta != null && meta.GameId > 0 && meta.GameId == item.GameId;
                string itemHexSerial = ExtractEightHexSerial(item.SerialId, item.OriginalTitle);
                bool serialMatch = (!string.IsNullOrEmpty(localHexSerial) && itemHexSerial == localHexSerial) ||
                    (localRawSerial.Length >= 5 && NormalizeSerialKey(item.SerialId) == localRawSerial);
                int regCompat = ComputeRegionCompatibility(localRegion, item);

                SgwTranslationReleaseInfo? matchedRel = null;
                if (localSizeBytes > 0 && item.Releases.Count > 0)
                {
                    matchedRel = item.Releases.FirstOrDefault(r => r.FileSizeBytes > 0 && r.FileSizeBytes == localSizeBytes);
                }
                var latestRel = item.Releases
                    .OrderByDescending(r => r.IsCurrent)
                    .ThenByDescending(r => r.InternalBuild)
                    .ThenByDescending(r => r.Id)
                    .FirstOrDefault();
                string localChdSha1 = ReadChdV5Sha1(game.FilePath);
                bool sha1MatchesLatest = !string.IsNullOrEmpty(localChdSha1) &&
                    !string.IsNullOrEmpty(item.ChdSha1) &&
                    string.Equals(localChdSha1, item.ChdSha1, StringComparison.OrdinalIgnoreCase);
                bool sizeMatchesLatest = sha1MatchesLatest || (localSizeBytes > 0 && (
                    (latestRel != null && latestRel.FileSizeBytes > 0 && latestRel.FileSizeBytes == localSizeBytes) ||
                    (item.FileSizeBytes > 0 && item.FileSizeBytes == localSizeBytes)));

                bool itemIsStorm = item.IsStormTeam || HasStormTeamMarker(item.TranslationAuthor);
                bool legacyTrackedStorm = idMatch &&
                    meta != null &&
                    meta.IsTranslation &&
                    string.IsNullOrWhiteSpace(meta.Translator) &&
                    !hasThirdParty &&
                    itemIsStorm;
                bool matchedRelStorm = matchedRel != null &&
                    (HasStormTeamMarker(matchedRel.Author) || itemIsStorm);
                bool localIsStormTeam = localIsStormTeamBase || legacyTrackedStorm || matchedRelStorm;

                // STRICT BRANCH ISOLATION:
                // 1. Original ROMs can ONLY match/update Original entries (never a translation).
                // 2. STORM TEAM Russian translations can ONLY match/update STORM TEAM Russian entries.
                // 3. Other Russian translations can ONLY match/update non-STORM-TEAM Russian entries.
                if (!IsBranchCompatible(localIsRus, localIsStormTeam, localTranslatorNorm, item))
                {
                    continue;
                }

                string localVer = matchedRel != null && !string.IsNullOrWhiteSpace(matchedRel.Version)
                    ? CleanVersionString(matchedRel.Version)
                    : baseLocalVer;
                int localBuildNum = matchedRel != null && matchedRel.InternalBuild > 0
                    ? matchedRel.InternalBuild
                    : (int.TryParse(meta?.InternalBuild, out int mb) ? mb : 0);
                int remoteBuildNum = latestRel != null && latestRel.InternalBuild > 0
                    ? latestRel.InternalBuild
                    : (int.TryParse(item.InternalBuild, out int rb) ? rb : 0);

                bool matchedOlderRelease = matchedRel != null && latestRel != null && IsOlderRelease(matchedRel, latestRel);

                string remoteVer = localIsRus || item.IsRussianTranslation
                    ? item.CleanTranslationVersion
                    : item.CleanGameVersion;

                // Evaluate if this exact edition is an update
                SgwSaturnUpdateInfo? upd = null;
                if ((idMatch || regCompat >= 0) && item.FileExists && !string.IsNullOrWhiteSpace(item.DownloadUrl) && !sizeMatchesLatest)
                {
                    if (item.IsRussianTranslation && localIsRus)
                    {
                        bool newerVer = IsRemoteVersionNewer(localVer, remoteVer);
                        bool newerBuild = remoteBuildNum > 0 && localBuildNum > 0 && remoteBuildNum > localBuildNum;
                        bool newerRel = matchedOlderRelease || (meta != null &&
                            ((item.TranslationReleaseId > 0 && meta.ReleaseId > 0 && item.TranslationReleaseId > meta.ReleaseId) ||
                             (!string.IsNullOrWhiteSpace(item.InternalBuild) && !string.IsNullOrWhiteSpace(meta.InternalBuild) &&
                              !string.Equals(meta.InternalBuild, item.InternalBuild, StringComparison.OrdinalIgnoreCase))));
                        if (newerVer || newerBuild || newerRel)
                        {
                            string curDisp = string.IsNullOrWhiteSpace(localVer) ? "1.0" : localVer;
                            string remDisp = string.IsNullOrWhiteSpace(remoteVer) ? "1.0" : remoteVer;
                            upd = new SgwSaturnUpdateInfo(
                                game,
                                item,
                                SgwUpdateKind.VersionUpdate,
                                curDisp,
                                remDisp,
                                !string.IsNullOrWhiteSpace(item.Changelog) ? item.Changelog : $"{curDisp} -> {remDisp}"
                            );
                        }
                    }
                    else if (!localIsRus && !item.IsRussianTranslation && !itemIsStorm)
                    {
                        if (IsRemoteVersionNewer(localVer, remoteVer))
                        {
                            string curDisp = string.IsNullOrWhiteSpace(localVer) ? "1.0" : localVer;
                            upd = new SgwSaturnUpdateInfo(
                                game,
                                item,
                                SgwUpdateKind.VersionUpdate,
                                curDisp,
                                remoteVer,
                                !string.IsNullOrWhiteSpace(item.Changelog) ? item.Changelog : $"{curDisp} -> {remoteVer}"
                            );
                        }
                    }
                }

                if (upd != null)
                {
                    int uScore = (idMatch ? 500 : 0) + (serialMatch ? 300 : 0) + (matchedRel != null ? 220 : 0) +
                        regCompat * 100 + (upd.Kind == SgwUpdateKind.VersionUpdate ? 180 : 80) + (itemIsStorm && localIsStormTeam ? 60 : 0);
                    if (uScore > bestUpdateScore)
                    {
                        bestUpdateScore = uScore;
                        bestUpdate = upd;
                        bestUpdateIdMatch = idMatch;
                    }
                    continue;
                }

                // Otherwise evaluate exact 1-to-1 installed edition match
                if (!idMatch && regCompat < 0) continue;
                if (!sizeMatchesLatest && !idMatch)
                {
                    if (!string.IsNullOrWhiteSpace(localVer) && !string.IsNullOrWhiteSpace(remoteVer) &&
                        TryCompareVersions(remoteVer, localVer, out int cmpVer) && cmpVer != 0)
                    {
                        continue;
                    }
                    if (string.IsNullOrWhiteSpace(localVer) && !string.IsNullOrWhiteSpace(remoteVer) &&
                        TryCompareVersions(remoteVer, "1.0", out int cmpDefault) && cmpDefault != 0)
                    {
                        continue;
                    }
                }

                int iScore = (idMatch ? 1000 : 0) + (serialMatch ? 300 : 0) + (sizeMatchesLatest ? 350 : 0) +
                    regCompat * 120 + (itemIsStorm && localIsStormTeam ? 80 : 0);
                if (!string.IsNullOrWhiteSpace(localVer) && !string.IsNullOrWhiteSpace(remoteVer) &&
                    TryCompareVersions(remoteVer, localVer, out int exactCmp) && exactCmp == 0)
                {
                    iScore += 250;
                }
                if (iScore > bestInstalledScore)
                {
                    bestInstalledScore = iScore;
                    bestInstalled = item;
                }
            }

            if (bestInstalled != null && bestInstalled.GameId > 0)
            {
                installedByGameId.TryAdd(bestInstalled.GameId, game);
                upToDateTargets.Add(BuildRemoteTargetKey(bestInstalled));
            }
            if (bestUpdate != null)
            {
                string targetKey = BuildRemoteTargetKey(bestUpdate.RemoteGame);
                if (!pendingByTarget.TryGetValue(targetKey, out var list))
                {
                    list = new List<(SgwSaturnUpdateInfo, int, bool)>(2);
                    pendingByTarget[targetKey] = list;
                }
                list.Add((bestUpdate, bestUpdateScore, bestUpdateIdMatch));
            }
        }

        foreach (var kv in pendingByTarget)
        {
            if (upToDateTargets.Contains(kv.Key) || kv.Value.Count == 0) continue;
            var chosen = kv.Value[0];
            for (int i = 1; i < kv.Value.Count; i++)
            {
                var cand = kv.Value[i];
                if (cand.IdMatch != chosen.IdMatch)
                {
                    if (cand.IdMatch) chosen = cand;
                    continue;
                }
                if (cand.Score != chosen.Score)
                {
                    if (cand.Score > chosen.Score) chosen = cand;
                    continue;
                }
                if (TryCompareVersions(cand.Info.LocalVersion, chosen.Info.LocalVersion, out int verCmp) && verCmp > 0)
                {
                    chosen = cand;
                }
            }

            var chosenUpd = chosen.Info;
            installedByGameId.Remove(chosenUpd.RemoteGame.GameId);
            updatesByFilePath[chosenUpd.LocalGame.FilePath] = chosenUpd;
            if (chosenUpd.RemoteGame.GameId > 0)
            {
                updatesByGameId[chosenUpd.RemoteGame.GameId] = chosenUpd;
            }
        }

        return new SgwLibraryMatchResult(installedByGameId, updatesByFilePath, updatesByGameId);
    }

    public IReadOnlyDictionary<string, SgwSaturnUpdateInfo> FindUpdatesForLibrary(
        IReadOnlyList<SaturnGameRecord> library,
        IReadOnlyList<SgwSaturnItem> catalog)
    {
        return MatchLibraryToCatalog(library, catalog).UpdatesByFilePath;
    }

    public bool IsCatalogGameInstalled(SgwSaturnItem item, IReadOnlyList<SaturnGameRecord> library)
    {
        if (item.GameId <= 0) return false;
        var matched = MatchLibraryToCatalog(library, [item]);
        return matched.InstalledByGameId.ContainsKey(item.GameId);
    }

    private static bool IsItemCompatible(
        SgwSaturnInstalledMeta? meta,
        string localNorm,
        string localHexSerial,
        string localRawSerial,
        string localEdition,
        SgwSaturnItem item)
    {
        if (meta != null && meta.GameId > 0 && meta.GameId == item.GameId) return true;
        string itemHexSerial = ExtractEightHexSerial(item.SerialId, item.OriginalTitle);
        string itemEdition = ExtractEditionQualifier(item.Title, item.OriginalTitle);
        if (localHexSerial.Length == 8 && itemHexSerial.Length == 8)
        {
            if (localHexSerial != itemHexSerial) return false;
            if (!string.IsNullOrEmpty(localEdition) && !string.IsNullOrEmpty(itemEdition) && localEdition != itemEdition) return false;
            return true;
        }
        if (localRawSerial.Length >= 5 && NormalizeSerialKey(item.SerialId) == localRawSerial)
        {
            if (!string.IsNullOrEmpty(localEdition) && !string.IsNullOrEmpty(itemEdition) && localEdition != itemEdition) return false;
            return true;
        }
        if (string.IsNullOrWhiteSpace(localNorm)) return false;
        bool titleOk = NormalizeTitleKey(item.Title) == localNorm || NormalizeTitleKey(item.OriginalTitle) == localNorm;
        if (!titleOk) return false;
        if ((!string.IsNullOrEmpty(localEdition) || !string.IsNullOrEmpty(itemEdition)) && localEdition != itemEdition) return false;
        return true;
    }

    private static string ExtractEightHexSerial(params string?[] texts)
    {
        foreach (string? raw in texts)
        {
            if (string.IsNullOrWhiteSpace(raw)) continue;
            foreach (Match m in s_eightHexCandidateRegex.Matches(raw))
            {
                string tok = m.Groups[1].Value.ToUpperInvariant();
                bool hasHexLetter = tok.Any(c => c is >= 'A' and <= 'F');
                bool inMetaParen = raw.Contains($"- {tok}", StringComparison.OrdinalIgnoreCase) ||
                    raw.Contains($"-{tok}", StringComparison.OrdinalIgnoreCase);
                if (hasHexLetter || inMetaParen) return tok;
            }
        }
        return string.Empty;
    }

    private static string ExtractSaturnCodeName(params string?[] texts)
    {
        foreach (string? raw in texts)
        {
            if (string.IsNullOrWhiteSpace(raw)) continue;
            var m = s_serialSaturnRegex.Match(raw);
            if (m.Success) return m.Groups[1].Value.ToUpperInvariant();
        }
        return string.Empty;
    }

    private static bool HasSgwStormModSignature(params string?[] texts)
        => texts.Any(raw => !string.IsNullOrWhiteSpace(raw) && s_sgwStormModSigRegex.IsMatch(raw));

    private static string ExtractEditionQualifier(params string?[] texts)
    {
        string combined = string.Join(" ", texts.Where(t => !string.IsNullOrWhiteSpace(t))).ToLowerInvariant();
        if (string.IsNullOrWhiteSpace(combined)) return string.Empty;
        if (combined.Contains("collection deluxe")) return "collection_deluxe";
        if (combined.Contains("deluxe")) return "deluxe";
        if (combined.Contains("premium disc") || combined.Contains("premium disk")) return "premium_disc";
        var sc = s_scenarioEditionRegex.Match(combined);
        if (sc.Success)
        {
            string n = sc.Groups[1].Value.ToLowerInvariant() switch { "iii" => "3", "ii" => "2", "i" => "1", var x => x };
            return "scenario_" + n;
        }
        var dc = s_discEditionRegex.Match(combined);
        return dc.Success ? "disc_" + dc.Groups[1].Value : string.Empty;
    }

    private static string ExtractLocalTranslatorNorm(SaturnGameRecord game, SgwSaturnInstalledMeta? meta)
    {
        string fromMeta = NormalizeTranslatorName(meta?.Translator);
        if (!string.IsNullOrEmpty(fromMeta)) return fromMeta;
        string combined = NormalizeTranslatorName($"{game.FileName} {game.Title}");
        if (combined.Contains("storm team") || combined.Contains("stormteam")) return "storm team";
        foreach (string known in s_knownThirdPartyTranslators)
        {
            if (Regex.IsMatch(combined, $@"(?<![a-z0-9]){Regex.Escape(known)}(?![a-z0-9])"))
            {
                return known;
            }
        }
        return string.Empty;
    }

    private static bool IsOlderRelease(SgwTranslationReleaseInfo candidate, SgwTranslationReleaseInfo latest)
    {
        if (candidate.Id > 0 && candidate.Id == latest.Id) return false;
        if (latest.IsCurrent && !candidate.IsCurrent) return true;
        if (TryCompareVersions(latest.Version, candidate.Version, out int cmp))
        {
            if (cmp > 0) return true;
            if (cmp < 0) return false;
        }
        if (latest.InternalBuild > 0 && candidate.InternalBuild > 0 && latest.InternalBuild > candidate.InternalBuild) return true;
        return latest.Id > candidate.Id && candidate.Id > 0;
    }

    private static string NormalizeSerialKey(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return string.Empty;
        return raw.Trim().Replace("-", string.Empty).Replace(" ", string.Empty).ToUpperInvariant();
    }

    private static bool HasRussianMarker(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return false;
        if (Regex.IsMatch(raw, @"[\u0400-\u04FF]")) return true;
        return Regex.IsMatch(
            raw,
            @"(?:^|[\s._\-\[\(\{+,/])(?:rus|ru|russian|rusub|storm[\s._-]*team)(?:$|[\s._\-\]\)\}+,/])",
            RegexOptions.IgnoreCase);
    }

    private static bool HasStormTeamMarker(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return false;
        return Regex.IsMatch(
            raw,
            @"(?:^|[\s._\-\[\(\{+,/])(?:storm[\s._-]*team|stormteam)(?:$|[\s._\-\]\)\}+,/])",
            RegexOptions.IgnoreCase);
    }

    private static string NormalizeTranslatorName(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return string.Empty;
        return Regex.Replace(raw.Trim().ToLowerInvariant(), @"[^a-z0-9\u0400-\u04FF]+", " ").Trim();
    }

    private static bool IsBranchCompatible(
        bool localIsRus,
        bool localIsStormTeam,
        string localTranslatorNorm,
        SgwSaturnItem item)
    {
        bool itemIsRus = item.IsRussianTranslation;
        bool itemIsStorm = item.IsStormTeam || HasStormTeamMarker(item.TranslationAuthor);

        if (!localIsRus)
        {
            return !itemIsRus && !itemIsStorm;
        }
        if (!itemIsRus)
        {
            return false;
        }
        if (localIsStormTeam != itemIsStorm)
        {
            return false;
        }
        if (!localIsStormTeam && !string.IsNullOrEmpty(localTranslatorNorm))
        {
            string itemTranslatorNorm = NormalizeTranslatorName(item.TranslationAuthor);
            if (!string.IsNullOrEmpty(itemTranslatorNorm) &&
                itemTranslatorNorm != localTranslatorNorm &&
                !itemTranslatorNorm.Contains(localTranslatorNorm, StringComparison.Ordinal) &&
                !localTranslatorNorm.Contains(itemTranslatorNorm, StringComparison.Ordinal))
            {
                return false;
            }
        }
        return true;
    }

    private static int ComputeRegionCompatibility(string localRegion, SgwSaturnItem item)
    {
        var itemRegions = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach (string r in item.Regions)
        {
            string cr = SaturnLibraryService.ResolveCanonicalRegion(r, r);
            if (!string.IsNullOrWhiteSpace(cr)) itemRegions.Add(cr);
        }
        if (itemRegions.Count == 0 && !string.IsNullOrWhiteSpace(item.OriginalTitle))
        {
            string titleReg = SaturnLibraryService.ResolveCanonicalRegion(null, item.OriginalTitle);
            if (item.OriginalTitle.Contains("(Japan", StringComparison.OrdinalIgnoreCase) ||
                item.OriginalTitle.Contains("(Europe", StringComparison.OrdinalIgnoreCase) ||
                item.OriginalTitle.Contains("(USA", StringComparison.OrdinalIgnoreCase))
            {
                itemRegions.Add(titleReg);
            }
        }
        if (string.IsNullOrWhiteSpace(localRegion) || itemRegions.Count == 0) return 0;
        if (itemRegions.Contains(localRegion)) return 1;
        return -1;
    }

    private static bool IsRemoteVersionNewer(string localVer, string remoteVer)
    {
        string remClean = CleanVersionString(remoteVer);
        if (string.IsNullOrWhiteSpace(remClean)) return false;
        string locClean = CleanVersionString(localVer);
        if (string.IsNullOrWhiteSpace(locClean))
        {
            return TryCompareVersions(remClean, "1.0", out int cmpDefault) && cmpDefault > 0;
        }
        return TryCompareVersions(remClean, locClean, out int cmp) && cmp > 0;
    }

    public async Task<IReadOnlyList<SgwGameVariant>> FetchGameVariantsAsync(SgwSaturnItem item, CancellationToken ct = default)
    {
        var variants = new List<SgwGameVariant>();
        var seenUrls = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        string baseHost = string.IsNullOrWhiteSpace(item.BaseHost) ? PrimaryHost : item.BaseHost;

        if (item.Releases.Count > 1)
        {
            foreach (var rel in item.Releases.OrderByDescending(r => r.IsCurrent).ThenByDescending(r => r.Id))
            {
                if (rel.Id <= 0) continue;
                string url = $"{baseHost}/dl/{rel.Id}";
                if (!seenUrls.Add(url)) continue;
                string verLabel = string.IsNullOrWhiteSpace(rel.Version) ? "Release" : rel.Version;
                string authorLabel = string.IsNullOrWhiteSpace(rel.Author) ? item.TranslationAuthor : rel.Author;
                variants.Add(new SgwGameVariant(
                    Format: "RUS",
                    FileName: $"{item.Title} ({verLabel})",
                    SizeBytes: rel.FileSizeBytes,
                    SizeText: FormatSize(rel.FileSizeBytes, string.Empty),
                    DownloadUrl: url,
                    Title: $"{authorLabel} {verLabel}".Trim(),
                    Region: item.Regions.FirstOrDefault() ?? "RUS"));
            }
        }

        if (item.GameId > 0)
        {
            foreach (string host in new[] { baseHost, PrimaryHost, FallbackHost }.Distinct(StringComparer.OrdinalIgnoreCase))
            {
                try
                {
                    using var resp = await _http.GetAsync($"{host}/api/games/{item.GameId}/download?variants=1", ct).ConfigureAwait(false);
                    if (!resp.IsSuccessStatusCode) continue;
                    await using var s = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false);
                    using var doc = await JsonDocument.ParseAsync(s, cancellationToken: ct).ConfigureAwait(false);
                    if (!doc.RootElement.TryGetProperty("variants", out var arr) || arr.ValueKind != JsonValueKind.Array) continue;

                    foreach (var v in arr.EnumerateArray())
                    {
                        string fmt = FirstNonEmpty(GetString(v, "format"), GetString(v, "ext"), "CHD").ToUpperInvariant();
                        string dlRaw = FirstNonEmpty(GetString(v, "downloadUrl"), GetString(v, "url"));
                        string dlUrl = !string.IsNullOrWhiteSpace(dlRaw)
                            ? ResolveHostUrl(host, dlRaw)
                            : $"{host}/api/games/{item.GameId}/download?format={Uri.EscapeDataString(fmt.ToLowerInvariant())}";
                        if (!seenUrls.Add(dlUrl)) continue;
                        long sz = GetLong(v, "fileSizeBytes");
                        if (sz <= 0) sz = GetLong(v, "sizeBytes");
                        if (sz <= 0) sz = GetLong(v, "size");
                        string szText = FirstNonEmpty(GetString(v, "sizeText"), FormatSize(sz, string.Empty));
                        string fn = FirstNonEmpty(GetString(v, "fileName"), GetString(v, "name"), $"{item.Title}.{fmt.ToLowerInvariant()}");
                        string reg = FirstNonEmpty(GetString(v, "region"), item.Regions.FirstOrDefault() ?? "WW");
                        variants.Add(new SgwGameVariant(fmt, fn, sz, szText, dlUrl, fn, reg));
                    }
                    if (variants.Count > 0) break;
                }
                catch (OperationCanceledException) { throw; }
                catch { }
            }
        }

        return variants;
    }

    public async Task<SgwDownloadResult> DownloadOrUpdateGameAsync(
        SgwSaturnItem item,
        SaturnSettings settings,
        SaturnLibraryService library,
        SaturnGameRecord? replacingGame = null,
        IProgress<SgwDownloadProgress>? progress = null,
        CancellationToken ct = default,
        SgwGameVariant? chosenVariant = null)
    {
        if (string.IsNullOrWhiteSpace(item.DownloadUrl) && string.IsNullOrWhiteSpace(chosenVariant?.DownloadUrl))
        {
            return new SgwDownloadResult(false, null, string.Empty, "Missing download URL");
        }

        string downloadsDir = Path.Combine(SaturnPaths.CacheDirectory, "downloads");
        Directory.CreateDirectory(downloadsDir);
        string partialPath = Path.Combine(downloadsDir, $"sgw_saturn_{item.GameId}_{Math.Max(0, item.TranslationReleaseId)}.part");
        string partialMetaPath = partialPath + ".meta";
        string expectedMeta = $"{item.GameId}|{item.TranslationReleaseId}|{item.CleanVersion}";
        try
        {
            string? existingMeta = File.Exists(partialMetaPath) ? File.ReadAllText(partialMetaPath, Encoding.UTF8) : null;
            if (File.Exists(partialPath) && !string.Equals(existingMeta, expectedMeta, StringComparison.Ordinal))
            {
                File.Delete(partialPath);
            }
            File.WriteAllText(partialMetaPath, expectedMeta, Encoding.UTF8);
        }
        catch { }

        try
        {
            string? preferredFormat = chosenVariant?.Format?.ToLowerInvariant()
                ?? await FetchPreferredVariantFormatAsync(item.BaseHost, item.GameId, ct).ConfigureAwait(false);
            string? headerFileName = null;
            bool downloaded = false;
            string? lastErr = null;
            int urlIdx = 0;

            var candidates = new List<string>();
            if (!string.IsNullOrWhiteSpace(chosenVariant?.DownloadUrl))
            {
                candidates.Add(chosenVariant.DownloadUrl);
            }
            candidates.AddRange(BuildMirrorCandidates(item, preferredFormat));

            foreach (string url in candidates.Distinct(StringComparer.OrdinalIgnoreCase))
            {
                ct.ThrowIfCancellationRequested();
                if (urlIdx > 0 && File.Exists(partialPath))
                {
                    try { File.Delete(partialPath); } catch { }
                }
                urlIdx++;
                try
                {
                    long expectedBytes = chosenVariant?.SizeBytes > 0 ? chosenVariant.SizeBytes : item.FileSizeBytes;
                    headerFileName = await StreamDownloadWithResumeAsync(url, partialPath, expectedBytes, progress, ct).ConfigureAwait(false);
                    if (expectedBytes > 0 && File.Exists(partialPath))
                    {
                        long actualBytes = new FileInfo(partialPath).Length;
                        if (actualBytes != expectedBytes)
                        {
                            try { File.Delete(partialPath); } catch { }
                            throw new InvalidOperationException($"Downloaded size mismatch ({actualBytes} != {expectedBytes})");
                        }
                    }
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
                // Delete old file (never rename old) and save new file under exact clean name (never append _updated)
                if (replacingGame != null && !string.IsNullOrWhiteSpace(replacingGame.FilePath) &&
                    File.Exists(replacingGame.FilePath) &&
                    string.Equals(replacingGame.FilePath, finalDiscPath, StringComparison.OrdinalIgnoreCase))
                {
                    try { File.Delete(replacingGame.FilePath); } catch { }
                }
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

            // Migrate saves and delete old file if path changed (never rename old file)
            if (replacingGame != null && !string.IsNullOrWhiteSpace(replacingGame.FilePath))
            {
                MigrateSavesOnReplace(replacingGame.FilePath, finalDiscPath);
                if (!string.Equals(replacingGame.FilePath, finalDiscPath, StringComparison.OrdinalIgnoreCase))
                {
                    if (File.Exists(replacingGame.FilePath))
                    {
                        try { File.Delete(replacingGame.FilePath); } catch { }
                    }
                    library.RemoveGame(replacingGame.FilePath);
                    RemoveInstalledMeta(replacingGame.FilePath);
                }
            }

            var rec = library.ImportSingleFile(finalDiscPath);
            if (rec == null)
            {
                return new SgwDownloadResult(false, null, finalDiscPath, "Failed to inspect downloaded Saturn disc");
            }

            if (item.IsRussianTranslation) rec.IsRussianTranslation = true;
            rec.PlatformKind = item.PlatformId switch
            {
                StvPlatformId => Native.SaturnPlatformKind.SegaStv,
                _ => rec.PlatformKind,
            };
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
        finally
        {
            try { if (File.Exists(partialMetaPath)) File.Delete(partialMetaPath); } catch { }
        }
    }

    internal static string ReadChdV5Sha1(string filePath)
    {
        if (string.IsNullOrWhiteSpace(filePath) ||
            !filePath.EndsWith(".chd", StringComparison.OrdinalIgnoreCase) ||
            !File.Exists(filePath))
        {
            return string.Empty;
        }
        try
        {
            using var fs = new FileStream(filePath, FileMode.Open, FileAccess.Read, FileShare.ReadWrite);
            Span<byte> header = stackalloc byte[124];
            int total = 0;
            while (total < header.Length)
            {
                int n = fs.Read(header[total..]);
                if (n <= 0) break;
                total += n;
            }
            if (total < 104) return string.Empty;
            if (header[0] != 'M' || header[1] != 'C' || header[2] != 'o' || header[3] != 'm' ||
                header[4] != 'p' || header[5] != 'r' || header[6] != 'H' || header[7] != 'D')
            {
                return string.Empty;
            }
            uint headerLen = (uint)((header[8] << 24) | (header[9] << 16) | (header[10] << 8) | header[11]);
            uint version = (uint)((header[12] << 24) | (header[13] << 16) | (header[14] << 8) | header[15]);
            if (headerLen < 124 || version != 5) return string.Empty;
            return Convert.ToHexString(header.Slice(84, 20)).ToLowerInvariant();
        }
        catch
        {
            return string.Empty;
        }
    }

    private static void MigrateSavesOnReplace(string oldPath, string newPath)
    {
        try
        {
            string oldBase = Path.GetFileNameWithoutExtension(oldPath);
            string newBase = Path.GetFileNameWithoutExtension(newPath);
            if (string.IsNullOrWhiteSpace(oldBase) || string.IsNullOrWhiteSpace(newBase) ||
                string.Equals(oldBase, newBase, StringComparison.OrdinalIgnoreCase))
            {
                return;
            }
            string savesDir = SaturnPaths.SavesDirectory;
            if (!Directory.Exists(savesDir)) return;
            foreach (string ext in new[] { ".sav", ".srm", ".bup", ".bkr", ".bcr" })
            {
                string src = Path.Combine(savesDir, oldBase + ext);
                string dst = Path.Combine(savesDir, newBase + ext);
                if (File.Exists(src))
                {
                    File.Copy(src, dst, overwrite: true);
                }
            }
        }
        catch { }
    }

    public void RemoveInstalledMeta(string oldPath)
    {
        lock (_metaLock)
        {
            var map = LoadInstalledMetaMap();
            if (map.Remove(oldPath))
            {
                try
                {
                    Directory.CreateDirectory(Path.GetDirectoryName(InstalledMetaPath)!);
                    File.WriteAllText(InstalledMetaPath, JsonSerializer.Serialize(map, SgwSaturnJsonContext.Default.DictionaryStringSgwSaturnInstalledMeta), Encoding.UTF8);
                }
                catch { }
            }
        }
    }

    public async Task<string?> EnsureCatalogCoverCachedAsync(SgwSaturnItem item, CancellationToken ct = default)
    {
        if (item.GameId <= 0) return null;
        Directory.CreateDirectory(CatalogCoversDirectory);
        string regionTag = item.Regions.Count > 0
            ? SaturnLibraryService.ResolveCanonicalRegion(item.Regions[0], item.OriginalTitle)
            : SaturnLibraryService.ResolveCanonicalRegion(null, item.OriginalTitle);
        string localPath = Path.Combine(CatalogCoversDirectory, $"sgw_sat_{item.GameId}_{regionTag}.img");
        if (File.Exists(localPath) && new FileInfo(localPath).Length > 256) return localPath;

        string tmpPath = localPath + ".tmp";
        var candidates = new List<string>();
        if (!string.IsNullOrWhiteSpace(item.CoverUrl))
        {
            candidates.AddRange(ExpandSgwCoverHostMirrors(item.CoverUrl));
        }
        bool isStv = item.PlatformId == StvPlatformId;
        string rawClean = s_bracketTagRegex.Replace(item.Title, string.Empty).Trim();
        string cleanTitle = SaturnLibraryService.EscapeLibretroThumbnailTitle(rawClean);
        string? stvAlias = isStv ? SaturnLibraryService.ResolveStvShortnameAlias(item.CodeName, rawClean, item.OriginalTitle) : null;
        string? stvAliasEsc = !string.IsNullOrWhiteSpace(stvAlias) ? SaturnLibraryService.EscapeLibretroThumbnailTitle(stvAlias) : null;
        string rawCode = isStv && !string.IsNullOrWhiteSpace(item.CodeName) ? SaturnLibraryService.EscapeLibretroThumbnailTitle(item.CodeName) : string.Empty;
        if (!string.IsNullOrWhiteSpace(cleanTitle) || !string.IsNullOrWhiteSpace(rawCode) || !string.IsNullOrWhiteSpace(stvAliasEsc))
        {
            foreach (string u in SaturnLibraryService.BuildRegionalBoxArtCandidates(cleanTitle, rawCode, regionTag, isStv, stvAliasEsc))
            {
                if (!candidates.Contains(u, StringComparer.OrdinalIgnoreCase))
                {
                    candidates.Add(u);
                }
            }
        }

        foreach (string url in candidates)
        {
            try
            {
                using var resp = await _http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, ct).ConfigureAwait(false);
                if (!resp.IsSuccessStatusCode) continue;
                byte[] bytes = await resp.Content.ReadAsByteArrayAsync(ct).ConfigureAwait(false);
                if (bytes.Length < 128 || bytes[0] == '<') continue;
                await File.WriteAllBytesAsync(tmpPath, bytes, ct).ConfigureAwait(false);
                File.Move(tmpPath, localPath, overwrite: true);
                return localPath;
            }
            catch
            {
                try { if (File.Exists(tmpPath)) File.Delete(tmpPath); } catch { }
            }
        }
        return null;
    }

    internal async Task<string?> StreamDownloadWithResumeAsync(
        string url,
        string destinationPath,
        long expectedSize,
        IProgress<SgwDownloadProgress>? progress,
        CancellationToken ct)
    {
        bool useRange = true;
        for (int attempt = 0; attempt < 2; attempt++)
        {
            long existingBytes = useRange && File.Exists(destinationPath) ? new FileInfo(destinationPath).Length : 0;
            using var req = new HttpRequestMessage(HttpMethod.Get, url);
            if (existingBytes > 0)
            {
                req.Headers.Range = new RangeHeaderValue(existingBytes, null);
            }

            using var resp = await _http.SendAsync(req, HttpCompletionOption.ResponseHeadersRead, ct).ConfigureAwait(false);
            if (resp.StatusCode == HttpStatusCode.RequestedRangeNotSatisfiable && useRange)
            {
                try { if (File.Exists(destinationPath)) File.Delete(destinationPath); } catch { }
                useRange = false;
                continue;
            }
            resp.EnsureSuccessStatusCode();

            string mediaType = resp.Content.Headers.ContentType?.MediaType ?? string.Empty;
            if (mediaType.Contains("text/html", StringComparison.OrdinalIgnoreCase) ||
                mediaType.Contains("application/json", StringComparison.OrdinalIgnoreCase))
            {
                try { if (File.Exists(destinationPath)) File.Delete(destinationPath); } catch { }
                throw new InvalidOperationException($"Unexpected response type: {mediaType}");
            }

            bool isPartial = resp.StatusCode == HttpStatusCode.PartialContent && existingBytes > 0;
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
        throw new InvalidOperationException("HTTP 416 Range not satisfiable");
    }

    internal static string? ExtractZipSafe(string zipPath, string destDir)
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

    internal static string? Extract7zSafe(string archivePath, string destDir)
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

    internal static string? PickPrimarySaturnDisc(string dir)
    {
        string[] priorityExts = [".m3u", ".chd", ".cue", ".ccd", ".mds", ".iso"];
        var files = Directory.EnumerateFiles(dir, "*.*", new EnumerationOptions
        {
            RecurseSubdirectories = true,
            IgnoreInaccessible = true,
            AttributesToSkip = FileAttributes.System | FileAttributes.Hidden
        }).ToList();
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

    internal async Task<string?> FetchPreferredVariantFormatAsync(string baseHost, int gameId, CancellationToken ct)
    {
        if (gameId <= 0) return null;
        string[] priority = ["chd", "m3u", "cue", "ccd", "mds", "iso", "zip", "7z", "rar"];
        foreach (string host in new[] { string.IsNullOrWhiteSpace(baseHost) ? PrimaryHost : baseHost, PrimaryHost, FallbackHost }.Distinct(StringComparer.OrdinalIgnoreCase))
        {
            try
            {
                using var resp = await _http.GetAsync($"{host}/api/games/{gameId}/download?variants=1", ct).ConfigureAwait(false);
                if (!resp.IsSuccessStatusCode) continue;
                await using var s = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false);
                using var doc = await JsonDocument.ParseAsync(s, cancellationToken: ct).ConfigureAwait(false);
                if (!doc.RootElement.TryGetProperty("variants", out var arr) || arr.ValueKind != JsonValueKind.Array) continue;
                var formats = new List<string>();
                foreach (var v in arr.EnumerateArray())
                {
                    string f = GetString(v, "format");
                    if (!string.IsNullOrWhiteSpace(f)) formats.Add(f);
                }
                foreach (string pref in priority)
                {
                    var match = formats.FirstOrDefault(f => f.Equals(pref, StringComparison.OrdinalIgnoreCase));
                    if (match != null) return match;
                }
                if (formats.Count > 0) return formats[0];
            }
            catch
            {
            }
        }
        return null;
    }

    private static List<string> BuildDownloadUrls(
        string host,
        int gameId,
        int releaseId,
        string directFileUrl,
        bool hasCatalogFile,
        string? preferredFormat)
    {
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var list = new List<string>();
        void Add(string u)
        {
            if (string.IsNullOrWhiteSpace(u)) return;
            string abs = ResolveHostUrl(host, u);
            if (seen.Add(abs)) list.Add(abs);
        }

        if (releaseId > 0) Add($"/dl/{releaseId}");
        if (!string.IsNullOrWhiteSpace(directFileUrl)) Add(directFileUrl);
        if (gameId > 0)
        {
            if (releaseId > 0) Add($"/dl/game/{gameId}");
            if (!string.IsNullOrWhiteSpace(preferredFormat)) Add($"/api/games/{gameId}/download?format={preferredFormat}");
            if (hasCatalogFile || releaseId <= 0) Add($"/api/games/{gameId}/download");
            if (releaseId <= 0) Add($"/dl/game/{gameId}");
            else if (!hasCatalogFile) Add($"/api/games/{gameId}/download");
        }
        return list;
    }

    internal static IEnumerable<string> BuildMirrorCandidates(SgwSaturnItem item, string? preferredFormat = null)
    {
        string baseHost = string.IsNullOrWhiteSpace(item.BaseHost) ? PrimaryHost : item.BaseHost;
        var baseUrls = BuildDownloadUrls(baseHost, item.GameId, item.TranslationReleaseId, item.DirectFileUrl, item.FileExists, preferredFormat);
        foreach (string u in item.CandidateDownloadUrls)
        {
            if (!string.IsNullOrWhiteSpace(u) && !baseUrls.Contains(u, StringComparer.OrdinalIgnoreCase))
            {
                baseUrls.Add(u);
            }
        }
        if (!string.IsNullOrWhiteSpace(item.DownloadUrl) && !baseUrls.Contains(item.DownloadUrl, StringComparer.OrdinalIgnoreCase))
        {
            baseUrls.Add(item.DownloadUrl);
        }

        var yielded = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach (string url in baseUrls)
        {
            if (yielded.Add(url)) yield return url;
            if (url.StartsWith(PrimaryHost, StringComparison.OrdinalIgnoreCase))
            {
                string alt = FallbackHost + url[PrimaryHost.Length..];
                if (yielded.Add(alt)) yield return alt;
            }
            else if (url.StartsWith(FallbackHost, StringComparison.OrdinalIgnoreCase))
            {
                string alt = PrimaryHost + url[FallbackHost.Length..];
                if (yielded.Add(alt)) yield return alt;
            }
        }
    }

    private static (string Author, string TranslationVersion, bool IsStormTeam, bool HasRusMod) ParseModsTranslationInfo(JsonElement item)
    {
        if (item.ValueKind != JsonValueKind.Object || !item.TryGetProperty("mods", out var modsArr) || modsArr.ValueKind != JsonValueKind.Array)
        {
            return (string.Empty, string.Empty, false, false);
        }

        string chosenDesc = string.Empty;
        bool hasRusMod = false;
        foreach (var m in modsArr.EnumerateArray())
        {
            string name = GetString(m, "name");
            string desc = GetString(m, "description");
            if (name.Contains("RUS", StringComparison.OrdinalIgnoreCase)) hasRusMod = true;
            if (string.IsNullOrWhiteSpace(desc)) continue;
            bool isPriority = desc.Contains("Перевод", StringComparison.OrdinalIgnoreCase)
                || desc.Contains("STORM", StringComparison.OrdinalIgnoreCase)
                || name.Contains("RUS", StringComparison.OrdinalIgnoreCase)
                || name.Contains("MOD", StringComparison.OrdinalIgnoreCase);
            if (string.IsNullOrWhiteSpace(chosenDesc) || isPriority)
            {
                chosenDesc = desc;
                if (desc.Contains("STORM", StringComparison.OrdinalIgnoreCase)) break;
            }
        }

        if (string.IsNullOrWhiteSpace(chosenDesc)) return (string.Empty, string.Empty, false, hasRusMod);

        string normalized = s_modPrefixRegex.Replace(chosenDesc.Trim(), string.Empty).Trim();
        var splitMatch = s_dashSplitRegex.Match(normalized);
        string translator = string.Empty;
        string translationVersion = string.Empty;

        if (splitMatch.Success)
        {
            translator = normalized[..splitMatch.Index].Trim();
            string afterDash = normalized[(splitMatch.Index + splitMatch.Length)..].Trim();
            int openIdx = afterDash.IndexOf('(');
            string beforeParen = (openIdx >= 0 ? afterDash[..openIdx] : afterDash).Trim();
            string inParen = string.Empty;
            if (openIdx >= 0)
            {
                int closeIdx = afterDash.IndexOf(')', openIdx + 1);
                if (closeIdx > openIdx) inParen = afterDash[(openIdx + 1)..closeIdx].Trim();
            }

            if (s_dateOnlyRegex.IsMatch(beforeParen) && inParen.Any(char.IsDigit))
                translationVersion = CleanVersionString(inParen);
            else if (!string.IsNullOrWhiteSpace(beforeParen) && !s_dateOnlyRegex.IsMatch(beforeParen))
                translationVersion = CleanVersionString(beforeParen);
            else if (inParen.Any(char.IsDigit))
                translationVersion = CleanVersionString(inParen);
        }
        else
        {
            int openIdx = normalized.IndexOf('(');
            if (openIdx > 0)
            {
                translator = normalized[..openIdx].Trim();
                int closeIdx = normalized.IndexOf(')', openIdx + 1);
                string inParen = closeIdx > openIdx ? normalized[(openIdx + 1)..closeIdx].Trim() : string.Empty;
                if (inParen.Any(char.IsDigit)) translationVersion = CleanVersionString(inParen);
            }
            else
            {
                translator = normalized;
            }
        }

        bool isStorm = translator.Contains("STORM TEAM", StringComparison.OrdinalIgnoreCase)
            || chosenDesc.Contains("STORM TEAM", StringComparison.OrdinalIgnoreCase);
        return (translator, translationVersion, isStorm, hasRusMod || !string.IsNullOrWhiteSpace(translator));
    }

    private static List<string> ExtractRegionsFromTitle(string finalTitle)
    {
        var found = new List<string>();
        if (string.IsNullOrWhiteSpace(finalTitle)) return found;
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach (Match m in s_regionTokenRegex.Matches(finalTitle))
        {
            foreach (string part in m.Groups[1].Value.Split([',', '/'], StringSplitOptions.RemoveEmptyEntries))
            {
                string tok = part.Trim().ToUpperInvariant();
                if (s_knownRegionCodes.Contains(tok))
                {
                    string canonical = SaturnLibraryService.ResolveCanonicalRegion(tok, tok);
                    if (seen.Add(canonical)) found.Add(canonical);
                }
            }
        }
        return found;
    }

    private static string ExtractCodeName(JsonElement obj)
    {
        string direct = GetString(obj, "codeName");
        return !string.IsNullOrWhiteSpace(direct) && direct != "-" ? direct : string.Empty;
    }

    private static string ExtractSerialId(JsonElement obj, string finalTitle)
    {
        string direct = GetString(obj, "serialId");
        if (!string.IsNullOrWhiteSpace(direct) && direct != "-") return direct;
        var m = s_serialSaturnRegex.Match(finalTitle ?? string.Empty);
        return m.Success ? m.Groups[1].Value.ToUpperInvariant() : string.Empty;
    }

    private static string FormatTranslationType(string raw) => (raw ?? string.Empty).Trim().ToUpperInvariant() switch
    {
        "TEXT_AND_TEXTURES" or "TEXT_TEXTURES" => "Текст и текстуры",
        "FULL" => "Полный перевод",
        "TEXT" => "Текст",
        "VOICE" => "Озвучка",
        _ => (raw ?? string.Empty).Trim(),
    };

    private static string StripHtml(string raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return string.Empty;
        string s = s_htmlTagRegex.Replace(raw, " ")
            .Replace("&nbsp;", " ")
            .Replace("&amp;", "&")
            .Replace("&lt;", "<")
            .Replace("&gt;", ">");
        return Regex.Replace(s, @"\s+", " ").Trim();
    }

    private static string GetRawScalarString(JsonElement el, string prop)
    {
        if (el.ValueKind != JsonValueKind.Object || !el.TryGetProperty(prop, out var v)) return string.Empty;
        return v.ValueKind switch
        {
            JsonValueKind.String => v.GetString()?.Trim() ?? string.Empty,
            JsonValueKind.Number => v.GetRawText(),
            _ => string.Empty,
        };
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
        stripped = s_versionTagRegex.Replace(stripped, " ").ToLowerInvariant();
        stripped = Regex.Replace(stripped, @"\biii\b", "3");
        stripped = Regex.Replace(stripped, @"\biv\b", "4");
        stripped = Regex.Replace(stripped, @"\bii\b", "2");
        return s_nonAlnumRegex.Replace(stripped, string.Empty);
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

    internal static bool LooksLikeHtmlResponse(string path)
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

    internal static bool IsZipArchiveMagic(string path)
    {
        try
        {
            byte[] h = new byte[4];
            using var fs = File.OpenRead(path);
            return fs.Read(h, 0, 4) == 4 && h[0] == 0x50 && h[1] == 0x4B && h[2] == 0x03 && h[3] == 0x04;
        }
        catch { return false; }
    }

    internal static bool IsSevenZipMagic(string path)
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
            bool isRus = item.IsTranslationRelease || item.IsRussianTranslation;
            bool isStorm = isRus && (item.IsStormTeam || HasStormTeamMarker(item.TranslationAuthor));
            map[path] = new SgwSaturnInstalledMeta
            {
                FilePath = path,
                GameId = item.GameId,
                ReleaseId = item.TranslationReleaseId,
                Version = item.CleanVersion,
                InternalBuild = item.InternalBuild,
                IsTranslation = isRus,
                IsStormTeam = isStorm,
                Translator = item.TranslationAuthor ?? string.Empty,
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
    internal static string SanitizeFileName(string raw)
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
        if (GetBool(el, "retroachievements", false) || GetBool(el, "hasRetroAchievements", false) || GetBool(el, "hasRa", false)) return true;
        return GetInt(el, "raGameId") > 0;
    }
}
