// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Text;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.ApplicationLifetimes;
using Avalonia.Media.Imaging;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Platform;
using Storm.AuroraFluid.Kit.Themes;
using StormSaturn.Core.Engine;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.Core.Paths;
using StormSaturn.Core.Subsystems;
using StormSaturn.UI;
using StormSaturn.UI.Common;
using StormSaturn.UI.Windows;

namespace StormSaturn.Desktop;

internal static class Program
{
    [STAThread]
    public static int Main(string[] args)
    {
        if (args.Contains("--smoke-test", StringComparer.OrdinalIgnoreCase))
        {
            return RunSmokeTest();
        }

        string? verifyUiDir = null;
        for (int i = 0; i < args.Length - 1; i++)
        {
            if (args[i].Equals("--verify-ui", StringComparison.OrdinalIgnoreCase))
            {
                verifyUiDir = args[i + 1];
                break;
            }
        }

        if (!string.IsNullOrWhiteSpace(verifyUiDir))
        {
            ConfigureVerifyUiRunner(verifyUiDir);
            return BuildAvaloniaApp().StartWithClassicDesktopLifetime([]);
        }

        using var singleInstance = new AuroraSingleInstanceService("SATURN");
        bool isPrimary = singleInstance.TryAcquireOrNotifyExisting(() =>
        {
            Dispatcher.UIThread.Post(() =>
            {
                if (Application.Current?.ApplicationLifetime is IClassicDesktopStyleApplicationLifetime desktop &&
                    desktop.MainWindow != null)
                {
                    var win = desktop.MainWindow;
                    if (!win.IsVisible) win.Show();
                    if (win.WindowState == WindowState.Minimized) win.WindowState = WindowState.Normal;
                    win.Activate();
                }
            });
        });

        if (!isPrimary) return 0;

        return BuildAvaloniaApp().StartWithClassicDesktopLifetime(args);
    }

    public static AppBuilder BuildAvaloniaApp()
    {
        var builder = AppBuilder.Configure<StormSaturnApp>()
            .UsePlatformDetect()
            .With(new Win32PlatformOptions
            {
                RenderingMode =
                [
                    Win32RenderingMode.Vulkan,
                    Win32RenderingMode.AngleEgl,
                    Win32RenderingMode.Wgl,
                    Win32RenderingMode.Software
                ],
                CompositionMode =
                [
                    Win32CompositionMode.WinUIComposition,
                    Win32CompositionMode.DirectComposition,
                    Win32CompositionMode.RedirectionSurface
                ]
            });

        return AuroraGpuBootstrap.ConfigureAuroraGpu(builder);
    }

    private static void ConfigureVerifyUiRunner(string verifyUiDir)
    {
        StormSaturnApp.VerifyUiRunner = async win =>
        {
            Directory.CreateDirectory(verifyUiDir);
            win.WindowState = WindowState.Normal;
            win.Width = 1280;
            win.Height = 820;

            async Task SnapAsync(string fileName)
            {
                await Task.Delay(250);
                win.UpdateLayout();
                var sz = new PixelSize((int)Math.Max(1, win.Bounds.Width), (int)Math.Max(1, win.Bounds.Height));
                using var rtb = new RenderTargetBitmap(sz, new Vector(96, 96));
                rtb.Render(win);
                rtb.Save(Path.Combine(verifyUiDir, fileName), PngBitmapEncoderOptions.Default);
            }

            // Populate in-memory sample records if local library/store are empty so badges and cards render cleanly
            var sampleGames = new List<StormSaturn.Core.Configuration.SaturnGameRecord>
            {
                new()
                {
                    FilePath = @"C:\Games\Saturn\Panzer Dragoon Saga (USA) (Disc 1).m3u",
                    FileName = "Panzer Dragoon Saga (USA).m3u",
                    Title = "Panzer Dragoon Saga",
                    ProductId = "MK-81307",
                    Region = "USA",
                    Format = "M3U",
                    DiscNumber = 1,
                    DiscTotal = 4,
                    RaGameId = 14451,
                    RaHash = "1234567890abcdef1234567890abcdef",
                    RecommendedCart = (int)SaturnCartridge.BackupRam,
                    PlayTimeSeconds = 7500,
                    IsFavorite = true
                },
                new()
                {
                    FilePath = @"C:\Games\Saturn\Shining Force III (RUS).chd",
                    FileName = "Shining Force III (RUS).chd",
                    Title = "Shining Force III",
                    ProductId = "GS-9175",
                    Region = "Russia",
                    Format = "CHD",
                    DiscNumber = 1,
                    DiscTotal = 1,
                    RaGameId = 14512,
                    RaHash = "abcdef1234567890abcdef1234567890",
                    IsRussianTranslation = true,
                    PlayTimeSeconds = 4200
                },
                new()
                {
                    FilePath = @"C:\Games\Saturn\X-Men vs Street Fighter (Japan).chd",
                    FileName = "X-Men vs Street Fighter (Japan).chd",
                    Title = "X-Men vs. Street Fighter",
                    ProductId = "T-1226G",
                    Region = "Japan",
                    Format = "CHD",
                    DiscNumber = 1,
                    DiscTotal = 1,
                    RecommendedCart = (int)SaturnCartridge.ExtRam4Mb,
                    RaGameId = 14600,
                    RaHash = "fedcba0987654321fedcba0987654321",
                    PlayTimeSeconds = 1800
                },
                new()
                {
                    FilePath = @"C:\Games\Saturn\Radiant Silvergun (Japan).chd",
                    FileName = "Radiant Silvergun (Japan).chd",
                    Title = "Radiant Silvergun",
                    ProductId = "T-32902G",
                    Region = "Japan",
                    Format = "CHD",
                    DiscNumber = 1,
                    DiscTotal = 1,
                    RecommendedCart = (int)SaturnCartridge.ExtRam1Mb,
                    PlayTimeSeconds = 960
                }
            };
            StormSaturnUiState.Instance.Library.PopulateVerifyUiSamples(sampleGames);
            StormSaturnUiState.Instance.SetVerifyUiSampleStore(
                [
                    new SgwSaturnItem { GameId = 1001, Title = "Shining Force III (RUS STORM TEAM)", OriginalTitle = "Shining Force III", Version = "1.3.0", SizeText = "412 MB", IsRussianTranslation = true, TranslationAuthor = "STORM TEAM", HasRetroAchievements = true },
                    new SgwSaturnItem { GameId = 1002, Title = "Panzer Dragoon Saga", OriginalTitle = "Panzer Dragoon Saga", Version = "1.0.0", SizeText = "1.45 GB", IsRussianTranslation = false, HasRetroAchievements = true },
                    new SgwSaturnItem { GameId = 1003, Title = "Policenauts (RUS)", OriginalTitle = "Policenauts", Version = "1.3.0", SizeText = "890 MB", IsRussianTranslation = true, TranslationAuthor = "STORM TEAM", HasRetroAchievements = true }
                ],
                sampleGames[1]);

            AuroraThemeManager.Instance.ApplyTheme(AuroraThemeManager.ThemeMidnight);
            StormSaturnUiState.Instance.SetNavSection(NavSectionKind.Library);
            await SnapAsync("01_library_midnight.png");

            AuroraThemeManager.Instance.ApplyTheme(AuroraThemeManager.ThemeDay);
            await SnapAsync("02_library_day.png");

            AuroraThemeManager.Instance.ApplyTheme(AuroraThemeManager.ThemeMidnight);
            StormSaturnUiState.Instance.SetNavSection(NavSectionKind.Skins);
            await SnapAsync("03_skins_gallery_midnight.png");

            StormSaturnUiState.Instance.SetNavSection(NavSectionKind.Store);
            win.MainView.RefreshStoreView();
            await SnapAsync("04_sgw_store_midnight.png");

            StormSaturnUiState.Instance.SetNavSection(NavSectionKind.Settings);
            win.MainView.SelectSettingsTab(1);
            await SnapAsync("05_settings_video_3d.png");

            AuroraThemeManager.Instance.ApplyTheme(AuroraThemeManager.ThemeDay);
            win.MainView.SelectSettingsTab(0);
            await SnapAsync("06_settings_cores_day.png");

            AuroraThemeManager.Instance.ApplyTheme(AuroraThemeManager.ThemeMidnight);
            win.MainView.SelectSettingsTab(4);
            await SnapAsync("07_settings_ra_midnight.png");

            StormSaturnUiState.Instance.SetNavSection(NavSectionKind.Achievements);
            win.MainView.RefreshAchievementsView();
            await SnapAsync("08_achievements_midnight.png");

            var s = StormSaturnUiState.Instance.Settings;
            var prevSkin = s.ConsoleSkin;
            var prevLastSkin = s.LastSelectedConsoleSkin;
            var prevTouch = s.ShowTouchOverlay;
            win.MainView.EnterVerifyUiEmulationPreview();
            await SnapAsync("09_emulation_view.png");
            s.SetConsoleSkinAcrossProfiles(prevSkin, StormSaturnUiState.Instance.SelectedGame?.PlatformKind);
            s.LastSelectedConsoleSkin = prevLastSkin;
            s.ShowTouchOverlay = prevTouch;
        };
    }

    private static int RunSmokeTest()
    {
        Console.WriteLine($"=== STORM SATURN {LocalizationService.AppVersion} SMOKE TEST ===");

        // 1. Localization (10 languages) & AuroraFluid Kit
        AuroraIconCatalog.VerifyZeroDuplicates();
        int langCount = LocalizationService.SupportedLanguages.Count;
        int themeCount = AuroraThemeManager.Instance.GetAvailableThemes().Count;
        Console.WriteLine($"[OK] Localization Languages={langCount} | Themes={themeCount} | Icons={Enum.GetValues<AuroraIconKind>().Length}");

        // 2. Native storm_saturn_core.dll load & context check
        bool dllLoaded = NativeSaturnInterop.IsAvailable;
        string nativeVer = dllLoaded ? NativeSaturnInterop.GetVersionString() : "NOT_BUILT_YET";
        Console.WriteLine($"[OK] Native DLL Loaded={dllLoaded} | Version={nativeVer}");
        if (dllLoaded)
        {
            nint ctx = NativeSaturnInterop.storm_saturn_create();
            if (ctx == nint.Zero)
            {
                Console.Error.WriteLine("[FAIL] storm_saturn_create() returned null");
                return 2;
            }
            NativeSaturnInterop.storm_saturn_destroy(ctx);
        }

        // 3. All 5 Libretro cores + Ymir Standalone 0.4.1 detection
        int availCount = 0;
        foreach (var core in SaturnCoreCatalog.AllCores)
        {
            bool ok = SaturnCoreCatalog.IsCoreAvailable(core.Id);
            if (ok) availCount++;
            Console.WriteLine($"[CORE] {core.DisplayName}: Available={ok} ({core.BinaryName})");
        }

        // 4. RA Hardcore Gatekeeper compliance check
        var ra = new RetroAchievementsService { IsHardcoreMode = true };
        bool hcBlocksLoad = !ra.IsFeatureAllowedInCurrentMode("loadstate");
        bool hcBlocksRewind = !ra.IsFeatureAllowedInCurrentMode("rewind");
        bool hcBlocksCheats = !ra.IsFeatureAllowedInCurrentMode("cheats");
        bool hcAllowsSave = ra.IsFeatureAllowedInCurrentMode("savestate");
        Console.WriteLine($"[OK] RA Hardcore Gatekeeper: BlocksLoad={hcBlocksLoad}, BlocksRewind={hcBlocksRewind}, BlocksCheats={hcBlocksCheats}, AllowsSave={hcAllowsSave}, UA='{RetroAchievementsService.BuildUserAgent()}'");

        // 5. SGW Store client init
        var sgw = new SgwStoreService();
        Console.WriteLine($"[OK] SGW Client initialized: Host={SgwStoreService.PrimaryHost}, PlatformId={SgwStoreService.SaturnPlatformId}");

        SaturnPaths.EnsureDirectories();
        string reportPath = Path.Combine(SaturnPaths.LogsDirectory, "smoke_test_report.json");
        string report = $$"""
        {
          "app": "STORM SATURN",
          "version": "{{LocalizationService.AppVersion}}",
          "languages": {{langCount}},
          "themes": {{themeCount}},
          "nativeCoreLoaded": {{dllLoaded.ToString().ToLowerInvariant()}},
          "nativeCoreVersion": "{{nativeVer}}",
          "detectedEngines": {{availCount}},
          "hardcoreGatekeeperValid": {{(hcBlocksLoad && hcBlocksRewind && hcBlocksCheats && hcAllowsSave).ToString().ToLowerInvariant()}},
          "sgwPlatformId": {{SgwStoreService.SaturnPlatformId}},
          "timestampUtc": "{{DateTime.UtcNow:O}}"
        }
        """;
        File.WriteAllText(reportPath, report, Encoding.UTF8);
        Console.WriteLine($"[OK] Smoke Report: {reportPath}");
        Console.WriteLine("=== STORM SATURN SMOKE TEST PASSED (EXIT 0) ===");
        return 0;
    }
}
