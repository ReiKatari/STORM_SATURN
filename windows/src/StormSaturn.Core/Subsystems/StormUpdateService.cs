// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Security.Cryptography;
using System.Text.Json;
using System.Text.Json.Serialization;
using System.Text.RegularExpressions;

namespace StormSaturn.Core.Subsystems;

public sealed class SaturnGitHubAsset
{
    [JsonPropertyName("name")] public string Name { get; set; } = string.Empty;
    [JsonPropertyName("browser_download_url")] public string DownloadUrl { get; set; } = string.Empty;
    [JsonPropertyName("size")] public long Size { get; set; }
}

public sealed class SaturnGitHubRelease
{
    [JsonPropertyName("tag_name")] public string TagName { get; set; } = string.Empty;
    [JsonPropertyName("name")] public string Name { get; set; } = string.Empty;
    [JsonPropertyName("body")] public string Body { get; set; } = string.Empty;
    [JsonPropertyName("html_url")] public string HtmlUrl { get; set; } = string.Empty;
    [JsonPropertyName("published_at")] public string PublishedAt { get; set; } = string.Empty;
    [JsonPropertyName("draft")] public bool Draft { get; set; }
    [JsonPropertyName("prerelease")] public bool Prerelease { get; set; }
    [JsonPropertyName("assets")] public List<SaturnGitHubAsset>? Assets { get; set; }
}

public sealed class SaturnMirrorAsset
{
    [JsonPropertyName("name")] public string Name { get; set; } = string.Empty;
    [JsonPropertyName("downloadUrl")] public string DownloadUrl { get; set; } = string.Empty;
    [JsonPropertyName("size")] public long Size { get; set; }
}

public sealed class SaturnMirrorRelease
{
    [JsonPropertyName("version")] public string Version { get; set; } = string.Empty;
    [JsonPropertyName("title")] public string Title { get; set; } = string.Empty;
    [JsonPropertyName("notes")] public string Notes { get; set; } = string.Empty;
    [JsonPropertyName("publishedAt")] public string PublishedAt { get; set; } = string.Empty;
    [JsonPropertyName("isPrerelease")] public bool IsPrerelease { get; set; }
    [JsonPropertyName("assets")] public List<SaturnMirrorAsset>? Assets { get; set; }
}

public sealed class SaturnMirrorRepoBlock
{
    [JsonPropertyName("releases")] public List<SaturnMirrorRelease>? Releases { get; set; }
}

public sealed class SaturnMirrorProgramEntry
{
    [JsonPropertyName("slug")] public string Slug { get; set; } = string.Empty;
    [JsonPropertyName("repo")] public string Repo { get; set; } = string.Empty;
    [JsonPropertyName("releases")] public List<SaturnMirrorRelease>? Releases { get; set; }
}

public sealed class SaturnMirrorReleasesResponse
{
    [JsonPropertyName("success")] public bool Success { get; set; }
    [JsonPropertyName("releases")] public List<SaturnMirrorRelease>? Releases { get; set; }
    [JsonPropertyName("repository")] public SaturnMirrorRepoBlock? Repository { get; set; }
    [JsonPropertyName("program")] public SaturnMirrorProgramEntry? Program { get; set; }
    [JsonPropertyName("programs")] public List<SaturnMirrorProgramEntry>? Programs { get; set; }
    [JsonPropertyName("version")] public string Version { get; set; } = string.Empty;
    [JsonPropertyName("download_url")] public string DownloadUrl { get; set; } = string.Empty;
    [JsonPropertyName("sha256")] public string Sha256 { get; set; } = string.Empty;
    [JsonPropertyName("changelog")] public string Changelog { get; set; } = string.Empty;
    [JsonPropertyName("publishedAt")] public string PublishedAt { get; set; } = string.Empty;
}

[JsonSerializable(typeof(SaturnGitHubRelease))]
[JsonSerializable(typeof(List<SaturnGitHubRelease>))]
[JsonSerializable(typeof(SaturnMirrorProgramEntry))]
[JsonSerializable(typeof(SaturnMirrorReleasesResponse))]
internal partial class StormUpdateJsonContext : JsonSerializerContext
{
}

public sealed record StormUpdateMirrorOption(
    string SourceKey,
    string SourceLabel,
    Version LatestVersion,
    string DownloadUrl,
    string Changelog,
    string? ExpectedSha256,
    string ReleasePageUrl,
    string AssetName,
    long AssetSizeBytes,
    string PublishedAt = ""
);

public sealed record StormUpdateCheckResult(
    bool IsUpdateAvailable,
    Version CurrentVersion,
    Version LatestVersion,
    string DownloadUrl,
    string Changelog,
    string? ExpectedSha256,
    string SourceMirror,
    string ReleasePageUrl = "",
    string AssetName = "",
    long AssetSizeBytes = 0,
    bool CheckSucceeded = false,
    string? ErrorMessage = null,
    StormUpdateMirrorOption? GitHubOption = null,
    StormUpdateMirrorOption? StormOption = null,
    string PublishedAt = ""
);

public sealed record StormUpdateProgress(long DownloadedBytes, long TotalBytes, double SpeedMbPerSec);

/// <summary>
/// Dual-mirror auto-updater for STORM SATURN (GitHub ReiKatari/STORM_SATURN + stormgamesworld.ru).
/// Strips any leading 'v'/'V' version prefix and extracts localized release notes for the active language.
/// </summary>
public sealed class StormUpdateService
{
    public const string GitHubOwner = "ReiKatari";
    public const string GitHubRepo = "STORM_SATURN";
    public const string PrimaryUploadSlug = "storm_saturn";

    private static readonly Regex s_commentLangStartRegex = new(@"<!--\s*lang\s*:\s*([a-zA-Z_-]+)\s*-->", RegexOptions.IgnoreCase | RegexOptions.Compiled);
    private static readonly Regex s_commentLangEndRegex = new(@"<!--\s*/lang\s*-->", RegexOptions.IgnoreCase | RegexOptions.Compiled);
    private static readonly Regex s_htmlCommentLineRegex = new(@"^\s*<!--.*-->\s*$", RegexOptions.Compiled);

    private readonly HttpClient _http;

    public StormUpdateService()
    {
        _http = new HttpClient { Timeout = TimeSpan.FromSeconds(30) };
        _http.DefaultRequestHeaders.UserAgent.ParseAdd("STORM_SATURN-Updater/1.11.0 (Windows; Desktop)");
    }

    public static string StripVersionPrefix(string? raw)
        => string.IsNullOrWhiteSpace(raw) ? "1.11.0" : raw.Trim().TrimStart('v', 'V').Trim();

    public static bool TryParseVersion(string? raw, out Version version)
    {
        version = new Version(0, 0, 0);
        if (string.IsNullOrWhiteSpace(raw)) return false;

        string clean = StripVersionPrefix(raw);
        int dash = clean.IndexOf('-');
        if (dash > 0) clean = clean[..dash];
        int plus = clean.IndexOf('+');
        if (plus > 0) clean = clean[..plus];
        if (clean.Count(c => c == '.') == 1) clean += ".0";

        return Version.TryParse(clean, out version!);
    }

    public async Task<StormUpdateCheckResult> CheckForUpdateAsync(
        Version currentVersion,
        string preferredSource = "storm",
        CancellationToken ct = default)
    {
        var ghTask = CheckGitHubAsync(currentVersion, ct);
        var sgwTask = CheckStormMirrorAsync(currentVersion, ct);
        await Task.WhenAll(ghTask, sgwTask).ConfigureAwait(false);

        var (ghOk, ghBest) = await ghTask.ConfigureAwait(false);
        var (sgwOk, sgwBest) = await sgwTask.ConfigureAwait(false);

        var ghOpt = ghBest == null ? null : new StormUpdateMirrorOption(
            "github", "GitHub", ghBest.LatestVersion, ghBest.DownloadUrl, ghBest.Changelog,
            ghBest.ExpectedSha256, ghBest.ReleasePageUrl, ghBest.AssetName, ghBest.AssetSizeBytes, ghBest.PublishedAt);
        var sgwOpt = sgwBest == null ? null : new StormUpdateMirrorOption(
            "storm", "STORM GAMES WORLD", sgwBest.LatestVersion, sgwBest.DownloadUrl, sgwBest.Changelog,
            sgwBest.ExpectedSha256, sgwBest.ReleasePageUrl, sgwBest.AssetName, sgwBest.AssetSizeBytes, sgwBest.PublishedAt);

        bool preferGh = string.Equals(preferredSource, "github", StringComparison.OrdinalIgnoreCase);
        StormUpdateCheckResult? best = (ghBest, sgwBest) switch
        {
            (not null, not null) when ghBest.LatestVersion == sgwBest.LatestVersion => preferGh ? ghBest : sgwBest,
            (not null, not null) => sgwBest.LatestVersion > ghBest.LatestVersion ? sgwBest : ghBest,
            (not null, null) => ghBest,
            (null, not null) => sgwBest,
            _ => null
        };

        if (best != null && best.LatestVersion > currentVersion)
        {
            return best with { CheckSucceeded = true, GitHubOption = ghOpt, StormOption = sgwOpt };
        }

        if (!ghOk && !sgwOk)
        {
            return new StormUpdateCheckResult(
                false, currentVersion, currentVersion, string.Empty, string.Empty, null, "None",
                CheckSucceeded: false,
                ErrorMessage: "Unable to connect to GitHub Releases or STORM GAMES WORLD mirror.");
        }

        return new StormUpdateCheckResult(
            false, currentVersion, currentVersion, string.Empty, string.Empty, null,
            preferGh ? (ghOk ? "GitHub" : "STORM GAMES WORLD") : (sgwOk ? "STORM GAMES WORLD" : "GitHub"),
            ReleasePageUrl: $"https://github.com/{GitHubOwner}/{GitHubRepo}/releases",
            CheckSucceeded: true,
            GitHubOption: ghOpt,
            StormOption: sgwOpt);
    }

    private async Task<(bool Ok, StormUpdateCheckResult? Best)> CheckGitHubAsync(Version currentVersion, CancellationToken ct)
    {
        try
        {
            using var resp = await _http.GetAsync($"https://api.github.com/repos/{GitHubOwner}/{GitHubRepo}/releases?per_page=8", HttpCompletionOption.ResponseHeadersRead, ct).ConfigureAwait(false);
            if (!resp.IsSuccessStatusCode) return (false, null);

            await using var stream = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false);
            var list = await JsonSerializer.DeserializeAsync(stream, StormUpdateJsonContext.Default.ListSaturnGitHubRelease, ct).ConfigureAwait(false);
            if (list == null) return (true, null);

            StormUpdateCheckResult? best = null;
            foreach (var rel in list.Where(r => !r.Draft && !r.Prerelease))
            {
                if (!TryParseVersion(rel.TagName, out var ver) || ver <= currentVersion) continue;
                var asset = SelectBestWindowsAsset(rel.Assets);
                if (asset == null) continue;
                if (best == null || ver > best.LatestVersion)
                {
                    best = new StormUpdateCheckResult(
                        true, currentVersion, ver, asset.DownloadUrl, rel.Body ?? string.Empty,
                        null, "GitHub", rel.HtmlUrl, asset.Name, asset.Size, true,
                        PublishedAt: rel.PublishedAt);
                }
            }
            return (true, best);
        }
        catch (OperationCanceledException) { throw; }
        catch { return (false, null); }
    }

    private async Task<(bool Ok, StormUpdateCheckResult? Best)> CheckStormMirrorAsync(Version currentVersion, CancellationToken ct)
    {
        string[] hosts = ["https://stormgamesworld.ru", "https://storm-games.world"];
        string[] pathTemplates =
        [
            $"/api/programs/releases?repo={PrimaryUploadSlug}",
            $"/api/programs/releases?repo={GitHubRepo}",
            $"/api/programs?repo={GitHubRepo}",
            $"/api/programs?repo={PrimaryUploadSlug}",
        ];

        bool ok = false;
        StormUpdateCheckResult? best = null;
        foreach (string host in hosts)
        {
            foreach (string path in pathTemplates)
            {
                try
                {
                    string url = host + path;
                    using var resp = await _http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, ct).ConfigureAwait(false);
                    if (!resp.IsSuccessStatusCode) continue;
                    ok = true;

                    await using var stream = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false);
                    var data = await JsonSerializer.DeserializeAsync(stream, StormUpdateJsonContext.Default.SaturnMirrorReleasesResponse, ct).ConfigureAwait(false);
                    if (data == null) continue;

                    var matchedProg = data.Programs?.FirstOrDefault(p =>
                        string.Equals(p.Slug, PrimaryUploadSlug, StringComparison.OrdinalIgnoreCase) ||
                        string.Equals(p.Repo, GitHubRepo, StringComparison.OrdinalIgnoreCase) ||
                        string.Equals(p.Slug, GitHubRepo, StringComparison.OrdinalIgnoreCase)) ?? data.Programs?.FirstOrDefault();

                    var releases = data.Repository?.Releases
                        ?? data.Program?.Releases
                        ?? matchedProg?.Releases
                        ?? data.Releases;

                    if (releases != null)
                    {
                        foreach (var item in releases.Where(r => !r.IsPrerelease))
                        {
                            if (!TryParseVersion(item.Version, out var ver) || ver <= currentVersion) continue;
                            var assets = (item.Assets ?? []).Select(a => new SaturnGitHubAsset
                            {
                                Name = a.Name,
                                DownloadUrl = NormalizeUrl(a.DownloadUrl, a.Name, host),
                                Size = a.Size
                            }).ToList();

                            var asset = SelectBestWindowsAsset(assets) ?? new SaturnGitHubAsset
                            {
                                Name = $"{GitHubRepo}_{ver}_Setup.exe",
                                DownloadUrl = $"{host}/uploads/programs/{PrimaryUploadSlug}/{GitHubRepo}_{ver}_Setup.exe"
                            };

                            if (best == null || ver > best.LatestVersion)
                            {
                                best = new StormUpdateCheckResult(
                                    true, currentVersion, ver, asset.DownloadUrl, item.Notes ?? string.Empty,
                                    null, "STORM GAMES WORLD", $"{host}/programs?repo={PrimaryUploadSlug}", asset.Name, asset.Size, true,
                                    PublishedAt: item.PublishedAt);
                            }
                        }
                    }
                    else if (TryParseVersion(data.Version, out var directVer) && directVer > currentVersion && !string.IsNullOrWhiteSpace(data.DownloadUrl))
                    {
                        string dl = NormalizeUrl(data.DownloadUrl, $"{GitHubRepo}_{directVer}_Setup.exe", host);
                        if (best == null || directVer > best.LatestVersion)
                        {
                            best = new StormUpdateCheckResult(
                                true, currentVersion, directVer, dl, data.Changelog ?? string.Empty,
                                string.IsNullOrWhiteSpace(data.Sha256) ? null : data.Sha256,
                                "STORM GAMES WORLD", $"{host}/programs?repo={PrimaryUploadSlug}",
                                $"{GitHubRepo}_{directVer}_Setup.exe", 0, true,
                                PublishedAt: data.PublishedAt);
                        }
                    }

                    if (best != null) return (ok, best);
                }
                catch (OperationCanceledException) { throw; }
                catch { }
            }
        }
        return (ok, best);
    }

    public async Task<bool> DownloadAndVerifyAsync(
        string downloadUrl,
        string destinationPath,
        string? expectedSha256 = null,
        IProgress<StormUpdateProgress>? progress = null,
        CancellationToken ct = default)
    {
        if (string.IsNullOrWhiteSpace(downloadUrl)) return false;
        Directory.CreateDirectory(Path.GetDirectoryName(destinationPath) ?? Path.GetTempPath());
        string tmpPath = destinationPath + ".tmp";

        try
        {
            using var resp = await _http.GetAsync(downloadUrl, HttpCompletionOption.ResponseHeadersRead, ct).ConfigureAwait(false);
            if (!resp.IsSuccessStatusCode) return false;

            long total = resp.Content.Headers.ContentLength ?? -1L;
            await using var inStream = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false);
            await using (var outStream = new FileStream(tmpPath, FileMode.Create, FileAccess.Write, FileShare.None))
            {
                var buf = new byte[81920];
                long readTotal = 0;
                long lastBytes = 0;
                long lastTicks = Environment.TickCount64;
                double ema = 0;
                int read;
                while ((read = await inStream.ReadAsync(buf, ct).ConfigureAwait(false)) > 0)
                {
                    await outStream.WriteAsync(buf.AsMemory(0, read), ct).ConfigureAwait(false);
                    readTotal += read;
                    long now = Environment.TickCount64;
                    long dt = now - lastTicks;
                    if (dt >= 250 || (total > 0 && readTotal >= total))
                    {
                        if (dt > 0)
                        {
                            double inst = ((readTotal - lastBytes) / (1024.0 * 1024.0)) / (dt / 1000.0);
                            ema = ema <= 0.01 ? inst : (ema * 0.65 + inst * 0.35);
                            lastTicks = now;
                            lastBytes = readTotal;
                        }
                        progress?.Report(new StormUpdateProgress(readTotal, total, ema));
                    }
                }
                await outStream.FlushAsync(ct).ConfigureAwait(false);
            }

            if (!VerifyMagic(tmpPath))
            {
                File.Delete(tmpPath);
                return false;
            }

            if (!string.IsNullOrWhiteSpace(expectedSha256))
            {
                using var sha = SHA256.Create();
                await using var fs = File.OpenRead(tmpPath);
                string hex = Convert.ToHexString(await sha.ComputeHashAsync(fs, ct).ConfigureAwait(false));
                if (!string.Equals(hex, expectedSha256, StringComparison.OrdinalIgnoreCase))
                {
                    File.Delete(tmpPath);
                    return false;
                }
            }

            File.Move(tmpPath, destinationPath, overwrite: true);
            return true;
        }
        catch
        {
            try { if (File.Exists(tmpPath)) File.Delete(tmpPath); } catch { }
            return false;
        }
    }

    /// <summary>
    /// Filters multi-language release changelog by active app language (## Русский, ## English, ## Deutsch, etc.).
    /// </summary>
    public static string SelectLocalizedReleaseNotes(string raw, string activeLangCode)
    {
        if (string.IsNullOrWhiteSpace(raw)) return string.Empty;
        string[] lines = raw.Replace("\r\n", "\n").Split('\n');

        var markerSections = new Dictionary<string, List<string>>(StringComparer.OrdinalIgnoreCase);
        string? activeMarker = null;
        foreach (string line in lines)
        {
            var m = s_commentLangStartRegex.Match(line);
            if (m.Success)
            {
                activeMarker = NormalizeLang(m.Groups[1].Value);
                if (!markerSections.TryGetValue(activeMarker, out var lst))
                {
                    lst = [];
                    markerSections[activeMarker] = lst;
                }
                if (s_commentLangEndRegex.IsMatch(line)) activeMarker = null;
                continue;
            }
            if (s_commentLangEndRegex.IsMatch(line))
            {
                activeMarker = null;
                continue;
            }
            if (activeMarker != null && !s_htmlCommentLineRegex.IsMatch(line))
            {
                markerSections[activeMarker].Add(line);
            }
        }

        var headingSections = new Dictionary<string, List<string>>(StringComparer.OrdinalIgnoreCase);
        if (markerSections.Count < 2)
        {
            string? activeHeading = null;
            foreach (string line in lines)
            {
                string trimmed = line.Trim();
                if (trimmed.StartsWith("## ", StringComparison.Ordinal) || trimmed.StartsWith("### ", StringComparison.Ordinal))
                {
                    string? detected = MatchHeading(trimmed);
                    if (detected != null)
                    {
                        activeHeading = detected;
                        if (!headingSections.ContainsKey(detected)) headingSections[detected] = [];
                        continue;
                    }
                }
                if (activeHeading != null && !s_htmlCommentLineRegex.IsMatch(line))
                {
                    headingSections[activeHeading].Add(line);
                }
            }
        }

        var dict = markerSections.Count >= 2 ? markerSections : headingSections;
        if (dict.Count == 0) return raw.Replace('\u2014', '-').Replace('\u2013', '-').Trim();

        string lang = NormalizeLang(activeLangCode);
        if (dict.TryGetValue(lang, out var chosen) && chosen.Count > 0)
            return string.Join('\n', chosen).Replace('\u2014', '-').Replace('\u2013', '-').Trim();
        if (dict.TryGetValue("en", out var en) && en.Count > 0)
            return string.Join('\n', en).Replace('\u2014', '-').Replace('\u2013', '-').Trim();
        if (dict.TryGetValue("ru", out var ru) && ru.Count > 0)
            return string.Join('\n', ru).Replace('\u2014', '-').Replace('\u2013', '-').Trim();

        return string.Join('\n', dict.Values.First()).Replace('\u2014', '-').Replace('\u2013', '-').Trim();
    }

    private static string NormalizeLang(string code)
    {
        string c = (code ?? "en").Trim().ToLowerInvariant().Replace('_', '-');
        if (c.StartsWith("zh")) return "zh";
        if (c.StartsWith("pt")) return "pt";
        if (c == "in") return "id";
        int dash = c.IndexOf('-');
        return dash > 0 ? c[..dash] : c;
    }

    private static string? MatchHeading(string raw)
    {
        string h = raw.TrimStart('#').Trim().ToLowerInvariant();
        if (h == "ru" || h.Contains("русский") || h.Contains("russian")) return "ru";
        if (h == "en" || h.Contains("english")) return "en";
        if (h == "de" || h.Contains("deutsch") || h.Contains("german")) return "de";
        if (h == "es" || h.Contains("español") || h.Contains("espanol") || h.Contains("spanish")) return "es";
        if (h == "fr" || h.Contains("français") || h.Contains("francais") || h.Contains("french")) return "fr";
        if (h == "id" || h.Contains("bahasa indonesia") || h.Contains("indonesian")) return "id";
        if (h == "it" || h.Contains("italiano") || h.Contains("italian")) return "it";
        if (h == "ja" || h.Contains("日本語") || h.Contains("japanese")) return "ja";
        if (h == "pt" || h.Contains("português") || h.Contains("portugues") || h.Contains("portuguese")) return "pt";
        if (h == "zh" || h.Contains("简体中文") || h.Contains("中文") || h.Contains("chinese")) return "zh";
        return null;
    }

    private static SaturnGitHubAsset? SelectBestWindowsAsset(IReadOnlyList<SaturnGitHubAsset>? assets)
    {
        if (assets == null || assets.Count == 0) return null;
        var win = assets.Where(a => !string.IsNullOrWhiteSpace(a.Name) && !a.Name.EndsWith(".apk", StringComparison.OrdinalIgnoreCase)).ToList();
        return win.FirstOrDefault(a => a.Name.Contains("setup", StringComparison.OrdinalIgnoreCase) && a.Name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
            ?? win.FirstOrDefault(a => a.Name.Contains("windows", StringComparison.OrdinalIgnoreCase) && a.Name.EndsWith(".zip", StringComparison.OrdinalIgnoreCase))
            ?? win.FirstOrDefault(a => a.Name.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
            ?? win.FirstOrDefault(a => a.Name.EndsWith(".zip", StringComparison.OrdinalIgnoreCase));
    }

    private static string NormalizeUrl(string raw, string name, string host)
    {
        string t = (raw ?? string.Empty).Trim();
        if (string.IsNullOrEmpty(t)) return $"{host}/uploads/programs/{PrimaryUploadSlug}/{name}";
        if (t.StartsWith("http://", StringComparison.OrdinalIgnoreCase) || t.StartsWith("https://", StringComparison.OrdinalIgnoreCase)) return t;
        if (t.StartsWith('/')) return host + t;
        return t.Contains('/') ? $"{host}/{t}" : $"{host}/uploads/programs/{PrimaryUploadSlug}/{t}";
    }

    private static bool VerifyMagic(string path)
    {
        try
        {
            byte[] h = new byte[4];
            using var fs = File.OpenRead(path);
            int r = fs.Read(h, 0, 4);
            if (r < 2) return false;
            if (h[0] == 0x4D && h[1] == 0x5A) return true; // MZ
            return r >= 4 && h[0] == 0x50 && h[1] == 0x4B && h[2] == 0x03 && h[3] == 0x04; // PK
        }
        catch { return false; }
    }
}
