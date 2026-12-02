using System.IO.Compression;
using System.Net.Http;
using System.Text.Json;
using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;

namespace StormSaturn.Core.Subsystems;

/// <summary>
/// Downloads the official Sega Saturn BIOS/cartridge pack from
/// https://github.com/ReiKatari/STORM_SATURN_TOOLS, extracts it directly into
/// the BIOS directory, and deletes the downloaded archive immediately afterward.
/// </summary>
public static class StormSaturnToolsDownloader
{
    private const string ReleasesLatestApi =
        "https://api.github.com/repos/ReiKatari/STORM_SATURN_TOOLS/releases/latest";
    private const string ReleasesListApi =
        "https://api.github.com/repos/ReiKatari/STORM_SATURN_TOOLS/releases?per_page=5";
    private const string FallbackZipUrl =
        "https://github.com/ReiKatari/STORM_SATURN_TOOLS/releases/download/0.0.1/STORM_SATURN_TOOLS_0.0.1.zip";
    private const long MinValidBiosBytes = 512L * 1024L;

    public sealed record DownloadResult(
        bool Success,
        IReadOnlyList<string> ExtractedFiles,
        string ReleaseTag,
        string? ErrorMessage = null);

    public sealed record DownloadProgress(
        string Stage,
        long DownloadedBytes,
        long TotalBytes);

    public static bool HasMainSaturnBios(string biosDir)
    {
        if (string.IsNullOrWhiteSpace(biosDir) || !Directory.Exists(biosDir)) return false;
        string[] candidates = ["sega_101.bin", "mpr-17933.bin", "saturn_bios.bin"];
        foreach (string name in candidates)
        {
            string p = Path.Combine(biosDir, name);
            if (File.Exists(p) && new FileInfo(p).Length >= MinValidBiosBytes)
            {
                return true;
            }
        }
        return false;
    }

    public static async Task<DownloadResult> DownloadAndInstallAsync(
        string biosDir,
        IProgress<DownloadProgress>? progress = null,
        CancellationToken ct = default)
    {
        Directory.CreateDirectory(biosDir);
        string tempZip = Path.Combine(biosDir, $".storm_saturn_tools_{DateTimeOffset.UtcNow.ToUnixTimeMilliseconds()}.zip");

        try
        {
            using var http = new HttpClient { Timeout = TimeSpan.FromMinutes(3) };
            http.DefaultRequestHeaders.UserAgent.ParseAdd("STORM-SATURN-Windows/1.14.0");
            http.DefaultRequestHeaders.Accept.ParseAdd("application/vnd.github+json");

            progress?.Report(new DownloadProgress("metadata", 0, -1));
            var (tag, assetUrl) = await ResolveLatestZipAssetAsync(http, ct).ConfigureAwait(false);

            using var req = new HttpRequestMessage(HttpMethod.Get, assetUrl);
            req.Headers.Accept.Clear();
            req.Headers.Accept.ParseAdd("application/octet-stream, */*");

            using var resp = await http.SendAsync(req, HttpCompletionOption.ResponseHeadersRead, ct).ConfigureAwait(false);
            if (!resp.IsSuccessStatusCode)
            {
                return new DownloadResult(false, [], tag, $"HTTP {(int)resp.StatusCode}");
            }

            long total = resp.Content.Headers.ContentLength ?? -1L;
            long copied = 0L;
            progress?.Report(new DownloadProgress("downloading", 0, total));

            await using (var netStream = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false))
            await using (var fs = new FileStream(tempZip, FileMode.Create, FileAccess.Write, FileShare.None, 32768, useAsync: true))
            {
                byte[] buf = new byte[32768];
                while (true)
                {
                    int read = await netStream.ReadAsync(buf, ct).ConfigureAwait(false);
                    if (read <= 0) break;
                    await fs.WriteAsync(buf.AsMemory(0, read), ct).ConfigureAwait(false);
                    copied += read;
                    progress?.Report(new DownloadProgress("downloading", copied, total));
                }
            }

            progress?.Report(new DownloadProgress("extracting", copied, total));
            var extracted = ExtractZipAndDeleteArchive(tempZip, biosDir);

            if (NativeSaturnInterop.IsAvailable)
            {
                NativeSaturnInterop.storm_saturn_sync_bios_aliases(biosDir);
            }

            if (extracted.Count == 0 || !HasMainSaturnBios(biosDir))
            {
                return new DownloadResult(false, extracted, tag, "BIOS files missing after extraction");
            }

            return new DownloadResult(true, extracted, tag);
        }
        catch (Exception ex)
        {
            return new DownloadResult(false, [], string.Empty, ex.Message);
        }
        finally
        {
            try
            {
                if (File.Exists(tempZip)) File.Delete(tempZip);
            }
            catch
            {
            }
        }
    }

    public static IReadOnlyList<string> ExtractZipAndDeleteArchive(string zipPath, string targetDir)
    {
        Directory.CreateDirectory(targetDir);
        string fullRoot = Path.GetFullPath(targetDir).TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar)
            + Path.DirectorySeparatorChar;
        var extracted = new List<string>();

        try
        {
            using var archive = ZipFile.OpenRead(zipPath);
            foreach (var entry in archive.Entries)
            {
                string cleanRel = entry.FullName.Replace('\\', Path.DirectorySeparatorChar)
                    .Replace('/', Path.DirectorySeparatorChar)
                    .TrimStart(Path.DirectorySeparatorChar);
                if (string.IsNullOrWhiteSpace(cleanRel)) continue;

                string destFull = Path.GetFullPath(Path.Combine(fullRoot, cleanRel));
                if (!destFull.StartsWith(fullRoot, StringComparison.OrdinalIgnoreCase))
                {
                    throw new InvalidOperationException($"Blocked unsafe zip entry: {entry.FullName}");
                }

                if (string.IsNullOrEmpty(entry.Name))
                {
                    Directory.CreateDirectory(destFull);
                    continue;
                }

                Directory.CreateDirectory(Path.GetDirectoryName(destFull)!);
                entry.ExtractToFile(destFull, overwrite: true);
                extracted.Add(entry.FullName);
            }
        }
        finally
        {
            try
            {
                if (File.Exists(zipPath)) File.Delete(zipPath);
            }
            catch
            {
            }
        }

        return extracted;
    }

    private static async Task<(string Tag, string Url)> ResolveLatestZipAssetAsync(HttpClient http, CancellationToken ct)
    {
        foreach (string apiUrl in new[] { ReleasesLatestApi, ReleasesListApi })
        {
            try
            {
                string json = await http.GetStringAsync(apiUrl, ct).ConfigureAwait(false);
                using var doc = JsonDocument.Parse(json);
                var root = doc.RootElement;
                if (root.ValueKind == JsonValueKind.Array)
                {
                    foreach (var el in root.EnumerateArray())
                    {
                        if (el.TryGetProperty("draft", out var d) && d.ValueKind == JsonValueKind.True) continue;
                        var found = ParseReleaseAsset(el);
                        if (found != null) return found.Value;
                    }
                }
                else if (root.ValueKind == JsonValueKind.Object)
                {
                    var found = ParseReleaseAsset(root);
                    if (found != null) return found.Value;
                }
            }
            catch
            {
            }
        }
        return ("0.0.1", FallbackZipUrl);
    }

    private static (string Tag, string Url)? ParseReleaseAsset(JsonElement releaseObj)
    {
        string tag = releaseObj.TryGetProperty("tag_name", out var tagEl)
            ? (tagEl.GetString() ?? string.Empty).Trim().TrimStart('v', 'V')
            : string.Empty;
        if (!releaseObj.TryGetProperty("assets", out var assetsEl) || assetsEl.ValueKind != JsonValueKind.Array)
            return null;

        string? fallbackUrl = null;
        foreach (var asset in assetsEl.EnumerateArray())
        {
            string name = asset.TryGetProperty("name", out var n) ? (n.GetString() ?? string.Empty).Trim() : string.Empty;
            string url = asset.TryGetProperty("browser_download_url", out var u) ? (u.GetString() ?? string.Empty).Trim() : string.Empty;
            if (!name.EndsWith(".zip", StringComparison.OrdinalIgnoreCase) || string.IsNullOrWhiteSpace(url)) continue;
            if (name.Contains("STORM_SATURN_TOOLS", StringComparison.OrdinalIgnoreCase))
            {
                return (tag, url);
            }
            fallbackUrl ??= url;
        }

        return fallbackUrl != null ? (tag, fallbackUrl) : null;
    }

    public static Task<DownloadResult> DownloadSlangPackAsync(
        IProgress<DownloadProgress>? progress = null,
        CancellationToken ct = default)
        => DownloadShaderPackAsync(isGlsl: false, progress, ct);

    public static Task<DownloadResult> DownloadGlslPackAsync(
        IProgress<DownloadProgress>? progress = null,
        CancellationToken ct = default)
        => DownloadShaderPackAsync(isGlsl: true, progress, ct);

    public static async Task<DownloadResult> DownloadShaderPackAsync(
        bool isGlsl,
        IProgress<DownloadProgress>? progress = null,
        CancellationToken ct = default)
    {
        SaturnPaths.EnsureDirectories();
        string packName = isGlsl ? "shaders_glsl.zip" : "shaders_slang.zip";
        string targetFolder = Path.Combine(SaturnPaths.RetroArchPackDirectory, isGlsl ? "glsl-shaders" : "slang-shaders");
        string tempZip = Path.Combine(SaturnPaths.CacheDirectory, $".{packName}_{DateTimeOffset.UtcNow.ToUnixTimeMilliseconds()}.zip");

        string[] urls = isGlsl
            ? [
                "https://buildbot.libretro.com/assets/frontend/shaders_glsl.zip",
                "https://github.com/libretro/glsl-shaders/archive/refs/heads/master.zip",
              ]
            : [
                "https://buildbot.libretro.com/assets/frontend/shaders_slang.zip",
                "https://github.com/libretro/slang-shaders/archive/refs/heads/master.zip",
              ];

        try
        {
            using var http = new HttpClient { Timeout = TimeSpan.FromMinutes(4) };
            http.DefaultRequestHeaders.UserAgent.ParseAdd("STORM-SATURN-Windows/1.14.0");

            string? lastErr = null;
            foreach (string url in urls)
            {
                ct.ThrowIfCancellationRequested();
                try
                {
                    progress?.Report(new DownloadProgress("downloading", 0, -1));
                    using var resp = await http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, ct).ConfigureAwait(false);
                    if (!resp.IsSuccessStatusCode)
                    {
                        lastErr = $"HTTP {(int)resp.StatusCode}";
                        continue;
                    }

                    long total = resp.Content.Headers.ContentLength ?? -1L;
                    long copied = 0L;
                    progress?.Report(new DownloadProgress("downloading", 0, total));

                    await using (var netStream = await resp.Content.ReadAsStreamAsync(ct).ConfigureAwait(false))
                    await using (var fs = new FileStream(tempZip, FileMode.Create, FileAccess.Write, FileShare.None, 32768, useAsync: true))
                    {
                        byte[] buf = new byte[32768];
                        while (true)
                        {
                            int read = await netStream.ReadAsync(buf, ct).ConfigureAwait(false);
                            if (read <= 0) break;
                            await fs.WriteAsync(buf.AsMemory(0, read), ct).ConfigureAwait(false);
                            copied += read;
                            progress?.Report(new DownloadProgress("downloading", copied, total));
                        }
                    }

                    progress?.Report(new DownloadProgress("extracting", copied, total));
                    if (Directory.Exists(targetFolder))
                    {
                        Directory.Delete(targetFolder, recursive: true);
                    }
                    var extracted = await Task.Run(() => ExtractZipAndDeleteArchive(tempZip, targetFolder), ct).ConfigureAwait(false);
                    if (extracted.Count > 0)
                    {
                        return new DownloadResult(true, extracted, packName);
                    }
                    lastErr = "Empty archive";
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

            return new DownloadResult(false, [], packName, lastErr ?? "Download failed");
        }
        finally
        {
            try
            {
                if (File.Exists(tempZip)) File.Delete(tempZip);
            }
            catch
            {
            }
        }
    }
}
