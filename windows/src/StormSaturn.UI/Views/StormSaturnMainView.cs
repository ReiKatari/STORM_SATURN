// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Platform.Storage;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Platform;
using Storm.AuroraFluid.Kit.Services;
using StormSaturn.Core.Library;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.Core.Subsystems;
using StormSaturn.UI.Common;
using StormSaturn.UI.Views.Common;
using StormSaturn.UI.Views.Emulation;
using StormSaturn.UI.Views.Library;
using StormSaturn.UI.Views.Modals;
using StormSaturn.UI.Views.Navigation;
using StormSaturn.UI.Views.Sections;
using StormSaturn.UI.Views.Settings;
using StormSaturn.UI.Views.StatusBar;
using StormSaturn.UI.Views.TitleBar;

namespace StormSaturn.UI.Views;

public sealed class StormSaturnMainView : Grid
{
    private readonly Window? _hostWindow;
    private readonly CustomTitleBar? _titleBar;
    private readonly Grid _bodyHeaderGrid;
    private readonly Grid _centerGrid;
    private readonly NavRailView _navRail;
    private readonly NavDockView _navDock;
    private readonly SaturnLibraryView _libraryView;
    private readonly SgwStoreView _storeView;
    private readonly SkinsGalleryView _skinsView;
    private readonly AchievementsView _achievementsView;
    private readonly NetplayView _netplayView;
    private readonly PlayerStatsView _statsView;
    private readonly SettingsView _settingsView;
    private readonly SaturnSessionView _emulationView;
    private readonly StormStatusBar _statusBar;
    private readonly StormTvCalibrationBackgroundControl _tvCalBg;
    private StormTvCalibrationViewerOverlay? _tvCalViewer;
    private readonly DropImportOverlay _dropOverlay;
    private readonly AuroraModalHost _modalHost;

    private AuroraSearchBox? _searchBox;
    private Button? _fileMenuBtn;
    private Button? _emuMenuBtn;
    private Button? _skinsMenuBtn;
    private Button? _configMenuBtn;
    private Button? _helpMenuBtn;
    private TextBlock? _stormTitleText;
    private TextBlock? _saturnTitleText;
    private TextBlock? _subTitleText;

    public StormSaturnMainView(Window? hostWindow = null, bool includeTitleBar = true)
    {
        _hostWindow = hostWindow;
        ClipToBounds = true;
        Focusable = true;

        int rowOffset = includeTitleBar ? 1 : 0;
        int totalRows = includeTitleBar ? 4 : 3;
        RowDefinitions = includeTitleBar
            ? new RowDefinitions("Auto,Auto,*,Auto")
            : new RowDefinitions("Auto,*,Auto");

        _tvCalBg = new StormTvCalibrationBackgroundControl();
        Children.Add(_tvCalBg);
        Grid.SetRowSpan(_tvCalBg, totalRows);

        if (includeTitleBar)
        {
            _titleBar = new CustomTitleBar(_hostWindow);
            Children.Add(_titleBar);
            Grid.SetRow(_titleBar, 0);
        }

        _bodyHeaderGrid = BuildHeader();
        Children.Add(_bodyHeaderGrid);
        Grid.SetRow(_bodyHeaderGrid, rowOffset);

        var workspaceGrid = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*") };
        _navRail = new NavRailView();
        workspaceGrid.Children.Add(_navRail);

        _centerGrid = new Grid();
        _libraryView = new SaturnLibraryView();
        _storeView = new SgwStoreView { IsVisible = false };
        _skinsView = new SkinsGalleryView { IsVisible = false };
        _achievementsView = new AchievementsView { IsVisible = false };
        _netplayView = new NetplayView { IsVisible = false };
        _statsView = new PlayerStatsView { IsVisible = false };
        _settingsView = new SettingsView { IsVisible = false };
        _emulationView = new SaturnSessionView { IsVisible = false };

        _centerGrid.Children.Add(_libraryView);
        _centerGrid.Children.Add(_storeView);
        _centerGrid.Children.Add(_skinsView);
        _centerGrid.Children.Add(_achievementsView);
        _centerGrid.Children.Add(_netplayView);
        _centerGrid.Children.Add(_statsView);
        _centerGrid.Children.Add(_settingsView);
        _centerGrid.Children.Add(_emulationView);
        workspaceGrid.Children.Add(_centerGrid);
        Grid.SetColumn(_centerGrid, 1);

        Children.Add(workspaceGrid);
        Grid.SetRow(workspaceGrid, rowOffset + 1);

        _navDock = new NavDockView { IsVisible = false };
        Children.Add(_navDock);
        Grid.SetRow(_navDock, rowOffset + 1);

        _statusBar = new StormStatusBar();
        Children.Add(_statusBar);
        Grid.SetRow(_statusBar, rowOffset + 2);

        _dropOverlay = new DropImportOverlay { IsVisible = false };
        Children.Add(_dropOverlay);
        Grid.SetRowSpan(_dropOverlay, totalRows);

        _modalHost = new AuroraModalHost();
        Children.Add(_modalHost);
        Grid.SetRowSpan(_modalHost, totalRows);

        DragDrop.SetAllowDrop(this, true);
        AddHandler(DragDrop.DragEnterEvent, (_, _) => _dropOverlay.IsVisible = true);
        AddHandler(DragDrop.DragLeaveEvent, (_, _) => _dropOverlay.IsVisible = false);
        AddHandler(DragDrop.DropEvent, OnDrop);

        KeyDown += OnRootKeyDown;
        StormSaturnUiState.Instance.NavSectionChanged += OnNavChanged;
        StormSaturnUiState.Instance.SettingsTabRequested += tabIdx =>
        {
            StormSaturnUiState.Instance.SetNavSection(NavSectionKind.Settings);
            _settingsView.OpenTab(tabIdx);
        };
        StormSaturnUiState.Instance.StoreUpdatesRequested += () =>
        {
            StormSaturnUiState.Instance.SetNavSection(NavSectionKind.Store);
            _storeView.OpenUpdatesTab();
        };
        StormSaturnUiState.Instance.EmulationStarted += _ => SwitchToEmulation(true);
        StormSaturnUiState.Instance.EmulationStopped += () => SwitchToEmulation(false);
        StormSaturnUiState.Instance.FullscreenChanged += OnFullscreenChanged;
        StormSaturnUiState.Instance.UpdateCheckRequested += manual => _ = CheckUpdatesAsync(manual);
        StormSaturnUiState.Instance.GameDetailsRequested += ShowGameDetails;
        StormSaturnUiState.Instance.HardcoreConfirmationRequested += ShowHardcoreConfirmModal;
        StormSaturnUiState.Instance.DeleteGameRequested += ShowDeleteConfirmModal;
        StormSaturnUiState.Instance.CloudStreamLaunchRequested += ShowCloudStreamModal;
        StormSaturnUiState.Instance.TvCalibrationViewerRequested += () => OpenTvCalibrationViewer(totalRows);
        LocalizationService.LanguageChanged += _ => ApplyHeaderTextsAndTheme();
        StormThemeBrushes.BindTheme(this, ApplyHeaderTextsAndTheme);

        _ = ScanLibraryAsync();
        if (StormSaturnUiState.Instance.Settings.AutoCheckUpdates)
        {
            DispatcherTimer.RunOnce(() => _ = CheckUpdatesAsync(manual: false), TimeSpan.FromMilliseconds(1400));
        }
    }

    public void SelectSettingsTab(int idx) => _settingsView.OpenTab(idx);
    public void RefreshStoreView() => _storeView.RefreshList();
    public void RefreshAchievementsView() => _achievementsView.RefreshData();

    public void EnterVerifyUiEmulationPreview()
    {
        _emulationView.IsVisible = true;
        _bodyHeaderGrid.IsVisible = false;
        _libraryView.IsVisible = false;
        _storeView.IsVisible = false;
        _skinsView.IsVisible = false;
        _achievementsView.IsVisible = false;
        _netplayView.IsVisible = false;
        _statsView.IsVisible = false;
        _settingsView.IsVisible = false;
        UpdateResponsiveChrome();
        _emulationView.SetupVerifyUiPreview();
    }

    private async Task ScanLibraryAsync()
    {
        try
        {
            await StormSaturnUiState.Instance.Library.ScanDirectoriesAsync(StormSaturnUiState.Instance.Settings.GameDirectories);
            if (StormSaturnUiState.Instance.Settings.AutoCheckGameUpdates)
            {
                await StormSaturnUiState.Instance.RefreshStoreAndUpdatesAsync(forceRefresh: false);
            }
        }
        catch { }
    }

    private Grid BuildHeader()
    {
        var root = new Grid { RowDefinitions = new RowDefinitions("Auto,Auto"), Margin = new Thickness(0, 0, 0, 4) };
        var menuStrip = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 4, Margin = new Thickness(14, 2, 14, 2) };
        _fileMenuBtn = CreateMenuBtn(LocalizationService.T("MenuFile"), ShowFileMenu);
        _emuMenuBtn = CreateMenuBtn(LocalizationService.T("MenuEmulation"), ShowEmuMenu);
        _skinsMenuBtn = CreateMenuBtn(LocalizationService.T("MenuSkins"), _ => StormSaturnUiState.Instance.SetNavSection(NavSectionKind.Skins));
        _configMenuBtn = CreateMenuBtn(LocalizationService.T("MenuSettings"), _ => StormSaturnUiState.Instance.SetNavSection(NavSectionKind.Settings));
        _helpMenuBtn = CreateMenuBtn(LocalizationService.T("MenuHelp"), ShowHelpMenu);
        menuStrip.Children.Add(_fileMenuBtn);
        menuStrip.Children.Add(_emuMenuBtn);
        menuStrip.Children.Add(_skinsMenuBtn);
        menuStrip.Children.Add(_configMenuBtn);
        menuStrip.Children.Add(_helpMenuBtn);
        root.Children.Add(menuStrip);

        var headerBar = new Grid { Margin = new Thickness(16, 6, 16, 6), ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto") };
        var brandStack = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 5, VerticalAlignment = VerticalAlignment.Center };
        _stormTitleText = new TextBlock { Text = "STORM", FontSize = 18, FontWeight = FontWeight.Black, Foreground = StormThemeBrushes.Accent, VerticalAlignment = VerticalAlignment.Center };
        _saturnTitleText = new TextBlock { Text = "SATURN", FontSize = 18, FontWeight = FontWeight.Black, Foreground = StormThemeBrushes.PrimaryText, VerticalAlignment = VerticalAlignment.Center };
        _subTitleText = new TextBlock { Text = "- " + LocalizationService.T("AppSubtitle"), FontSize = 12, Foreground = StormThemeBrushes.SecondaryText, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(4, 0, 0, 0) };
        brandStack.Children.Add(_stormTitleText);
        brandStack.Children.Add(_saturnTitleText);
        brandStack.Children.Add(_subTitleText);
        headerBar.Children.Add(brandStack);

        _searchBox = new AuroraSearchBox
        {
            PlaceholderText = LocalizationService.T("SearchLibraryPlaceholder"),
            HotkeyHint = "Ctrl+K",
            MinWidth = 220,
            MaxWidth = 340,
            HorizontalAlignment = HorizontalAlignment.Right,
            VerticalAlignment = VerticalAlignment.Center
        };
        _searchBox.TextChanged += (_, _) => StormSaturnUiState.Instance.SetSearchQuery(_searchBox.Text ?? string.Empty);
        headerBar.Children.Add(_searchBox);
        Grid.SetColumn(_searchBox, 2);

        headerBar.PropertyChanged += (_, ch) =>
        {
            if (ch.Property == BoundsProperty && headerBar.Bounds.Width > 0) _subTitleText.IsVisible = headerBar.Bounds.Width >= 900;
        };

        root.Children.Add(headerBar);
        Grid.SetRow(headerBar, 1);
        return root;
    }

    private void ApplyHeaderTextsAndTheme()
    {
        _bodyHeaderGrid.Background = StormThemeBrushes.ChromeSurface;
        if (_stormTitleText != null) _stormTitleText.Foreground = StormThemeBrushes.Accent;
        if (_saturnTitleText != null) _saturnTitleText.Foreground = StormThemeBrushes.PrimaryText;
        if (_subTitleText != null) { _subTitleText.Foreground = StormThemeBrushes.SecondaryText; _subTitleText.Text = "- " + LocalizationService.T("AppSubtitle"); }
        if (_searchBox != null) _searchBox.PlaceholderText = LocalizationService.T("SearchLibraryPlaceholder");
        SetMenuText(_fileMenuBtn, LocalizationService.T("MenuFile"));
        SetMenuText(_emuMenuBtn, LocalizationService.T("MenuEmulation"));
        SetMenuText(_skinsMenuBtn, LocalizationService.T("MenuSkins"));
        SetMenuText(_configMenuBtn, LocalizationService.T("MenuSettings"));
        SetMenuText(_helpMenuBtn, LocalizationService.T("MenuHelp"));
    }

    private static void SetMenuText(Button? btn, string text)
    {
        if (btn?.Content is TextBlock tb) { tb.Text = text; tb.Foreground = StormThemeBrushes.BodyText; }
    }

    private static Button CreateMenuBtn(string text, Action<Button> onClick)
    {
        var btn = new Button
        {
            Padding = new Thickness(8, 4),
            Background = Brushes.Transparent,
            BorderThickness = new Thickness(0),
            CornerRadius = new CornerRadius(6),
            Cursor = new Cursor(StandardCursorType.Hand),
            Content = new TextBlock { Text = text, FontSize = 11.5, FontWeight = FontWeight.Medium, Foreground = StormThemeBrushes.BodyText }
        };
        btn.PointerEntered += (_, _) => btn.Background = StormThemeBrushes.HoverSurface;
        btn.PointerExited += (_, _) => btn.Background = Brushes.Transparent;
        btn.Click += (_, _) => { AuroraTactileFeedbackService.Instance.PlayClick(); onClick(btn); };
        return btn;
    }

    private static MenuItem CreateMenuItem(string header, Action action, bool enabled = true)
    {
        var item = new MenuItem { Header = header, IsEnabled = enabled };
        item.Click += (_, _) => { AuroraTactileFeedbackService.Instance.PlayClick(); action(); };
        return item;
    }

    private void ShowFileMenu(Button anchor)
    {
        var fly = new MenuFlyout();
        fly.Items.Add(CreateMenuItem(LocalizationService.T("MenuOpenDisc"), () => _ = PickAndOpenDiscAsync()));
        fly.Items.Add(CreateMenuItem(LocalizationService.T("MenuScanFolder"), () => _ = PickAndScanFolderAsync()));
        fly.Items.Add(CreateMenuItem(LocalizationService.T("MenuRescanLibrary"), () => _ = StormSaturnUiState.Instance.Library.ScanDirectoriesAsync(StormSaturnUiState.Instance.Settings.GameDirectories)));
        fly.Items.Add(new Separator());
        fly.Items.Add(CreateMenuItem(LocalizationService.T("MenuExit"), () => AuroraTrayManager.Instance.RequestExit()));
        fly.ShowAt(anchor, true);
    }

    private void ShowEmuMenu(Button anchor)
    {
        bool active = StormSaturnUiState.Instance.IsEmulationActive;
        bool paused = StormSaturnUiState.Instance.IsPaused;
        var fly = new MenuFlyout();
        fly.Items.Add(CreateMenuItem(active ? (paused ? LocalizationService.T("MenuResume") : LocalizationService.T("MenuPause")) : LocalizationService.T("LaunchGame"), () =>
        {
            if (active) StormSaturnUiState.Instance.TogglePause();
            else StormSaturnUiState.Instance.StartEmulation();
        }));
        fly.Items.Add(new Separator());
        fly.Items.Add(CreateMenuItem(LocalizationService.T("MenuReset"), () => StormSaturnUiState.Instance.Emulator.Reset(), active));
        fly.Items.Add(CreateMenuItem(LocalizationService.T("MenuQuickSave"), () => StormSaturnUiState.Instance.Emulator.SaveState(0), active));
        fly.Items.Add(CreateMenuItem(LocalizationService.T("MenuQuickLoad"), () =>
        {
            if (StormSaturnUiState.Instance.RetroAchievements.IsFeatureAllowedInCurrentMode("loadstate"))
                StormSaturnUiState.Instance.Emulator.LoadState(0);
        }, active));
        fly.ShowAt(anchor, true);
    }

    private void ShowHelpMenu(Button anchor)
    {
        var fly = new MenuFlyout();
        fly.Items.Add(CreateMenuItem(LocalizationService.T("MenuCheckUpdates"), () => StormSaturnUiState.Instance.RequestUpdateCheck(true)));
        fly.Items.Add(CreateMenuItem(LocalizationService.T("MenuAbout"), ShowAboutModal));
        fly.ShowAt(anchor, true);
    }

    private void ShowAboutModal()
    {
        var card = new AuroraGlassCard { Width = 500, Padding = new Thickness(22), SpotlightEnabled = true };
        var sp = new StackPanel { Spacing = 10 };
        sp.Children.Add(new TextBlock { Text = $"STORM SATURN {LocalizationService.AppVersion}", FontSize = 18, FontWeight = FontWeight.Black, Foreground = StormThemeBrushes.Accent });
        sp.Children.Add(new TextBlock { Text = LocalizationService.T("AppSubtitle"), FontSize = 12.5, Foreground = StormThemeBrushes.PrimaryText, TextWrapping = TextWrapping.Wrap });
        sp.Children.Add(new TextBlock { Text = LocalizationService.F("AboutEnginesFmt", "Ymir (StrikerX3), librashader, libchdr, Zstd, rcheevos 12.5.0"), FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap });
        sp.Children.Add(new TextBlock { Text = LocalizationService.F("AboutNativeVerFmt", NativeSaturnInterop.IsAvailable ? NativeSaturnInterop.GetVersionString() : LocalizationService.T("AboutNotLoaded")), FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText });

        var closeBtn = new AuroraVolumetricButton { Height = 32, Width = 140, HorizontalAlignment = HorizontalAlignment.Right };
        closeBtn.Content = new TextBlock { Text = LocalizationService.T("ActionClose"), FontWeight = FontWeight.SemiBold, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        closeBtn.Click += (_, _) => _modalHost.Dismiss();
        sp.Children.Add(closeBtn);
        card.Content = sp;
        _modalHost.Show(card);
    }

    private void ShowGameDetails(StormSaturn.Core.Configuration.SaturnGameRecord game, int initialTab = 0)
    {
        var modal = new GameDetailsModal(game, initialTab);
        modal.CloseRequested += () => _modalHost.Dismiss();
        _modalHost.Show(modal);
    }

    private void ShowDeleteConfirmModal(StormSaturn.Core.Configuration.SaturnGameRecord game)
    {
        var card = new AuroraGlassCard { Width = 460, Padding = new Thickness(22), SpotlightEnabled = true };
        var sp = new StackPanel { Spacing = 10 };
        sp.Children.Add(new TextBlock
        {
            Text = LocalizationService.T("RomDeleteConfirmTitle"),
            FontSize = 17,
            FontWeight = FontWeight.Black,
            Foreground = new SolidColorBrush(Color.Parse("#EF4444"))
        });
        sp.Children.Add(new TextBlock
        {
            Text = game.GetDisplayTitle(),
            FontSize = 13.5,
            FontWeight = FontWeight.Bold,
            Foreground = StormThemeBrushes.PrimaryText,
            TextWrapping = TextWrapping.Wrap
        });
        sp.Children.Add(new TextBlock
        {
            Text = game.FileName,
            FontSize = 11,
            FontFamily = new FontFamily("Consolas, monospace"),
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap
        });
        sp.Children.Add(new TextBlock
        {
            Text = LocalizationService.T("RomDeleteConfirmBody"),
            FontSize = 12,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap
        });

        var btnRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 10, HorizontalAlignment = HorizontalAlignment.Right, Margin = new Thickness(0, 6, 0, 0) };
        var cancelBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(14, 0) };
        cancelBtn.Content = new TextBlock { Text = LocalizationService.T("HcModalCancel"), VerticalAlignment = VerticalAlignment.Center };
        cancelBtn.Click += (_, _) => _modalHost.Dismiss();

        var deleteBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(16, 0) };
        deleteBtn.Content = new TextBlock { Text = LocalizationService.T("CtxDeleteGame"), FontWeight = FontWeight.Bold, Foreground = new SolidColorBrush(Color.Parse("#EF4444")), VerticalAlignment = VerticalAlignment.Center };
        deleteBtn.Click += (_, _) =>
        {
            _modalHost.Dismiss();
            StormSaturnUiState.Instance.DeleteLocalGame(game);
        };
        btnRow.Children.Add(cancelBtn);
        btnRow.Children.Add(deleteBtn);
        sp.Children.Add(btnRow);
        card.Content = sp;
        _modalHost.Show(card);
    }

    private void ShowCloudStreamModal(StormSaturn.Core.Configuration.SaturnGameRecord game)
    {
        var cts = new CancellationTokenSource();
        var card = new AuroraGlassCard { Width = 460, Padding = new Thickness(22), SpotlightEnabled = true };
        var sp = new StackPanel { Spacing = 10 };
        sp.Children.Add(new TextBlock
        {
            Text = game.GetDisplayTitle(),
            FontSize = 16,
            FontWeight = FontWeight.Black,
            Foreground = StormThemeBrushes.Accent,
            TextWrapping = TextWrapping.Wrap
        });
        var statusLabel = new TextBlock
        {
            Text = LocalizationService.T("SgwStreamConnecting"),
            FontSize = 12,
            Foreground = StormThemeBrushes.SecondaryText
        };
        var bar = new ProgressBar { Minimum = 0, Maximum = 100, Height = 6, IsIndeterminate = true };
        sp.Children.Add(statusLabel);
        sp.Children.Add(bar);

        var cancelBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(14, 0), HorizontalAlignment = HorizontalAlignment.Right };
        cancelBtn.Content = new TextBlock { Text = LocalizationService.T("SgwCancelBtn"), VerticalAlignment = VerticalAlignment.Center };
        cancelBtn.Click += (_, _) =>
        {
            cts.Cancel();
            _modalHost.Dismiss();
        };
        sp.Children.Add(cancelBtn);
        card.Content = sp;

        void OnHostClosed(object? s, EventArgs e)
        {
            _modalHost.Closed -= OnHostClosed;
            try { cts.Cancel(); } catch { }
        }
        _modalHost.Closed += OnHostClosed;
        _modalHost.Show(card);

        var progress = new Progress<SgwDownloadProgress>(p =>
        {
            Dispatcher.UIThread.Post(() =>
            {
                if (p.TotalBytes > 0)
                {
                    bar.IsIndeterminate = false;
                    bar.Value = Math.Clamp(100.0 * p.DownloadedBytes / p.TotalBytes, 0.0, 100.0);
                    string dlMb = $"{p.DownloadedBytes / (1024.0 * 1024.0):0.1}";
                    string totMb = $"{p.TotalBytes / (1024.0 * 1024.0):0.1}";
                    statusLabel.Text = $"{p.StatusText} {dlMb} / {totMb} MB";
                }
                else
                {
                    bar.IsIndeterminate = true;
                    statusLabel.Text = p.StatusText;
                }
            });
        });

        _ = Task.Run(async () =>
        {
            try
            {
                string playable = await SgwDirectPlayService.StreamToCacheAsync(
                    game,
                    StormSaturnUiState.Instance.StoreService,
                    progress,
                    cts.Token).ConfigureAwait(false);
                Dispatcher.UIThread.Post(() =>
                {
                    _modalHost.Closed -= OnHostClosed;
                    _modalHost.Dismiss();
                    game.ResolvedStreamFilePath = playable;
                    StormSaturnUiState.Instance.StartEmulation(game);
                });
            }
            catch (OperationCanceledException)
            {
                Dispatcher.UIThread.Post(() =>
                {
                    _modalHost.Closed -= OnHostClosed;
                    _modalHost.Dismiss();
                });
            }
            catch (Exception ex)
            {
                Dispatcher.UIThread.Post(() =>
                {
                    _modalHost.Closed -= OnHostClosed;
                    _modalHost.Dismiss();
                    StormSaturnUiState.Instance.NotifyStatus(ex.Message);
                });
            }
            finally
            {
                cts.Dispose();
            }
        });
    }

    private void ShowHardcoreConfirmModal(Action onConfirm, Action? onCancel)
    {
        bool resolved = false;
        void OnHostClosed(object? sender, EventArgs e)
        {
            _modalHost.Closed -= OnHostClosed;
            if (!resolved)
            {
                resolved = true;
                onCancel?.Invoke();
            }
        }
        _modalHost.Closed += OnHostClosed;

        var card = new AuroraGlassCard { Width = 520, Padding = new Thickness(22), SpotlightEnabled = true };
        var sp = new StackPanel { Spacing = 12 };

        var titleRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 10 };
        titleRow.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.LockHardcore, Size = 22, VerticalAlignment = VerticalAlignment.Center });
        titleRow.Children.Add(new TextBlock
        {
            Text = LocalizationService.T("HcModalTitle"),
            FontSize = 17,
            FontWeight = FontWeight.Black,
            Foreground = new SolidColorBrush(Color.Parse("#FACC15")),
            VerticalAlignment = VerticalAlignment.Center
        });
        sp.Children.Add(titleRow);

        sp.Children.Add(new TextBlock
        {
            Text = LocalizationService.T("HcModalBody"),
            FontSize = 12.5,
            Foreground = StormThemeBrushes.PrimaryText,
            TextWrapping = TextWrapping.Wrap
        });

        var locksBox = new Border
        {
            Padding = new Thickness(12, 10),
            CornerRadius = new CornerRadius(10),
            Background = StormThemeBrushes.RowSurface,
            BorderBrush = new SolidColorBrush(Color.Parse("#FACC15")),
            BorderThickness = new Thickness(1),
            Child = new StackPanel
            {
                Spacing = 4,
                Children =
                {
                    new TextBlock { Text = LocalizationService.T("HcModalLock1"), FontSize = 12, Foreground = StormThemeBrushes.SecondaryText },
                    new TextBlock { Text = LocalizationService.T("HcModalLock2"), FontSize = 12, Foreground = StormThemeBrushes.SecondaryText },
                    new TextBlock { Text = LocalizationService.T("HcModalLock3"), FontSize = 12, Foreground = StormThemeBrushes.SecondaryText },
                    new TextBlock { Text = LocalizationService.T("HcModalLock4"), FontSize = 12, Foreground = StormThemeBrushes.SecondaryText }
                }
            }
        };
        sp.Children.Add(locksBox);

        var btnRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 10, HorizontalAlignment = HorizontalAlignment.Right, Margin = new Thickness(0, 4, 0, 0) };
        var cancelBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(14, 0) };
        cancelBtn.Content = new TextBlock { Text = LocalizationService.T("HcModalCancel"), VerticalAlignment = VerticalAlignment.Center };
        cancelBtn.Click += (_, _) =>
        {
            if (resolved) return;
            resolved = true;
            _modalHost.Closed -= OnHostClosed;
            _modalHost.Dismiss();
            onCancel?.Invoke();
        };

        var confirmBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(16, 0) };
        confirmBtn.Content = new TextBlock { Text = LocalizationService.T("HcModalConfirm"), FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
        confirmBtn.Click += (_, _) =>
        {
            if (resolved) return;
            resolved = true;
            _modalHost.Closed -= OnHostClosed;
            _modalHost.Dismiss();
            onConfirm();
        };

        btnRow.Children.Add(cancelBtn);
        btnRow.Children.Add(confirmBtn);
        sp.Children.Add(btnRow);

        card.Content = sp;
        _modalHost.Show(card);
    }

    private async Task PickAndOpenDiscAsync()
    {
        var top = TopLevel.GetTopLevel(this);
        if (top?.StorageProvider == null) return;
        var files = await top.StorageProvider.OpenFilePickerAsync(new FilePickerOpenOptions
        {
            Title = LocalizationService.T("MenuOpenDisc"),
            AllowMultiple = false,
            FileTypeFilter =
            [
                new FilePickerFileType("Sega Saturn Disc Images") { Patterns = ["*.chd", "*.cue", "*.ccd", "*.iso", "*.mds", "*.mdf", "*.m3u", "*.zip", "*.7z", "*.rar"] },
                FilePickerFileTypes.All
            ]
        });
        string? path = files.Count > 0 ? files[0].TryGetLocalPath() : null;
        if (!string.IsNullOrWhiteSpace(path) && File.Exists(path)) StormSaturnUiState.Instance.StartGameFromPath(path);
    }

    private async Task PickAndScanFolderAsync()
    {
        var top = TopLevel.GetTopLevel(this);
        if (top?.StorageProvider == null) return;
        var folders = await top.StorageProvider.OpenFolderPickerAsync(new FolderPickerOpenOptions { Title = LocalizationService.T("MenuScanFolder"), AllowMultiple = false });
        string? folder = folders.Count > 0 ? folders[0].TryGetLocalPath() : null;
        if (!string.IsNullOrWhiteSpace(folder) && Directory.Exists(folder))
        {
            if (!StormSaturnUiState.Instance.Settings.GameDirectories.Contains(folder, StringComparer.OrdinalIgnoreCase))
            {
                StormSaturnUiState.Instance.Settings.GameDirectories.Add(folder);
                StormSaturnUiState.Instance.SaveSettings();
            }
            await StormSaturnUiState.Instance.Library.ScanDirectoriesAsync(StormSaturnUiState.Instance.Settings.GameDirectories);
        }
    }

    private async Task CheckUpdatesAsync(bool manual)
    {
        StormUpdateModal? modal = null;
        if (manual)
        {
            modal = new StormUpdateModal(StormUpdateModal.UpdateModalMode.Checking, onRetry: () => _ = CheckUpdatesAsync(true));
            modal.CloseRequested += () => _modalHost.Dismiss();
            _modalHost.Show(modal);
        }

        try
        {
            var curVer = StormUpdateService.TryParseVersion(LocalizationService.AppVersion, out var parsed) ? parsed : new Version(1, 0, 0);
            var res = await StormSaturnUiState.Instance.UpdateService.CheckForUpdateAsync(curVer, StormSaturnUiState.Instance.Settings.DefaultUpdateSource);
            Dispatcher.UIThread.Post(() =>
            {
                if (res.IsUpdateAvailable)
                {
                    string latestClean = StormUpdateService.StripVersionPrefix(res.LatestVersion.ToString(3));
                    if (!manual && string.Equals(StormSaturnUiState.Instance.Settings.SkippedUpdateVersion, latestClean, StringComparison.OrdinalIgnoreCase))
                    {
                        return;
                    }
                    if (modal == null)
                    {
                        modal = new StormUpdateModal(StormUpdateModal.UpdateModalMode.UpdateAvailable, res, () => _ = CheckUpdatesAsync(true));
                        modal.CloseRequested += () => _modalHost.Dismiss();
                        _modalHost.Show(modal);
                    }
                    else modal.UpdateState(StormUpdateModal.UpdateModalMode.UpdateAvailable, res);
                }
                else if (manual && modal != null)
                {
                    modal.UpdateState(res.CheckSucceeded ? StormUpdateModal.UpdateModalMode.UpToDate : StormUpdateModal.UpdateModalMode.Error, res);
                }
            });
        }
        catch (Exception ex)
        {
            if (manual && modal != null)
            {
                var curVer = new Version(1, 0, 0);
                Dispatcher.UIThread.Post(() =>
                    modal.UpdateState(StormUpdateModal.UpdateModalMode.Error, new StormUpdateCheckResult(false, curVer, curVer, string.Empty, string.Empty, null, "None", CheckSucceeded: false, ErrorMessage: ex.Message)));
            }
        }
    }

    private void OnNavChanged(NavSectionKind section)
    {
        if (StormSaturnUiState.Instance.IsEmulationActive) return;
        _libraryView.IsVisible = section is NavSectionKind.Library or NavSectionKind.Favorites or NavSectionKind.Recent;
        _storeView.IsVisible = section == NavSectionKind.Store;
        _skinsView.IsVisible = section == NavSectionKind.Skins;
        _achievementsView.IsVisible = section == NavSectionKind.Achievements;
        _netplayView.IsVisible = section == NavSectionKind.Netplay;
        _statsView.IsVisible = section == NavSectionKind.Stats;
        _settingsView.IsVisible = section == NavSectionKind.Settings;
        if (_storeView.IsVisible) _ = _storeView.EnsureLoadedAsync();
        if (_skinsView.IsVisible) _skinsView.RefreshBody();
        if (_achievementsView.IsVisible) _achievementsView.RefreshData();
        if (_statsView.IsVisible) _statsView.Refresh();
    }

    private void SwitchToEmulation(bool active)
    {
        var sec = StormSaturnUiState.Instance.ActiveNavSection;
        _emulationView.IsVisible = active && !StormSaturnUiState.Instance.Emulator.IsStandaloneRunning;
        bool showShell = !active || StormSaturnUiState.Instance.Emulator.IsStandaloneRunning;
        _bodyHeaderGrid.IsVisible = showShell;
        _libraryView.IsVisible = showShell && sec is NavSectionKind.Library or NavSectionKind.Favorites or NavSectionKind.Recent;
        _storeView.IsVisible = showShell && sec == NavSectionKind.Store;
        _skinsView.IsVisible = showShell && sec == NavSectionKind.Skins;
        _achievementsView.IsVisible = showShell && sec == NavSectionKind.Achievements;
        _netplayView.IsVisible = showShell && sec == NavSectionKind.Netplay;
        _statsView.IsVisible = showShell && sec == NavSectionKind.Stats;
        _settingsView.IsVisible = showShell && sec == NavSectionKind.Settings;
        UpdateResponsiveChrome();
        if (_emulationView.IsVisible) _emulationView.Focus();
    }

    private void OnFullscreenChanged(bool isFs)
    {
        if (_titleBar != null) _titleBar.IsVisible = !isFs;
        _statusBar.IsVisible = !isFs;
        if (!isFs) { _bodyHeaderGrid.IsVisible = !StormSaturnUiState.Instance.IsEmulationActive; UpdateResponsiveChrome(); }
    }

    private void UpdateResponsiveChrome()
    {
        double w = Bounds.Width;
        if (w <= 0) return;
        bool emu = _emulationView.IsVisible;
        bool desktop = w >= 840;
        _navRail.IsVisible = !emu && desktop;
        _navDock.IsVisible = !emu && !desktop;
        _centerGrid.Margin = _navDock.IsVisible ? new Thickness(0, 0, 0, 76) : new Thickness(0);
    }

    private void OpenTvCalibrationViewer(int totalRows)
    {
        if (_tvCalViewer != null) return;
        var viewer = new StormTvCalibrationViewerOverlay();
        viewer.Closed += () =>
        {
            Children.Remove(viewer);
            _tvCalViewer = null;
            _tvCalBg.RefreshState();
            Focus();
        };
        _tvCalViewer = viewer;
        Children.Add(viewer);
        Grid.SetRowSpan(viewer, totalRows);
        viewer.Focus();
    }

    public bool TryDismissOpenModal()
    {
        if (_tvCalViewer != null)
        {
            Children.Remove(_tvCalViewer);
            _tvCalViewer = null;
            _tvCalBg.RefreshState();
            Focus();
            return true;
        }
        if (!_modalHost.IsOpen) return false;
        if (_modalHost.Content is StormUpdateModal upd) upd.RequestSafeClose();
        else _modalHost.Dismiss();
        return true;
    }

    protected override void OnPropertyChanged(AvaloniaPropertyChangedEventArgs change)
    {
        base.OnPropertyChanged(change);
        if (change.Property == BoundsProperty) UpdateResponsiveChrome();
    }

    private void OnRootKeyDown(object? sender, KeyEventArgs e)
    {
        if (e.Key == Key.Escape && TryDismissOpenModal()) e.Handled = true;
    }

    private void OnDrop(object? sender, DragEventArgs e)
    {
        _dropOverlay.IsVisible = false;
        var files = e.DataTransfer?.TryGetFiles();
        if (files == null) return;
        foreach (var item in files)
        {
            string? path = item.TryGetLocalPath();
            if (string.IsNullOrWhiteSpace(path)) continue;
            if (Directory.Exists(path)) _ = StormSaturnUiState.Instance.Library.ScanDirectoriesAsync([path]);
            else if (File.Exists(path) && SaturnLibraryService.IsSupportedDiscExtension(path))
            {
                StormSaturnUiState.Instance.StartGameFromPath(path);
                break;
            }
        }
    }
}
