// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Interactivity;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Platform;
using Storm.AuroraFluid.Kit.Themes;
using StormSaturn.Core.Localization;
using StormSaturn.UI.Common;
using StormSaturn.UI.Views;
using StormSaturn.UI.Views.TitleBar;

namespace StormSaturn.UI.Windows;

public sealed class StormSaturnMainWindow : Window
{
    private readonly AuroraScaledLayoutControl _scaledHost;
    private readonly StormSaturnMainView _mainView;
    private readonly CustomTitleBar _titleBar;
    private double _lastWorkW = 1920;
    private double _lastWorkH = 1040;
    private WindowState _preFullscreenState = WindowState.Normal;

    public StormSaturnMainView MainView => _mainView;

    public StormSaturnMainWindow()
    {
        var cfg = StormSaturnUiState.Instance.Settings;
        Title = $"STORM SATURN {LocalizationService.AppVersion}";
        MinWidth = 1020;
        MinHeight = 640;
        Width = Math.Clamp(cfg.WindowWidth > 0 ? cfg.WindowWidth : 1380, MinWidth, 3840);
        Height = Math.Clamp(cfg.WindowHeight > 0 ? cfg.WindowHeight : 860, MinHeight, 2160);
        WindowStartupLocation = WindowStartupLocation.CenterScreen;

        WindowDecorations = WindowDecorations.BorderOnly;
        ExtendClientAreaToDecorationsHint = true;
        ExtendClientAreaTitleBarHeightHint = 42;

        string iconPath = Path.Combine(AppContext.BaseDirectory, "assets", "AppIcon.ico");
        if (File.Exists(iconPath))
        {
            try { Icon = new WindowIcon(iconPath); } catch { }
        }

        UpdateThemeBackground();
        AuroraThemeManager.Instance.ThemeChanged += _ => UpdateThemeBackground();

        var rootShell = new Grid { RowDefinitions = new RowDefinitions("Auto,*") };
        _titleBar = new CustomTitleBar(this);
        rootShell.Children.Add(_titleBar);

        _mainView = new StormSaturnMainView(this, includeTitleBar: false);
        _scaledHost = new AuroraScaledLayoutControl { Child = _mainView };
        rootShell.Children.Add(_scaledHost);
        Grid.SetRow(_scaledHost, 1);
        Content = rootShell;

        StormSaturnUiState.Instance.UiScaleChanged += ApplyUiScale;
        StormSaturnUiState.Instance.FullscreenToggled += ToggleFullscreen;
        StormSaturnUiState.Instance.FullscreenChanged += fs => _titleBar.IsVisible = !fs;

        PropertyChanged += (_, ch) => { if (ch.Property == WindowStateProperty) UpdateWindowChrome(); };
        AddHandler(KeyDownEvent, OnWindowTunnelKeyDown, RoutingStrategies.Tunnel);

        Opened += OnWindowOpened;
        Closing += OnWindowClosing;
        KeyDown += OnWindowKeyDown;
    }

    private void UpdateWindowChrome()
    {
        bool max = WindowState == WindowState.Maximized;
        Padding = max ? OffScreenMargin : new Thickness(0);
        _titleBar.UpdateMaximizeIcon(max);
    }

    private void OnWindowOpened(object? sender, EventArgs e)
    {
        nint hwnd = TryGetPlatformHandle()?.Handle ?? IntPtr.Zero;
        if (hwnd != IntPtr.Zero)
        {
            AuroraWin32Interop.ApplyDwmDarkMode(hwnd, AuroraThemeManager.Instance.CurrentTheme.IsDark, enableMica: true);
            AuroraWin32Interop.EnableElevatedDragDropBypass(hwnd);
        }

        var screen = Screens.ScreenFromWindow(this) ?? Screens.Primary;
        if (screen != null)
        {
            double dpi = Math.Max(1.0, screen.Scaling);
            _lastWorkW = screen.WorkingArea.Width / dpi;
            _lastWorkH = screen.WorkingArea.Height / dpi;

            if (StormSaturnUiState.Instance.Settings.WindowMaximized) WindowState = WindowState.Maximized;
            else
            {
                if (Width > Math.Max(MinWidth, _lastWorkW)) Width = Math.Max(MinWidth, _lastWorkW);
                if (Height > Math.Max(MinHeight, _lastWorkH)) Height = Math.Max(MinHeight, _lastWorkH);
            }
        }
        UpdateWindowChrome();
        ApplyUiScale();
    }

    private void OnWindowClosing(object? sender, WindowClosingEventArgs e)
    {
        var cfg = StormSaturnUiState.Instance.Settings;
        if (WindowState != WindowState.FullScreen) cfg.WindowMaximized = WindowState == WindowState.Maximized;
        if (WindowState == WindowState.Normal && Bounds.Width >= MinWidth && Bounds.Height >= MinHeight)
        {
            cfg.WindowWidth = Math.Round(Bounds.Width);
            cfg.WindowHeight = Math.Round(Bounds.Height);
        }
        StormSaturnUiState.Instance.SaveSettings();
        if (AuroraTrayManager.Instance.IsExitRequestedFromTray)
        {
            StormSaturnUiState.Instance.StopEmulation();
            StormSaturnUiState.Instance.Emulator.Dispose();
        }
    }

    private void OnWindowTunnelKeyDown(object? sender, KeyEventArgs e)
    {
        if (e.Key == Key.Escape && _mainView.TryDismissOpenModal()) e.Handled = true;
    }

    private void ApplyUiScale()
    {
        double cfg = StormSaturnUiState.Instance.Settings.UiScaleFactor;
        _scaledHost.Scale = cfg > 0.05
            ? Math.Clamp(cfg, 0.75, 1.50)
            : (_lastWorkW < 1100 || _lastWorkH < 680 ? 0.90 : (_lastWorkW >= 2200 && _lastWorkH >= 1200 ? 1.12 : 1.0));
    }

    private void ToggleFullscreen()
    {
        if (WindowState == WindowState.FullScreen)
        {
            WindowState = _preFullscreenState;
            StormSaturnUiState.Instance.SetFullscreen(false);
        }
        else
        {
            _preFullscreenState = WindowState == WindowState.Minimized ? WindowState.Normal : WindowState;
            WindowState = WindowState.FullScreen;
            StormSaturnUiState.Instance.SetFullscreen(true);
        }
    }

    private void OnWindowKeyDown(object? sender, KeyEventArgs e)
    {
        if (e.Key == Key.F11 || (e.Key == Key.Enter && e.KeyModifiers.HasFlag(KeyModifiers.Alt)))
        {
            ToggleFullscreen();
            e.Handled = true;
        }
    }

    private void UpdateThemeBackground()
    {
        var theme = AuroraThemeManager.Instance.CurrentTheme;
        Background = theme.BackgroundBrush;
        nint hwnd = TryGetPlatformHandle()?.Handle ?? IntPtr.Zero;
        if (hwnd != IntPtr.Zero) AuroraWin32Interop.ApplyDwmDarkMode(hwnd, theme.IsDark, enableMica: true);
    }
}
