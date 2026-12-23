// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia.Threading;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Engine;
using StormSaturn.Core.Library;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;
using StormSaturn.Core.Subsystems;

namespace StormSaturn.UI.Common;

public enum NavSectionKind
{
    Library = 0,
    Favorites = 1,
    Recent = 2,
    Store = 3,
    Skins = 4,
    Achievements = 5,
    Settings = 6,
    Netplay = 7,
    Stats = 8,
}

public sealed class StormSaturnUiState
{
    private static readonly Lazy<StormSaturnUiState> s_instance = new(() => new StormSaturnUiState());
    public static StormSaturnUiState Instance => s_instance.Value;

    public SaturnSettings Settings { get; }
    public SaturnLibraryService Library { get; }
    public SaturnEmulatorSession Emulator { get; }
    public SaturnCheatService Cheats { get; }
    public RetroAchievementsService RetroAchievements { get; }
    public SgwStoreService StoreService { get; }
    public StormUpdateService UpdateService { get; }

    public IReadOnlyList<SgwSaturnItem> StoreGames { get; private set; } = [];
    public IReadOnlyDictionary<string, SgwSaturnUpdateInfo> AvailableGameUpdates { get; private set; } =
        new Dictionary<string, SgwSaturnUpdateInfo>(StringComparer.OrdinalIgnoreCase);
    public IReadOnlyDictionary<int, SaturnGameRecord> InstalledCatalogGamesById { get; private set; } =
        new Dictionary<int, SaturnGameRecord>();
    public IReadOnlyDictionary<int, SgwSaturnUpdateInfo> UpdatesByCatalogGameId { get; private set; } =
        new Dictionary<int, SgwSaturnUpdateInfo>();

    public NavSectionKind ActiveNavSection { get; private set; } = NavSectionKind.Library;
    public SaturnLibraryFilter ActiveFilter { get; private set; } = SaturnLibraryFilter.All;
    public string? ActiveModFilter { get; private set; }
    public SaturnSortMode ActiveSort { get; private set; } = SaturnSortMode.Title;
    public string SearchQuery { get; private set; } = string.Empty;

    private readonly object _metricsLock = new();
    private SaturnFrameMetrics _lastMetrics;
    private DateTime _playSessionStartUtc;

    public SaturnGameRecord? SelectedGame { get; private set; }
    public bool IsEmulationActive { get; private set; }
    public bool IsPaused { get; private set; }
    public bool IsHiddenToTray { get; private set; }
    public bool IsFullscreen { get; private set; }

    public SaturnFrameMetrics LastMetrics
    {
        get { lock (_metricsLock) return _lastMetrics; }
        set { lock (_metricsLock) _lastMetrics = value; }
    }

    public event Action? StateChanged;
    public event Action<SaturnGameRecord?>? GameSelected;
    public event Action<SaturnGameRecord>? EmulationStarted;
    public event Action? EmulationStopped;
    public event Action<NavSectionKind>? NavSectionChanged;
    public event Action? FilterChanged;
    public event Action? SkinOrOverlayChanged;
    public event Action? UiScaleChanged;
    public event Action? FullscreenToggled;
    public event Action<bool>? FullscreenChanged;
    public event Action<bool>? UpdateCheckRequested;
    public event Action<SaturnGameRecord, int>? GameDetailsRequested;
    public event Action<bool>? HiddenToTrayChanged;
    public event Action? SettingsSaved;
    public event Action<string>? StatusNotification;
    public event Action? GameUpdatesChanged;
    public event Action<int>? SettingsTabRequested;
    public event Action? StoreUpdatesRequested;
    public event Action<Action, Action?>? HardcoreConfirmationRequested;
    public event Action<SaturnGameRecord>? DeleteGameRequested;
    public event Action<SaturnGameRecord>? CloudStreamLaunchRequested;
    public event Action? TvCalibrationViewerRequested;

    private StormSaturnUiState()
    {
        Settings = SaturnConfigService.Load();
        Library = new SaturnLibraryService();
        Emulator = new SaturnEmulatorSession();
        Cheats = new SaturnCheatService();
        RetroAchievements = new RetroAchievementsService();
        StoreService = new SgwStoreService();
        UpdateService = new StormUpdateService();

        Library.SyncFromSettings(Settings);
        SyncServicesFromSettings();

        Library.LibraryChanged += () =>
        {
            Library.SyncFromSettings(Settings);
            if (Settings.ShowLibretroCovers && Settings.AutoFetchCovers)
            {
                _ = Library.PreloadAllMissingCoversAsync();
            }
            Dispatcher.UIThread.Post(() =>
            {
                if (SelectedGame == null && Library.AllGames.Count > 0)
                {
                    SelectGame(Library.AllGames[0]);
                }
                RecomputeLibraryUpdates();
                StateChanged?.Invoke();
            });
        };

        Emulator.FrameCompleted += metrics => LastMetrics = metrics;
        Emulator.StatusMessage += msg => Dispatcher.UIThread.Post(() => NotifyStatus(msg));
        Emulator.StandaloneExited += () => Dispatcher.UIThread.Post(StopEmulation);
    }

    public void SyncServicesFromSettings()
    {
        RetroAchievements.Username = Settings.RetroAchievementsUsername;
        RetroAchievements.Token = Settings.RetroAchievementsToken;
        RetroAchievements.IsHardcoreMode = Settings.RetroAchievementsHardcoreMode;
        RetroAchievements.IsRichPresenceEnabled = Settings.RetroAchievementsRichPresence;
        RetroAchievements.Points = Settings.RetroAchievementsPoints;
        RetroAchievements.SoftcorePoints = Settings.RetroAchievementsSoftcorePoints;
        RetroAchievements.Rank = Settings.RetroAchievementsRank;
        RetroAchievements.IsEnabled = Settings.RetroAchievementsEnabled;
        RetroAchievements.UnofficialEnabled = Settings.RaUnofficialEnabled;
        RetroAchievements.EncoreEnabled = Settings.RaEncoreEnabled;
        RetroAchievements.NotificationsEnabled = Settings.RetroAchievementsNotifications;
        RetroAchievements.LeaderboardsEnabled = Settings.RetroAchievementsLeaderboards;
        RetroAchievements.ShowLeaderboardPopups = Settings.RetroAchievementsShowLeaderboardPopups;
    }

    public void RequestToggleHardcoreMode(bool wantHardcore, Action? onCancel = null)
    {
        if (!wantHardcore || !IsEmulationActive)
        {
            SetHardcoreModeFromUi(wantHardcore);
            return;
        }

        if (HardcoreConfirmationRequested != null)
        {
            HardcoreConfirmationRequested.Invoke(() => SetHardcoreModeFromUi(true), onCancel);
        }
        else
        {
            SetHardcoreModeFromUi(true);
        }
    }

    public void SetHardcoreModeFromUi(bool enabled)
    {
        Settings.RetroAchievementsHardcoreMode = enabled;
        if (enabled)
        {
            Settings.RetroAchievementsRichPresence = true;
            Settings.RetroAchievementsLeaderboards = true;
        }
        SyncServicesFromSettings();
        SaturnConfigService.Save(Settings);
        if (IsEmulationActive && SelectedGame != null)
        {
            Emulator.SetHardcoreMode(enabled, Settings, Cheats, RetroAchievements);
        }
        SettingsSaved?.Invoke();
        SkinOrOverlayChanged?.Invoke();
        StateChanged?.Invoke();
    }

    public void SetVerifyUiSampleStore(IReadOnlyList<SgwSaturnItem> items, SaturnGameRecord? targetForUpdate = null)
    {
        if (StoreGames.Count > 0) return;
        StoreGames = items;
        if (targetForUpdate != null && items.Count > 0)
        {
            var dict = new Dictionary<string, SgwSaturnUpdateInfo>(StringComparer.OrdinalIgnoreCase)
            {
                [targetForUpdate.FilePath] = new SgwSaturnUpdateInfo(targetForUpdate, items[0], SgwUpdateKind.VersionUpdate, "1.0", items[0].CleanVersion, "Update available")
            };
            AvailableGameUpdates = dict;
            GameUpdatesChanged?.Invoke();
        }
        StateChanged?.Invoke();
    }

    public void SaveSettings(bool notify = false)
    {
        SaturnConfigService.Save(Settings);
        SyncServicesFromSettings();
        if (IsEmulationActive && SelectedGame != null)
        {
            Emulator.ApplySettings(Settings, SaturnEmulatorSession.ResolveCoreForGame(SelectedGame, Settings), RetroAchievements.IsHardcoreMode, SaturnEmulatorSession.ResolveConsoleModelForGame(SelectedGame, Settings), SelectedGame);
        }
        SettingsSaved?.Invoke();
        SkinOrOverlayChanged?.Invoke();
        if (notify) NotifyStatus(StormSaturn.Core.Localization.LocalizationService.T("SettingsSavedMsg"));
    }

    public void NotifyStatus(string message) => StatusNotification?.Invoke(message ?? string.Empty);

    public void SelectGame(SaturnGameRecord? game)
    {
        SelectedGame = game;
        Dispatcher.UIThread.Post(() => GameSelected?.Invoke(game));
        if (game != null && Settings.ShowLibretroCovers && Settings.AutoFetchCovers && string.IsNullOrWhiteSpace(game.CoverLocalPath))
        {
            _ = Library.EnsureCoverArtAsync(game);
        }
    }

    public void SetNavSection(NavSectionKind section)
    {
        ActiveNavSection = section;
        if (section == NavSectionKind.Favorites)
        {
            ActiveFilter = SaturnLibraryFilter.Favorites;
            FilterChanged?.Invoke();
        }
        else if (section == NavSectionKind.Recent)
        {
            ActiveFilter = SaturnLibraryFilter.Recent;
            FilterChanged?.Invoke();
        }
        else if (section == NavSectionKind.Library && ActiveFilter is SaturnLibraryFilter.Favorites or SaturnLibraryFilter.Recent)
        {
            ActiveFilter = SaturnLibraryFilter.All;
            FilterChanged?.Invoke();
        }
        NavSectionChanged?.Invoke(section);
        StateChanged?.Invoke();
    }

    public void SetFilter(SaturnLibraryFilter filter)
    {
        ActiveFilter = filter;
        if (filter == SaturnLibraryFilter.All) ActiveModFilter = null;
        FilterChanged?.Invoke();
        StateChanged?.Invoke();
    }

    public void SetModFilter(string? modFilter)
    {
        ActiveModFilter = string.Equals(ActiveModFilter, modFilter, StringComparison.OrdinalIgnoreCase)
            ? null
            : modFilter;
        FilterChanged?.Invoke();
        StateChanged?.Invoke();
    }

    public void SetSort(SaturnSortMode sort)
    {
        ActiveSort = sort;
        FilterChanged?.Invoke();
        StateChanged?.Invoke();
    }

    public void SetSearchQuery(string query)
    {
        SearchQuery = query ?? string.Empty;
        FilterChanged?.Invoke();
        StateChanged?.Invoke();
    }

    public void RequestSettingsTab(int tabIndex) => Dispatcher.UIThread.Post(() => SettingsTabRequested?.Invoke(tabIndex));

    public void RequestStoreUpdates() => Dispatcher.UIThread.Post(() => StoreUpdatesRequested?.Invoke());

    public void RequestTvCalibrationViewer() => Dispatcher.UIThread.Post(() => TvCalibrationViewerRequested?.Invoke());

    public void RequestDeleteGame(SaturnGameRecord game)
    {
        if (game.IsCloudSgw) return;
        Dispatcher.UIThread.Post(() => DeleteGameRequested?.Invoke(game));
    }

    public void NotifyDirectSgwLaunchChanged()
    {
        if (Settings.DirectSgwLaunchEnabled && StoreGames.Count == 0)
        {
            var cached = StoreService.TryLoadCachedCatalogSync();
            if (cached.Count > 0) StoreGames = cached;
            _ = Task.Run(() => RefreshStoreAndUpdatesAsync(forceRefresh: false));
        }
        Dispatcher.UIThread.Post(() =>
        {
            FilterChanged?.Invoke();
            StateChanged?.Invoke();
        });
    }

    public bool DeleteLocalGame(SaturnGameRecord game)
    {
        if (game.IsCloudSgw) return false;
        if (IsEmulationActive && string.Equals(Emulator.ActiveGameKey, game.FileName, StringComparison.OrdinalIgnoreCase))
        {
            StopEmulation();
        }
        bool ok = Library.DeleteLocalGame(game, Settings);
        if (ok)
        {
            StoreService.RemoveInstalledMeta(game.FilePath);
            SaturnConfigService.Save(Settings);
            if (ReferenceEquals(SelectedGame, game)) SelectedGame = Library.AllGames.FirstOrDefault();
            RecomputeLibraryUpdates();
            StateChanged?.Invoke();
            NotifyStatus(LocalizationService.F("RomDeleteSuccessFmt", game.GetDisplayTitle()));
        }
        else
        {
            NotifyStatus(LocalizationService.T("RomDeleteFailedMsg"));
        }
        return ok;
    }

    public void ToggleFavorite(SaturnGameRecord game)
    {
        Library.ToggleFavorite(game, Settings);
        SaturnConfigService.Save(Settings);
        StateChanged?.Invoke();
    }

    public bool StartEmulation(SaturnGameRecord? game = null)
    {
        var target = game ?? SelectedGame;
        if (target == null)
        {
            NotifyStatus("Select a Sega Saturn game or drag-and-drop a disc image (.chd / .cue / .m3u / .iso)");
            return false;
        }

        SelectGame(target);
        if (target.IsCloudSgw)
        {
            string? cached = SgwDirectPlayService.FindCachedPlayableFile(target);
            if (string.IsNullOrWhiteSpace(cached))
            {
                Dispatcher.UIThread.Post(() => CloudStreamLaunchRequested?.Invoke(target));
                return false;
            }
            target.ResolvedStreamFilePath = cached;
        }
        else if (!File.Exists(target.FilePath))
        {
            NotifyStatus(LocalizationService.F("ErrRomFileMissingFmt", target.FileName));
            return false;
        }
        string biosDir = !string.IsNullOrWhiteSpace(Settings.CustomBiosDirectory) && Directory.Exists(Settings.CustomBiosDirectory)
            ? Settings.CustomBiosDirectory
            : SaturnPaths.BiosDirectory;
        var resolvedCore = SaturnEmulatorSession.ResolveCoreForGame(target, Settings);
        bool coreNeedsBios = resolvedCore == SaturnCoreId.Emir ||
            resolvedCore == SaturnCoreId.Beetle ||
            resolvedCore == SaturnCoreId.YmirStandalone ||
            !Settings.HleBiosFallback;
        if (coreNeedsBios && !StormSaturnToolsDownloader.HasMainSaturnBios(biosDir))
        {
            NotifyStatus(LocalizationService.T("BiosDownloadingMsg"));
            _ = Task.Run(async () =>
            {
                var dl = await StormSaturnToolsDownloader.DownloadAndInstallAsync(biosDir).ConfigureAwait(false);
                Dispatcher.UIThread.Post(() =>
                {
                    if (dl.Success)
                    {
                        NotifyStatus(LocalizationService.T("BiosDownloadSuccessMsg"));
                        StartEmulation(target);
                    }
                    else
                    {
                        NotifyStatus($"{LocalizationService.T("BiosDownloadFailedMsg")} ({dl.ErrorMessage})");
                    }
                });
            });
            return false;
        }
        bool ok = Emulator.LoadAndStartGame(target, Settings, Cheats, RetroAchievements);
        if (!ok)
        {
            NotifyStatus($"Failed to start {target.FileName}");
            return false;
        }

        _playSessionStartUtc = DateTime.UtcNow;
        Library.RecordPlayStart(target, Settings);

        if (Emulator.IsStandaloneRunning)
        {
            SaturnConfigService.Save(Settings);
            IsEmulationActive = true;
            IsPaused = false;
            StateChanged?.Invoke();
            return true;
        }

        string raHash = !string.IsNullOrWhiteSpace(Emulator.LoadedRaHash) ? Emulator.LoadedRaHash : target.RaHash;
        if (string.IsNullOrWhiteSpace(raHash))
        {
            raHash = RetroAchievements.ComputeDiscHash(target.FilePath);
        }
        if (!string.IsNullOrWhiteSpace(raHash)) target.RaHash = raHash;

        if (RetroAchievements.IsEnabled && RetroAchievements.IsLoggedIn && !string.IsNullOrWhiteSpace(raHash))
        {
            _ = Task.Run(async () =>
            {
                var session = await RetroAchievements.FetchGameSessionAsync(raHash).ConfigureAwait(false);
                if (session != null && IsEmulationActive)
                {
                    await Emulator.ActivateRaSessionAsync(session, raHash).ConfigureAwait(false);
                    Dispatcher.UIThread.Post(() =>
                        NotifyStatus($"RetroAchievements: {session.GameTitle} ({session.UnlockedCount}/{session.TotalCount} | {session.EarnedPoints} pts)"));
                }
            });
        }

        SaturnConfigService.Save(Settings);
        IsEmulationActive = true;
        IsPaused = false;
        EmulationStarted?.Invoke(target);
        StateChanged?.Invoke();
        return true;
    }

    public void StartGameFromPath(string discPath)
    {
        var rec = Library.ImportSingleFile(discPath);
        if (rec != null) StartEmulation(rec);
        else NotifyStatus($"Unsupported or missing disc file: {Path.GetFileName(discPath)}");
    }

    public void StopEmulation()
    {
        if (IsEmulationActive && SelectedGame != null && _playSessionStartUtc != default)
        {
            long elapsed = (long)(DateTime.UtcNow - _playSessionStartUtc).TotalSeconds;
            Library.AddPlayTime(SelectedGame, elapsed, Settings);
            SaturnConfigService.Save(Settings);
        }
        _playSessionStartUtc = default;
        Emulator.Stop();
        IsEmulationActive = false;
        IsPaused = false;
        EmulationStopped?.Invoke();
        StateChanged?.Invoke();
    }

    public void TogglePause()
    {
        if (!IsEmulationActive) return;
        IsPaused = !IsPaused;
        Emulator.SetPaused(IsPaused);
        StateChanged?.Invoke();
    }

    public void SetPaused(bool paused)
    {
        if (!IsEmulationActive) return;
        IsPaused = paused;
        Emulator.SetPaused(paused);
        StateChanged?.Invoke();
    }

    public void SetHiddenToTray(bool hidden)
    {
        if (IsHiddenToTray == hidden) return;
        IsHiddenToTray = hidden;
        if (IsEmulationActive) Emulator.SetPaused(hidden || IsPaused);
        HiddenToTrayChanged?.Invoke(hidden);
        StateChanged?.Invoke();
    }

    public void ApplyLiveCheats()
    {
        if (!IsEmulationActive || Emulator.NativeContext == nint.Zero) return;
        bool allowed = !Emulator.IsHardcoreMode && RetroAchievements.IsFeatureAllowedInCurrentMode("cheats");
        Cheats.ApplyToNative(Emulator.NativeContext, allowed);
    }

    public void NotifySkinOrOverlayChanged()
    {
        SaturnConfigService.Save(Settings);
        if (IsEmulationActive && SelectedGame != null)
        {
            Emulator.ApplySettings(Settings, SaturnEmulatorSession.ResolveCoreForGame(SelectedGame, Settings), RetroAchievements.IsHardcoreMode, SaturnEmulatorSession.ResolveConsoleModelForGame(SelectedGame, Settings), SelectedGame);
        }
        SkinOrOverlayChanged?.Invoke();
        StateChanged?.Invoke();
    }

    public SaturnPadType ToggleControllerPadMode()
    {
        var next = Settings.TogglePadTypeP1();
        SaveSettings();
        return next;
    }

    public void NotifyUiScaleChanged() => UiScaleChanged?.Invoke();
    public void RequestToggleFullscreen() => FullscreenToggled?.Invoke();
    public void SetFullscreen(bool active) { IsFullscreen = active; FullscreenChanged?.Invoke(active); }
    public void RequestUpdateCheck(bool manual = true) => UpdateCheckRequested?.Invoke(manual);
    public void RequestGameDetails(SaturnGameRecord game, int initialTab = 0) => GameDetailsRequested?.Invoke(game, initialTab);

    public SgwSaturnUpdateInfo? GetUpdateForGame(SaturnGameRecord? game)
    {
        if (game == null || string.IsNullOrWhiteSpace(game.FilePath)) return null;
        return AvailableGameUpdates.TryGetValue(game.FilePath, out var info) ? info : null;
    }

    public void RecomputeLibraryUpdates()
    {
        if (StoreGames.Count == 0)
        {
            AvailableGameUpdates = new Dictionary<string, SgwSaturnUpdateInfo>(StringComparer.OrdinalIgnoreCase);
            InstalledCatalogGamesById = new Dictionary<int, SaturnGameRecord>();
            UpdatesByCatalogGameId = new Dictionary<int, SgwSaturnUpdateInfo>();
            GameUpdatesChanged?.Invoke();
            return;
        }
        var matched = StoreService.MatchLibraryToCatalog(Library.AllGames, StoreGames);
        AvailableGameUpdates = matched.UpdatesByFilePath;
        InstalledCatalogGamesById = matched.InstalledByGameId;
        UpdatesByCatalogGameId = matched.UpdatesByGameId;
        GameUpdatesChanged?.Invoke();
    }

    public async Task RefreshStoreAndUpdatesAsync(bool forceRefresh = false, CancellationToken ct = default)
    {
        var games = await StoreService.GetCatalogAsync(forceRefresh, ct).ConfigureAwait(false);
        StoreGames = games;
        var matched = StoreService.MatchLibraryToCatalog(Library.AllGames, games);
        AvailableGameUpdates = matched.UpdatesByFilePath;
        InstalledCatalogGamesById = matched.InstalledByGameId;
        UpdatesByCatalogGameId = matched.UpdatesByGameId;
        Dispatcher.UIThread.Post(() =>
        {
            GameUpdatesChanged?.Invoke();
            StateChanged?.Invoke();
        });
    }

    public async Task<SgwDownloadResult> DownloadStoreGameAsync(
        SgwSaturnItem item,
        SaturnGameRecord? replacingGame = null,
        IProgress<SgwDownloadProgress>? progress = null,
        CancellationToken ct = default,
        SgwGameVariant? chosenVariant = null)
    {
        if (replacingGame != null && IsEmulationActive &&
            string.Equals(Emulator.ActiveGameKey, replacingGame.FileName, StringComparison.OrdinalIgnoreCase))
        {
            await Dispatcher.UIThread.InvokeAsync(StopEmulation);
        }

        var res = await StoreService.DownloadOrUpdateGameAsync(item, Settings, Library, replacingGame, progress, ct, chosenVariant).ConfigureAwait(false);
        if (res.Success)
        {
            if (StoreGames.Count > 0)
            {
                var matched = StoreService.MatchLibraryToCatalog(Library.AllGames, StoreGames);
                AvailableGameUpdates = matched.UpdatesByFilePath;
                InstalledCatalogGamesById = matched.InstalledByGameId;
                UpdatesByCatalogGameId = matched.UpdatesByGameId;
            }
            else
            {
                AvailableGameUpdates = new Dictionary<string, SgwSaturnUpdateInfo>(StringComparer.OrdinalIgnoreCase);
                InstalledCatalogGamesById = new Dictionary<int, SaturnGameRecord>();
                UpdatesByCatalogGameId = new Dictionary<int, SgwSaturnUpdateInfo>();
            }
            Dispatcher.UIThread.Post(() =>
            {
                if (res.NewRecord != null) SelectGame(res.NewRecord);
                GameUpdatesChanged?.Invoke();
                StateChanged?.Invoke();
                NotifyStatus($"Installed: {res.NewRecord?.GetDisplayTitle() ?? item.Title}");
            });
        }
        return res;
    }

    public IReadOnlyList<SaturnGameRecord> GetFilteredGames()
    {
        var local = Library.AllGames;
        if (!Settings.DirectSgwLaunchEnabled)
        {
            return SaturnLibraryService.QueryFrom(local, SearchQuery, ActiveFilter, ActiveSort, ActiveModFilter);
        }

        if (StoreGames.Count == 0)
        {
            var cached = StoreService.TryLoadCachedCatalogSync();
            if (cached.Count > 0) StoreGames = cached;
            else _ = Task.Run(() => RefreshStoreAndUpdatesAsync(forceRefresh: false));
        }

        var cloud = SgwDirectPlayService.BuildCloudRecords(local, StoreGames, StoreService, Settings);
        var combined = local.Concat(cloud);
        return SaturnLibraryService.QueryFrom(combined, SearchQuery, ActiveFilter, ActiveSort, ActiveModFilter);
    }
}
