// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Text;
using System.Text.Json;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Engine;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;

namespace StormSaturn.Core.Subsystems;

public sealed record RaAchievementInfo(
    int Id,
    string Title,
    string Description,
    int Points,
    string BadgeUrl,
    string Type,
    bool Unlocked,
    bool UnlockedHardcore,
    string MemAddr = "",
    int Flags = 3
);

public sealed record RaLeaderboardInfo(
    int Id,
    string Title,
    string Description,
    string Format,
    string Mem = "",
    bool LowerIsBetter = false,
    bool Hidden = false
);

public sealed record RaGameSessionInfo(
    int GameId,
    string GameTitle,
    string GameIconUrl,
    string BoxArtUrl,
    IReadOnlyList<RaAchievementInfo> Achievements,
    IReadOnlyList<RaLeaderboardInfo> Leaderboards,
    string RichPresencePatch = "",
    string GameHash = ""
)
{
    public int TotalCount => Achievements.Count;
    public int UnlockedCount => Achievements.Count(a => a.Unlocked || a.UnlockedHardcore);
    public int EarnedPoints => Achievements.Where(a => a.Unlocked || a.UnlockedHardcore).Sum(a => a.Points);
    public int TotalPoints => Achievements.Sum(a => a.Points);
    public int CompletionPercent => TotalCount > 0 ? (UnlockedCount * 100) / TotalCount : 0;
}

/// <summary>
/// RetroAchievements service wired to native rcheevos 12.5.0 (RC_CONSOLE_SATURN = 39),
/// compliant 3-segment User-Agent, HTTPS POST only, DPAPI encrypted token, Hardcore Gatekeeper,
/// Rich Presence, Leaderboards, and persistent offline submission queue with "Success": true verification.
/// </summary>
public sealed class RetroAchievementsService
{
    private const string RaDoRequestUrl = "https://retroachievements.org/dorequest.php";

    private readonly HttpClient _httpClient;
    private readonly List<RetroAchievementsQueueItem> _offlineQueue = [];
    private readonly object _lock = new();
    private static volatile string s_activeCoreSegment = "storm_saturn_core/1.13.0";

    public string Username { get; set; } = string.Empty;
    public string Token { get; set; } = string.Empty;
    public bool IsHardcoreMode { get; set; }
    public bool IsRichPresenceEnabled { get; set; } = true;
    public int Points { get; set; }
    public int SoftcorePoints { get; set; }
    public int Rank { get; set; }
    public string AvatarUrl { get; set; } = string.Empty;
    public string Motto { get; set; } = string.Empty;

    public bool IsLoggedIn => !string.IsNullOrWhiteSpace(Username) && !string.IsNullOrWhiteSpace(Token);
    public string ActiveGameHash { get; private set; } = string.Empty;
    public RaGameSessionInfo? ActiveSession { get; private set; }
    public string LastStatusMessage { get; private set; } = string.Empty;
    public bool IsEnabled { get; set; } = true;
    public bool UnofficialEnabled { get; set; } = false;
    public bool EncoreEnabled { get; set; } = false;
    public bool NotificationsEnabled { get; set; } = true;
    public bool LeaderboardsEnabled { get; set; } = true;
    public bool ShowLeaderboardPopups { get; set; } = true;
    public int PendingOfflineCount { get { lock (_lock) return _offlineQueue.Count; } }

    public RetroAchievementsService(HttpClient? httpClient = null)
    {
        _httpClient = httpClient ?? new HttpClient { Timeout = TimeSpan.FromSeconds(15) };
        RefreshDefaultUserAgent();
        LoadOfflineQueue();
    }

    public void SetActiveCore(SaturnCoreId coreId)
    {
        string next = SaturnCoreCatalog.GetUserAgentSegment(coreId);
        if (!string.Equals(s_activeCoreSegment, next, StringComparison.Ordinal))
        {
            s_activeCoreSegment = next;
            RefreshDefaultUserAgent();
        }
    }

    public static string BuildUserAgent(string? coreOverride = null)
    {
        string appVer = LocalizationService.AppVersion.Trim().TrimStart('v', 'V');
        var osVer = Environment.OSVersion.Version;
        string coreSeg = string.IsNullOrWhiteSpace(coreOverride) ? s_activeCoreSegment : coreOverride.Trim();
        return $"STORM_SATURN/{appVer} (Windows {osVer.Major}.{osVer.Minor}) {coreSeg}";
    }

    private void RefreshDefaultUserAgent()
    {
        try
        {
            _httpClient.DefaultRequestHeaders.UserAgent.Clear();
            _httpClient.DefaultRequestHeaders.UserAgent.ParseAdd(BuildUserAgent());
        }
        catch
        {
        }
    }

    private async Task<HttpResponseMessage> SendRaPostAsync(string url, string postBody, CancellationToken ct)
    {
        // Enforce HTTPS POST only for all RetroAchievements API calls
        string safeUrl = url.StartsWith("http://", StringComparison.OrdinalIgnoreCase)
            ? "https://" + url[7..]
            : (string.IsNullOrWhiteSpace(url) ? RaDoRequestUrl : url);

        using var req = new HttpRequestMessage(HttpMethod.Post, safeUrl);
        req.Headers.UserAgent.Clear();
        req.Headers.UserAgent.ParseAdd(BuildUserAgent());
        req.Content = new StringContent(postBody ?? string.Empty, Encoding.UTF8, "application/x-www-form-urlencoded");
        return await _httpClient.SendAsync(req, ct).ConfigureAwait(false);
    }

    public void Logout()
    {
        Username = string.Empty;
        Token = string.Empty;
        Points = 0;
        SoftcorePoints = 0;
        Rank = 0;
        AvatarUrl = string.Empty;
        Motto = string.Empty;
        ActiveSession = null;
        LastStatusMessage = "Signed out of RetroAchievements.";
    }

    public bool IsFeatureAllowedInCurrentMode(string featureName)
    {
        if (!IsHardcoreMode) return true;
        return featureName.ToLowerInvariant() switch
        {
            "loadstate" or "savestate_load" or "quickload" or "quickresume" => false,
            "rewind" => false,
            "cheat" or "cheats" => false,
            "ramfinder" or "memwrite" or "write_memory" => false,
            "overclock" => false,
            "slowdown" or "frameadvance" or "stepframe" => false,
            "savestate" or "quicksave" => true,
            "fastforward" => true,
            _ => true,
        };
    }

    public string ComputeDiscHash(string discPath)
    {
        string hash = NativeSaturnInterop.ComputeRaHash(discPath);
        if (!string.IsNullOrWhiteSpace(hash)) ActiveGameHash = hash;
        return hash;
    }

    public async Task<(bool Success, string Message)> LoginAsync(string username, string password, CancellationToken ct = default)
    {
        if (string.IsNullOrWhiteSpace(username) || string.IsNullOrWhiteSpace(password))
        {
            return (false, "Enter your RetroAchievements username and password.");
        }

        string user = username.Trim();
        try
        {
            if (!NativeSaturnInterop.BuildLoginRequest(user, password, string.Empty, out string url, out string postBody))
            {
                url = RaDoRequestUrl;
                postBody = $"r=login2&u={Uri.EscapeDataString(user)}&p={Uri.EscapeDataString(password)}";
            }

            using var resp = await SendRaPostAsync(url, postBody, ct).ConfigureAwait(false);
            string body = await resp.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
            using var doc = JsonDocument.Parse(body);
            var root = doc.RootElement;
            if (IsRaJsonSuccess(body, out _))
            {
                Username = root.TryGetProperty("User", out var uProp) ? (uProp.GetString() ?? user) : user;
                Token = root.TryGetProperty("Token", out var tProp) ? (tProp.GetString() ?? string.Empty) : string.Empty;
                Points = ReadInt(root, "Score");
                SoftcorePoints = ReadInt(root, "SoftcoreScore");
                Rank = ReadInt(root, "Rank");
                Motto = root.TryGetProperty("Motto", out var mProp) ? (mProp.GetString() ?? string.Empty) : string.Empty;
                AvatarUrl = $"https://media.retroachievements.org/UserPic/{Uri.EscapeDataString(Username)}.png";
                LastStatusMessage = $"{Username} | Hardcore: {Points} pts | Softcore: {SoftcorePoints} pts";
                _ = FlushOfflineQueueAsync(ct);
                return (true, LastStatusMessage);
            }

            string err = root.TryGetProperty("Error", out var eProp) ? (eProp.GetString() ?? "Login failed") : "Invalid credentials";
            LastStatusMessage = err;
            return (false, err);
        }
        catch (Exception ex)
        {
            LastStatusMessage = $"RA network error: {ex.Message}";
            return (false, LastStatusMessage);
        }
    }

    public async Task<(bool Ok, int LatencyMs, string Details)> TestConnectionAsync(CancellationToken ct = default)
    {
        var sw = System.Diagnostics.Stopwatch.StartNew();
        try
        {
            if (IsLoggedIn)
            {
                if (!NativeSaturnInterop.BuildLoginRequest(Username, string.Empty, Token, out string url, out string postBody))
                {
                    url = RaDoRequestUrl;
                    postBody = $"r=login2&u={Uri.EscapeDataString(Username)}&t={Uri.EscapeDataString(Token)}";
                }
                using var resp = await SendRaPostAsync(url, postBody, ct).ConfigureAwait(false);
                sw.Stop();
                string body = await resp.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
                if (IsRaJsonSuccess(body, out _))
                {
                    using var doc = JsonDocument.Parse(body);
                    Points = ReadInt(doc.RootElement, "Score");
                    SoftcorePoints = ReadInt(doc.RootElement, "SoftcoreScore");
                    Rank = ReadInt(doc.RootElement, "Rank");
                    return (true, (int)sw.ElapsedMilliseconds, $"OK ({sw.ElapsedMilliseconds} ms) - {Username} | Hardcore: {Points} | Softcore: {SoftcorePoints}");
                }
                return (false, (int)sw.ElapsedMilliseconds, $"Token rejected ({sw.ElapsedMilliseconds} ms)");
            }

            using var pingResp = await SendRaPostAsync(RaDoRequestUrl, "r=gameid&m=00000000000000000000000000000000", ct).ConfigureAwait(false);
            sw.Stop();
            return (pingResp.IsSuccessStatusCode, (int)sw.ElapsedMilliseconds,
                pingResp.IsSuccessStatusCode
                    ? $"Server reachable ({sw.ElapsedMilliseconds} ms)"
                    : $"HTTP {(int)pingResp.StatusCode} ({sw.ElapsedMilliseconds} ms)");
        }
        catch (Exception ex)
        {
            sw.Stop();
            return (false, (int)sw.ElapsedMilliseconds, $"Error: {ex.Message}");
        }
    }

    public async Task<bool> RefreshProfileAsync(CancellationToken ct = default)
    {
        if (!IsLoggedIn) return false;
        try
        {
            if (!NativeSaturnInterop.BuildLoginRequest(Username, string.Empty, Token, out string url, out string postBody))
            {
                url = RaDoRequestUrl;
                postBody = $"r=login2&u={Uri.EscapeDataString(Username)}&t={Uri.EscapeDataString(Token)}";
            }
            using var resp = await SendRaPostAsync(url, postBody, ct).ConfigureAwait(false);
            string body = await resp.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
            if (IsRaJsonSuccess(body, out _))
            {
                using var doc = JsonDocument.Parse(body);
                var root = doc.RootElement;
                Points = ReadInt(root, "Score");
                SoftcorePoints = ReadInt(root, "SoftcoreScore");
                Rank = ReadInt(root, "Rank");
                Motto = root.TryGetProperty("Motto", out var mProp) ? (mProp.GetString() ?? string.Empty) : string.Empty;
                AvatarUrl = $"https://media.retroachievements.org/UserPic/{Uri.EscapeDataString(Username)}.png";
                LastStatusMessage = $"{Username} ({Points} pts)";
                return true;
            }
        }
        catch
        {
        }
        return false;
    }

    public async Task<RaGameSessionInfo?> FetchGameSessionAsync(string raHash, CancellationToken ct = default)
    {
        ActiveGameHash = raHash ?? string.Empty;
        if (!IsLoggedIn || string.IsNullOrWhiteSpace(ActiveGameHash)) return null;

        try
        {
            string idPost = $"r=gameid&m={Uri.EscapeDataString(ActiveGameHash)}";
            using var idResp = await SendRaPostAsync(RaDoRequestUrl, idPost, ct).ConfigureAwait(false);
            string idJson = await idResp.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
            using var idDoc = JsonDocument.Parse(idJson);
            int gameId = ReadInt(idDoc.RootElement, "GameID");
            if (gameId <= 0) return null;

            string patchPost = $"r=patch&u={Uri.EscapeDataString(Username)}&t={Uri.EscapeDataString(Token)}&g={gameId}";
            using var pResp = await SendRaPostAsync(RaDoRequestUrl, patchPost, ct).ConfigureAwait(false);
            string pJson = await pResp.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
            using var pDoc = JsonDocument.Parse(pJson);
            if (!pDoc.RootElement.TryGetProperty("PatchData", out var patchData)) return null;

            string title = patchData.TryGetProperty("Title", out var tEl) ? (tEl.GetString() ?? $"Game #{gameId}") : $"Game #{gameId}";
            string iconName = patchData.TryGetProperty("ImageIcon", out var iEl) ? (iEl.GetString() ?? string.Empty) : string.Empty;
            string gameIconUrl = string.IsNullOrWhiteSpace(iconName) ? string.Empty : $"https://media.retroachievements.org{iconName}";
            string boxArtName = patchData.TryGetProperty("ImageBoxArt", out var baEl) ? (baEl.GetString() ?? string.Empty) : string.Empty;
            string boxArtUrl = string.IsNullOrWhiteSpace(boxArtName) ? gameIconUrl : $"https://media.retroachievements.org{boxArtName}";
            string richPresencePatch = patchData.TryGetProperty("RichPresencePatch", out var rpEl) ? (rpEl.GetString() ?? string.Empty) : string.Empty;

            var casualUnlocks = await FetchUnlocksSetAsync(gameId, hardcore: false, ct).ConfigureAwait(false);
            var hardUnlocks = await FetchUnlocksSetAsync(gameId, hardcore: true, ct).ConfigureAwait(false);

            var list = new List<RaAchievementInfo>();
            if (patchData.TryGetProperty("Achievements", out var arr) && arr.ValueKind == JsonValueKind.Array)
            {
                foreach (var a in arr.EnumerateArray())
                {
                    int id = ReadInt(a, "ID");
                    string aTitle = a.TryGetProperty("Title", out var at) ? (at.GetString() ?? string.Empty) : string.Empty;
                    string desc = a.TryGetProperty("Description", out var ad) ? (ad.GetString() ?? string.Empty) : string.Empty;
                    int pts = ReadInt(a, "Points");
                    string badge = a.TryGetProperty("BadgeName", out var ab) ? (ab.GetString() ?? string.Empty) : string.Empty;
                    string type = a.TryGetProperty("Type", out var atyp) ? (atyp.GetString() ?? string.Empty) : string.Empty;
                    string memAddr = a.TryGetProperty("MemAddr", out var amem) ? (amem.GetString() ?? string.Empty) : string.Empty;
                    int flags = a.TryGetProperty("Flags", out _) ? ReadInt(a, "Flags") : 3;
                    bool isCasual = casualUnlocks.Contains(id);
                    bool isHard = hardUnlocks.Contains(id);
                    string badgeUrl = string.IsNullOrWhiteSpace(badge)
                        ? string.Empty
                        : $"https://media.retroachievements.org/Badge/{badge}{(isCasual || isHard ? "" : "_lock")}.png";
                    list.Add(new RaAchievementInfo(id, aTitle, desc, pts, badgeUrl, type, isCasual, isHard, memAddr, flags));
                }
            }

            var lbs = new List<RaLeaderboardInfo>();
            if (patchData.TryGetProperty("Leaderboards", out var lbArr) && lbArr.ValueKind == JsonValueKind.Array)
            {
                foreach (var lb in lbArr.EnumerateArray())
                {
                    bool lowerIsBetter = lb.TryGetProperty("LowerIsBetter", out var libEl) &&
                                         (libEl.ValueKind == JsonValueKind.True || (libEl.ValueKind == JsonValueKind.Number && libEl.GetInt32() != 0));
                    bool hidden = lb.TryGetProperty("Hidden", out var hidEl) &&
                                  (hidEl.ValueKind == JsonValueKind.True || (hidEl.ValueKind == JsonValueKind.Number && hidEl.GetInt32() != 0));
                    lbs.Add(new RaLeaderboardInfo(
                        ReadInt(lb, "ID"),
                        lb.TryGetProperty("Title", out var lbt) ? (lbt.GetString() ?? string.Empty) : string.Empty,
                        lb.TryGetProperty("Description", out var lbd) ? (lbd.GetString() ?? string.Empty) : string.Empty,
                        lb.TryGetProperty("Format", out var lbf) ? (lbf.GetString() ?? "VALUE") : "VALUE",
                        lb.TryGetProperty("Mem", out var lbm) ? (lbm.GetString() ?? string.Empty) : string.Empty,
                        lowerIsBetter,
                        hidden));
                }
            }

            var session = new RaGameSessionInfo(gameId, title, gameIconUrl, boxArtUrl, list, lbs, richPresencePatch, ActiveGameHash);
            ActiveSession = session;
            return session;
        }
        catch
        {
            return null;
        }
    }

    private async Task<HashSet<int>> FetchUnlocksSetAsync(int gameId, bool hardcore, CancellationToken ct)
    {
        var set = new HashSet<int>();
        try
        {
            string post = $"r=unlocks&u={Uri.EscapeDataString(Username)}&t={Uri.EscapeDataString(Token)}&g={gameId}&h={(hardcore ? 1 : 0)}";
            using var resp = await SendRaPostAsync(RaDoRequestUrl, post, ct).ConfigureAwait(false);
            string body = await resp.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
            using var doc = JsonDocument.Parse(body);
            if (doc.RootElement.TryGetProperty("UserUnlocks", out var arr) && arr.ValueKind == JsonValueKind.Array)
            {
                foreach (var el in arr.EnumerateArray())
                {
                    if (el.TryGetInt32(out int id)) set.Add(id);
                }
            }
        }
        catch
        {
        }
        return set;
    }

    public async Task<bool> StartSessionAsync(int gameId, string gameHash, bool hardcore, CancellationToken ct = default)
    {
        if (!IsLoggedIn || gameId <= 0) return false;
        try
        {
            if (!NativeSaturnInterop.BuildStartSessionRequest(Username, Token, (uint)gameId, gameHash ?? string.Empty, hardcore, out string url, out string postBody))
            {
                url = RaDoRequestUrl;
                postBody = $"r=startsession&u={Uri.EscapeDataString(Username)}&t={Uri.EscapeDataString(Token)}&g={gameId}&h={(hardcore ? 1 : 0)}&m={Uri.EscapeDataString(gameHash ?? string.Empty)}";
            }
            using var resp = await SendRaPostAsync(url, postBody, ct).ConfigureAwait(false);
            if (resp.IsSuccessStatusCode)
            {
                string body = await resp.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
                if (IsRaJsonSuccess(body, out _))
                {
                    _ = FlushOfflineQueueAsync(ct);
                    return true;
                }
            }
        }
        catch
        {
        }
        return false;
    }

    public async Task<bool> SendPingAsync(int gameId, string gameHash, string richPresence, bool hardcore, CancellationToken ct = default)
    {
        if (!IsLoggedIn || gameId <= 0) return false;
        try
        {
            if (!NativeSaturnInterop.BuildPingRequest(Username, Token, (uint)gameId, richPresence ?? string.Empty, gameHash ?? string.Empty, hardcore, out string url, out string postBody))
            {
                url = RaDoRequestUrl;
                postBody = $"r=ping&u={Uri.EscapeDataString(Username)}&t={Uri.EscapeDataString(Token)}&g={gameId}&m={Uri.EscapeDataString(richPresence ?? string.Empty)}&h={(hardcore ? 1 : 0)}&x={Uri.EscapeDataString(gameHash ?? string.Empty)}";
            }
            using var resp = await SendRaPostAsync(url, postBody, ct).ConfigureAwait(false);
            if (resp.IsSuccessStatusCode)
            {
                string body = await resp.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
                if (IsRaJsonSuccess(body, out _))
                {
                    if (PendingOfflineCount > 0) _ = FlushOfflineQueueAsync(ct);
                    return true;
                }
            }
        }
        catch
        {
        }
        return false;
    }

    public async Task<bool> AwardAchievementAsync(int achievementId, bool hardcore, string gameHash, CancellationToken ct = default)
    {
        if (!IsLoggedIn) return false;

        var existing = ActiveSession?.Achievements.FirstOrDefault(a => a.Id == achievementId);
        if (existing != null)
        {
            // Unofficial achievements (Flags == 5) NEVER submit h=1 (always Casual)
            if (existing.Flags == 5) hardcore = false;
            bool alreadyDone = hardcore ? existing.UnlockedHardcore : (existing.Unlocked || existing.UnlockedHardcore);
            if (alreadyDone && EncoreEnabled)
            {
                // Encore mode: local popup only without re-POSTing r=awardachievement
                return true;
            }
        }

        MarkLocalAchievementUnlocked(achievementId, hardcore);

        try
        {
            if (!NativeSaturnInterop.BuildAwardRequest(Username, Token, (uint)achievementId, hardcore, gameHash ?? ActiveGameHash, out string url, out string postBody))
            {
                url = RaDoRequestUrl;
                postBody = $"r=awardachievement&u={Uri.EscapeDataString(Username)}&t={Uri.EscapeDataString(Token)}&a={achievementId}&h={(hardcore ? 1 : 0)}&m={Uri.EscapeDataString(gameHash ?? ActiveGameHash)}";
            }

            using var response = await SendRaPostAsync(url, postBody, ct).ConfigureAwait(false);
            if (response.IsSuccessStatusCode)
            {
                string respBody = await response.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
                if (IsRaJsonSuccess(respBody, out bool alreadyUnlocked) || alreadyUnlocked)
                {
                    try
                    {
                        using var doc = JsonDocument.Parse(respBody);
                        if (doc.RootElement.TryGetProperty("Score", out _)) Points = ReadInt(doc.RootElement, "Score");
                        if (doc.RootElement.TryGetProperty("SoftcoreScore", out _)) SoftcorePoints = ReadInt(doc.RootElement, "SoftcoreScore");
                    }
                    catch
                    {
                    }
                    return true;
                }
            }
        }
        catch
        {
        }

        EnqueueOfflineItem(new RetroAchievementsQueueItem
        {
            ItemType = "achievement",
            AchievementId = achievementId,
            Hardcore = hardcore,
            GameHash = string.IsNullOrWhiteSpace(gameHash) ? ActiveGameHash : gameHash,
            Username = Username,
            TimestampUtc = DateTime.UtcNow
        });
        return false;
    }

    public async Task<bool> SubmitLeaderboardAsync(int lboardId, int score, string gameHash, bool hardcore, CancellationToken ct = default)
    {
        if (!IsLoggedIn || !hardcore || lboardId <= 0) return false;

        try
        {
            if (!NativeSaturnInterop.BuildLboardRequest(Username, Token, (uint)lboardId, score, gameHash ?? ActiveGameHash, out string url, out string postBody))
            {
                url = RaDoRequestUrl;
                postBody = $"r=submitlbentry&u={Uri.EscapeDataString(Username)}&t={Uri.EscapeDataString(Token)}&i={lboardId}&s={score}";
            }

            using var response = await SendRaPostAsync(url, postBody, ct).ConfigureAwait(false);
            if (response.IsSuccessStatusCode)
            {
                string respBody = await response.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
                if (IsRaJsonSuccess(respBody, out _)) return true;
            }
        }
        catch
        {
        }

        EnqueueOfflineItem(new RetroAchievementsQueueItem
        {
            ItemType = "leaderboard",
            LeaderboardId = lboardId,
            Score = score,
            Hardcore = true,
            GameHash = string.IsNullOrWhiteSpace(gameHash) ? ActiveGameHash : gameHash,
            Username = Username,
            TimestampUtc = DateTime.UtcNow
        });
        return false;
    }

    public async Task<int> FlushOfflineQueueAsync(CancellationToken ct = default)
    {
        if (!IsLoggedIn) return 0;

        List<RetroAchievementsQueueItem> toProcess;
        lock (_lock)
        {
            if (_offlineQueue.Count == 0) return 0;
            toProcess = _offlineQueue.ToList();
        }

        int submitted = 0;
        var remaining = new List<RetroAchievementsQueueItem>();
        foreach (var item in toProcess)
        {
            if (ct.IsCancellationRequested)
            {
                remaining.Add(item);
                continue;
            }
            try
            {
                string user = string.IsNullOrWhiteSpace(item.Username) ? Username : item.Username;
                string url;
                string postBody;
                if (string.Equals(item.ItemType, "leaderboard", StringComparison.OrdinalIgnoreCase))
                {
                    if (!NativeSaturnInterop.BuildLboardRequest(user, Token, (uint)item.LeaderboardId, item.Score, item.GameHash, out url, out postBody))
                    {
                        url = RaDoRequestUrl;
                        postBody = $"r=submitlbentry&u={Uri.EscapeDataString(user)}&t={Uri.EscapeDataString(Token)}&i={item.LeaderboardId}&s={item.Score}";
                    }
                }
                else
                {
                    bool itemHardcore = item.Hardcore;
                    var achInfo = ActiveSession?.Achievements.FirstOrDefault(a => a.Id == item.AchievementId);
                    if (achInfo != null && achInfo.Flags == 5) itemHardcore = false;
                    if (!NativeSaturnInterop.BuildAwardRequest(user, Token, (uint)item.AchievementId, itemHardcore, item.GameHash, out url, out postBody))
                    {
                        url = RaDoRequestUrl;
                        postBody = $"r=awardachievement&u={Uri.EscapeDataString(user)}&t={Uri.EscapeDataString(Token)}&a={item.AchievementId}&h={(itemHardcore ? 1 : 0)}&m={Uri.EscapeDataString(item.GameHash)}";
                    }
                }

                using var response = await SendRaPostAsync(url, postBody, ct).ConfigureAwait(false);
                if (response.IsSuccessStatusCode)
                {
                    string respBody = await response.Content.ReadAsStringAsync(ct).ConfigureAwait(false);
                    if (IsRaJsonSuccess(respBody, out bool alreadyUnlocked) || alreadyUnlocked)
                    {
                        submitted++;
                        continue;
                    }
                }
            }
            catch
            {
            }
            remaining.Add(item);
        }

        lock (_lock)
        {
            _offlineQueue.Clear();
            _offlineQueue.AddRange(remaining);
        }
        SaveOfflineQueue();
        return submitted;
    }

    private void MarkLocalAchievementUnlocked(int achievementId, bool hardcore)
    {
        var session = ActiveSession;
        if (session == null) return;
        var updated = session.Achievements.Select(a =>
        {
            if (a.Id != achievementId) return a;
            return a with
            {
                Unlocked = a.Unlocked || !hardcore,
                UnlockedHardcore = a.UnlockedHardcore || hardcore
            };
        }).ToList();
        ActiveSession = session with { Achievements = updated };
    }

    private void EnqueueOfflineItem(RetroAchievementsQueueItem item)
    {
        lock (_lock) _offlineQueue.Add(item);
        SaveOfflineQueue();
    }

    public static bool IsRaJsonSuccess(string body, out bool alreadyUnlocked)
    {
        alreadyUnlocked = false;
        if (string.IsNullOrWhiteSpace(body)) return false;
        try
        {
            using var doc = JsonDocument.Parse(body);
            var root = doc.RootElement;
            if (root.TryGetProperty("Success", out var sProp) &&
                (sProp.ValueKind == JsonValueKind.True ||
                 (sProp.ValueKind == JsonValueKind.Number && sProp.TryGetInt32(out int sv) && sv != 0)))
            {
                return true;
            }
            if (root.TryGetProperty("Error", out var eProp) && eProp.ValueKind == JsonValueKind.String)
            {
                string err = eProp.GetString() ?? string.Empty;
                if (err.Contains("already unlocked", StringComparison.OrdinalIgnoreCase))
                {
                    alreadyUnlocked = true;
                }
            }
        }
        catch
        {
        }
        return false;
    }

    private static int ReadInt(JsonElement root, string name)
    {
        if (!root.TryGetProperty(name, out var el)) return 0;
        if (el.ValueKind == JsonValueKind.Number && el.TryGetInt32(out int v)) return v;
        if (el.ValueKind == JsonValueKind.String && int.TryParse(el.GetString(), out int sv)) return sv;
        return 0;
    }

    private void LoadOfflineQueue()
    {
        string path = SaturnPaths.RetroAchievementsQueuePath;
        if (!File.Exists(path)) return;
        try
        {
            string json = File.ReadAllText(path);
            var items = JsonSerializer.Deserialize(json, SaturnJsonContext.Default.ListRetroAchievementsQueueItem);
            if (items != null)
            {
                lock (_lock)
                {
                    _offlineQueue.Clear();
                    _offlineQueue.AddRange(items);
                }
            }
        }
        catch
        {
        }
    }

    private void SaveOfflineQueue()
    {
        try
        {
            string path = SaturnPaths.RetroAchievementsQueuePath;
            Directory.CreateDirectory(Path.GetDirectoryName(path)!);
            List<RetroAchievementsQueueItem> snapshot;
            lock (_lock) snapshot = _offlineQueue.ToList();
            File.WriteAllText(path, JsonSerializer.Serialize(snapshot, SaturnJsonContext.Default.ListRetroAchievementsQueueItem));
        }
        catch
        {
        }
    }
}
