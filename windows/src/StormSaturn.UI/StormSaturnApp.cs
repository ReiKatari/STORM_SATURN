// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.ApplicationLifetimes;
using Avalonia.Themes.Fluent;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Platform;
using Storm.AuroraFluid.Kit.Services;
using Storm.AuroraFluid.Kit.Themes;
using StormSaturn.Core.Localization;
using StormSaturn.UI.Common;
using StormSaturn.UI.Windows;

namespace StormSaturn.UI;

public sealed class StormSaturnApp : Application
{
    public static Func<StormSaturnMainWindow, Task>? VerifyUiRunner { get; set; }

    public override void Initialize()
    {
        Styles.Add(new FluentTheme());
    }

    public override void OnFrameworkInitializationCompleted()
    {
        AuroraIconCatalog.VerifyZeroDuplicates();

        var uiState = StormSaturnUiState.Instance;
        string savedTheme = string.IsNullOrWhiteSpace(uiState.Settings.Theme) ? AuroraThemeManager.ThemeMidnight : uiState.Settings.Theme;
        string themeKey = savedTheme.Replace("STORM ", "").Trim();

        AuroraAccentKind? parsedAccent = Enum.TryParse<AuroraAccentKind>(uiState.Settings.AccentName, true, out var acc) ? acc : null;
        AuroraTypographyPreset? parsedTypo = Enum.TryParse<AuroraTypographyPreset>(uiState.Settings.TypographyName, true, out var typ) ? typ : null;

        AuroraThemeManager.Instance.ApplyTheme(themeKey, parsedAccent, parsedTypo);
        AuroraTactileFeedbackService.Instance.Enabled = uiState.Settings.UiTactileAudioEnabled;
        if (!string.IsNullOrWhiteSpace(uiState.Settings.Language))
        {
            LocalizationService.CurrentLanguage = uiState.Settings.Language;
        }

        if (ApplicationLifetime is IClassicDesktopStyleApplicationLifetime desktop)
        {
            var mainWindow = new StormSaturnMainWindow();
            desktop.MainWindow = mainWindow;

            var trayIcon = new TrayIcon { ToolTipText = $"STORM SATURN {LocalizationService.AppVersion}" };
            string iconPath = Path.Combine(AppContext.BaseDirectory, "assets", "AppIcon.ico");
            if (File.Exists(iconPath))
            {
                try { trayIcon.Icon = new WindowIcon(iconPath); } catch { }
            }

            var trayMenu = new NativeMenu();
            trayMenu.Items.Add(new NativeMenuItem($"STORM SATURN {LocalizationService.AppVersion}") { IsEnabled = false });
            var statusItem = new NativeMenuItem(LocalizationService.T("TrayReady")) { IsEnabled = false };
            trayMenu.Items.Add(statusItem);
            trayMenu.Items.Add(new NativeMenuItemSeparator());

            var openItem = new NativeMenuItem(LocalizationService.T("TrayOpenWindow"));
            openItem.Click += (_, _) => AuroraTrayManager.Instance.ShowAndActivate();
            trayMenu.Items.Add(openItem);

            var resumeItem = new NativeMenuItem(LocalizationService.T("TrayContinue"));
            resumeItem.Click += (_, _) =>
            {
                AuroraTrayManager.Instance.ShowAndActivate();
                if (!uiState.IsEmulationActive) uiState.StartEmulation();
                else if (uiState.IsPaused) uiState.TogglePause();
            };
            trayMenu.Items.Add(resumeItem);

            var pauseItem = new NativeMenuItem(LocalizationService.T("TrayPause"));
            pauseItem.Click += (_, _) => { if (uiState.IsEmulationActive && !uiState.IsPaused) uiState.TogglePause(); };
            trayMenu.Items.Add(pauseItem);

            var settingsItem = new NativeMenuItem(LocalizationService.T("TraySettings"));
            settingsItem.Click += (_, _) =>
            {
                AuroraTrayManager.Instance.ShowAndActivate();
                uiState.SetNavSection(NavSectionKind.Settings);
            };
            trayMenu.Items.Add(settingsItem);

            trayMenu.Items.Add(new NativeMenuItemSeparator());
            var exitItem = new NativeMenuItem(LocalizationService.T("TrayExit"));
            exitItem.Click += (_, _) =>
            {
                uiState.StopEmulation();
                AuroraTrayManager.Instance.RequestExit();
            };
            trayMenu.Items.Add(exitItem);
            trayIcon.Menu = trayMenu;

            void RefreshTray()
            {
                Dispatcher.UIThread.Post(() =>
                {
                    statusItem.Header = uiState.IsEmulationActive && uiState.SelectedGame != null
                        ? uiState.SelectedGame.GetDisplayTitle()
                        : LocalizationService.T("TrayReady");
                    openItem.Header = LocalizationService.T("TrayOpenWindow");
                    resumeItem.Header = LocalizationService.T("TrayContinue");
                    pauseItem.Header = LocalizationService.T("TrayPause");
                    pauseItem.IsEnabled = uiState.IsEmulationActive && !uiState.IsPaused;
                    settingsItem.Header = LocalizationService.T("TraySettings");
                    exitItem.Header = LocalizationService.T("TrayExit");
                });
            }

            LocalizationService.LanguageChanged += _ => RefreshTray();
            uiState.EmulationStarted += _ => RefreshTray();
            uiState.EmulationStopped += RefreshTray;
            RefreshTray();

            TrayIcon.SetIcons(this, new TrayIcons { trayIcon });
            AuroraTrayManager.Instance.AttachToWindow(mainWindow, "STORM SATURN", LocalizationService.AppVersion, trayIcon, () =>
            {
                uiState.SetHiddenToTray(false);
                mainWindow.Activate();
            });

            mainWindow.Closing += (_, _) =>
            {
                if (!AuroraTrayManager.Instance.IsExitRequestedFromTray) uiState.SetHiddenToTray(true);
                else { uiState.StopEmulation(); uiState.Emulator.Dispose(); }
            };

            if (VerifyUiRunner != null)
            {
                var runner = VerifyUiRunner;
                VerifyUiRunner = null;
                mainWindow.Opened += async (_, _) =>
                {
                    try
                    {
                        await Task.Delay(450);
                        await runner(mainWindow);
                        AuroraTrayManager.Instance.RequestExit();
                        Environment.Exit(0);
                    }
                    catch (Exception ex)
                    {
                        Console.Error.WriteLine($"VERIFY_UI_ERR: {ex}");
                        Environment.Exit(2);
                    }
                };
            }
        }

        base.OnFrameworkInitializationCompleted();
    }
}
