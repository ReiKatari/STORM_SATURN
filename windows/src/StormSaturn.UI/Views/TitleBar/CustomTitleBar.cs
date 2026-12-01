// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Threading;
using Avalonia.VisualTree;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Services;
using Storm.AuroraFluid.Kit.Themes;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Engine;
using StormSaturn.Core.Localization;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.TitleBar;

public sealed class CustomTitleBar : Grid
{
    private readonly Window? _hostWindow;
    private readonly Border _corePill;
    private readonly Border _fpsPill;
    private readonly Border _themePill;
    private readonly TextBlock _titleBrand;
    private readonly TextBlock _versionLabel;
    private readonly TextBlock _coreText;
    private readonly TextBlock _fpsText;
    private readonly TextBlock _themeLabelText;
    private readonly Button _minBtn;
    private readonly Button _maxBtn;
    private readonly Button _closeBtn;
    private readonly AuroraVectorIcon _minIcon;
    private readonly AuroraVectorIcon _maxIcon;
    private readonly AuroraVectorIcon _closeIcon;
    private bool _isCloseHovered;
    private long _lastFpsPostTickMs;

    public CustomTitleBar(Window? hostWindow = null)
    {
        _hostWindow = hostWindow;
        Height = 42;
        Background = Brushes.Transparent;
        VerticalAlignment = VerticalAlignment.Top;
        ColumnDefinitions = new ColumnDefinitions("Auto,Auto,*,Auto");

        var titleStack = new StackPanel
        {
            Orientation = Orientation.Horizontal,
            VerticalAlignment = VerticalAlignment.Center,
            Margin = new Thickness(14, 0, 16, 0),
            Spacing = 6
        };
        titleStack.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.RomCartridge, Size = 18, VerticalAlignment = VerticalAlignment.Center });
        _titleBrand = new TextBlock { Text = "STORM SATURN", FontSize = 13, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.Accent, VerticalAlignment = VerticalAlignment.Center };
        _versionLabel = new TextBlock { Text = LocalizationService.AppVersion, FontSize = 11, FontWeight = FontWeight.SemiBold, Foreground = StormThemeBrushes.SecondaryText, VerticalAlignment = VerticalAlignment.Center };
        titleStack.Children.Add(_titleBrand);
        titleStack.Children.Add(_versionLabel);
        SetColumn(titleStack, 0);
        Children.Add(titleStack);

        var badgesStack = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center, Spacing = 8 };
        _coreText = new TextBlock { Text = "STORM Unified Core", FontSize = 10.5, FontWeight = FontWeight.Medium, VerticalAlignment = VerticalAlignment.Center };
        _corePill = CreatePill(AuroraIconKind.ShaderPrism, _coreText, Color.Parse("#10B981"));
        badgesStack.Children.Add(_corePill);

        _fpsText = new TextBlock { Text = "Ready", FontSize = 11, FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
        _fpsPill = CreatePill(AuroraIconKind.SpeedGauge, _fpsText, Color.Parse("#06B6D4"));
        badgesStack.Children.Add(_fpsPill);

        _themeLabelText = new TextBlock { Text = AuroraThemeManager.Instance.CurrentTheme.DisplayName, FontSize = 10.5, FontWeight = FontWeight.Medium, VerticalAlignment = VerticalAlignment.Center };
        _themePill = CreatePill(AuroraIconKind.ThemePalette, _themeLabelText, Color.Parse("#A855F7"));
        _themePill.Cursor = new Cursor(StandardCursorType.Hand);
        _themePill.PointerPressed += (_, e) =>
        {
            e.Handled = true;
            AuroraTactileFeedbackService.Instance.PlayClick();
            CycleTheme();
        };
        badgesStack.Children.Add(_themePill);
        SetColumn(badgesStack, 1);
        Children.Add(badgesStack);

        var winControls = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Stretch };
        (_minBtn, _minIcon) = CreateWinBtn(AuroraIconKind.WindowMinimize, () =>
        {
            var w = _hostWindow ?? VisualRoot as Window;
            if (w != null) w.WindowState = WindowState.Minimized;
        }, false);
        (_maxBtn, _maxIcon) = CreateWinBtn(AuroraIconKind.WindowMaximize, ToggleMaximize, false);
        (_closeBtn, _closeIcon) = CreateWinBtn(AuroraIconKind.WindowClose, () => (_hostWindow ?? VisualRoot as Window)?.Close(), true);

        _closeBtn.PointerEntered += (_, _) => { _isCloseHovered = true; _closeIcon.CustomColorOverride = Brushes.White; };
        _closeBtn.PointerExited += (_, _) => { _isCloseHovered = false; _closeIcon.CustomColorOverride = null; };
        winControls.Children.Add(_minBtn);
        winControls.Children.Add(_maxBtn);
        winControls.Children.Add(_closeBtn);
        SetColumn(winControls, 3);
        Children.Add(winControls);

        PointerPressed += OnTitleBarPointerPressed;
        DoubleTapped += (_, e) => { if (!IsInteractiveSource(e.Source as Visual)) { ToggleMaximize(); e.Handled = true; } };

        AttachedToVisualTree += (_, _) =>
        {
            AuroraThemeManager.Instance.ThemeChanged -= OnThemeChanged;
            AuroraThemeManager.Instance.ThemeChanged += OnThemeChanged;
            StormSaturnUiState.Instance.Emulator.FrameCompleted -= OnFrameCompleted;
            StormSaturnUiState.Instance.Emulator.FrameCompleted += OnFrameCompleted;
            StormSaturnUiState.Instance.EmulationStarted -= OnEmuChanged;
            StormSaturnUiState.Instance.EmulationStarted += OnEmuChanged;
            StormSaturnUiState.Instance.EmulationStopped -= RefreshStatus;
            StormSaturnUiState.Instance.EmulationStopped += RefreshStatus;
            LocalizationService.LanguageChanged -= OnLanguageChanged;
            LocalizationService.LanguageChanged += OnLanguageChanged;
            ApplyTheme(AuroraThemeManager.Instance.CurrentTheme);
            RefreshStatus();
        };

        DetachedFromVisualTree += (_, _) =>
        {
            AuroraThemeManager.Instance.ThemeChanged -= OnThemeChanged;
            StormSaturnUiState.Instance.Emulator.FrameCompleted -= OnFrameCompleted;
            StormSaturnUiState.Instance.EmulationStarted -= OnEmuChanged;
            StormSaturnUiState.Instance.EmulationStopped -= RefreshStatus;
            LocalizationService.LanguageChanged -= OnLanguageChanged;
        };

        ApplyTheme(AuroraThemeManager.Instance.CurrentTheme);
        RefreshStatus();
    }

    public void UpdateMaximizeIcon(bool isMaximized) =>
        _maxIcon.Kind = isMaximized ? AuroraIconKind.WindowRestore : AuroraIconKind.WindowMaximize;

    private void OnTitleBarPointerPressed(object? sender, PointerPressedEventArgs e)
    {
        if (!e.GetCurrentPoint(this).Properties.IsLeftButtonPressed || IsInteractiveSource(e.Source as Visual)) return;
        if (e.ClickCount >= 2) { ToggleMaximize(); e.Handled = true; }
        else (_hostWindow ?? VisualRoot as Window)?.BeginMoveDrag(e);
    }

    private bool IsInteractiveSource(Visual? source)
        => IsDescendantOrSelf(source, _themePill) || IsDescendantOrSelf(source, _minBtn) || IsDescendantOrSelf(source, _maxBtn) || IsDescendantOrSelf(source, _closeBtn);

    private static bool IsDescendantOrSelf(Visual? node, Visual target)
    {
        while (node != null) { if (ReferenceEquals(node, target)) return true; node = node.GetVisualParent(); }
        return false;
    }

    private void OnThemeChanged(AuroraThemeDefinition theme) => Dispatcher.UIThread.Post(() => ApplyTheme(theme));
    private void OnEmuChanged(SaturnGameRecord _) => Dispatcher.UIThread.Post(RefreshStatus);
    private void OnLanguageChanged(string _) => Dispatcher.UIThread.Post(RefreshStatus);

    private void ApplyTheme(AuroraThemeDefinition theme)
    {
        _themeLabelText.Text = theme.DisplayName;
        _themeLabelText.Foreground = StormThemeBrushes.PrimaryText;
        _coreText.Foreground = StormThemeBrushes.PrimaryText;
        _fpsText.Foreground = theme.IsDark ? new SolidColorBrush(Color.Parse("#22D3EE")) : new SolidColorBrush(Color.Parse("#0369A1"));
        _titleBrand.Foreground = StormThemeBrushes.Accent;
        _versionLabel.Foreground = StormThemeBrushes.SecondaryText;

        UpdatePillChrome(_corePill, Color.Parse("#10B981"), theme.IsDark);
        UpdatePillChrome(_fpsPill, Color.Parse("#06B6D4"), theme.IsDark);
        UpdatePillChrome(_themePill, Color.Parse("#A855F7"), theme.IsDark);

        var hov = new SolidColorBrush(theme.IsDark ? Color.Parse("#22FFFFFF") : Color.Parse("#16000000"));
        var prs = new SolidColorBrush(theme.IsDark ? Color.Parse("#33FFFFFF") : Color.Parse("#24000000"));
        ApplyCapBrushes(_minBtn, hov, prs);
        ApplyCapBrushes(_maxBtn, hov, prs);
        ApplyCapBrushes(_closeBtn, new SolidColorBrush(Color.Parse("#E81123")), new SolidColorBrush(Color.Parse("#C40E1D")));
        _minIcon.CustomColorOverride = null;
        _maxIcon.CustomColorOverride = null;
        _closeIcon.CustomColorOverride = _isCloseHovered ? Brushes.White : null;
    }

    private static void UpdatePillChrome(Border pill, Color accent, bool isDark)
    {
        pill.Background = new SolidColorBrush(Color.FromArgb(isDark ? (byte)35 : (byte)24, accent.R, accent.G, accent.B));
        pill.BorderBrush = new SolidColorBrush(Color.FromArgb(isDark ? (byte)90 : (byte)115, accent.R, accent.G, accent.B));
    }

    private static void ApplyCapBrushes(Button btn, IBrush hov, IBrush prs)
    {
        btn.Background = Brushes.Transparent;
        btn.Resources["ButtonBackground"] = Brushes.Transparent;
        btn.Resources["ButtonBackgroundPointerOver"] = hov;
        btn.Resources["ButtonBackgroundPressed"] = prs;
    }

    private void OnFrameCompleted(SaturnFrameMetrics m)
    {
        long now = Environment.TickCount64;
        long prev = Interlocked.Read(ref _lastFpsPostTickMs);
        if (now - prev < 240) return;
        if (Interlocked.CompareExchange(ref _lastFpsPostTickMs, now, prev) != prev) return;
        Dispatcher.UIThread.Post(() =>
        {
            if (!StormSaturnUiState.Instance.IsEmulationActive) return;
            _fpsText.Text = m.MeasuredFps > 0.1 ? $"{m.MeasuredFps:0.0} FPS" : "59.9 FPS";
            _coreText.Text = $"{m.ActiveCore} | {m.Width}x{m.Height}";
        });
    }

    private void RefreshStatus()
    {
        if (StormSaturnUiState.Instance.IsEmulationActive)
        {
            var m = StormSaturnUiState.Instance.LastMetrics;
            _fpsText.Text = m.MeasuredFps > 0.1 ? $"{m.MeasuredFps:0.0} FPS" : "59.9 FPS";
            _coreText.Text = string.IsNullOrWhiteSpace(m.ActiveCore) ? StormSaturnUiState.Instance.Emulator.ActiveCoreName : $"{m.ActiveCore} | {m.Width}x{m.Height}";
        }
        else
        {
            _fpsText.Text = LocalizationService.T("TrayReady");
            _coreText.Text = SaturnCoreCatalog.GetDescriptor(StormSaturnUiState.Instance.Settings.PreferredCore).DisplayName;
        }
    }

    protected override void OnPropertyChanged(AvaloniaPropertyChangedEventArgs change)
    {
        base.OnPropertyChanged(change);
        if (change.Property == BoundsProperty && Bounds.Width > 0) _corePill.IsVisible = Bounds.Width >= 780;
    }

    private void ToggleMaximize()
    {
        var w = _hostWindow ?? VisualRoot as Window;
        if (w != null) w.WindowState = w.WindowState == WindowState.Maximized ? WindowState.Normal : WindowState.Maximized;
    }

    private static void CycleTheme()
    {
        string[] themes =
        [
            AuroraThemeManager.ThemeMidnight, AuroraThemeManager.ThemeNight, AuroraThemeManager.ThemeDark,
            AuroraThemeManager.ThemeDay, AuroraThemeManager.ThemeFantasy, AuroraThemeManager.ThemeCyberpunk,
            AuroraThemeManager.ThemeWarhammer40K, AuroraThemeManager.ThemeElemental, AuroraThemeManager.ThemeStorm
        ];
        int idx = Array.IndexOf(themes, AuroraThemeManager.Instance.CurrentTheme.Id);
        string next = themes[(idx + 1) % themes.Length];
        AuroraThemeManager.Instance.ApplyTheme(next);
        StormSaturnUiState.Instance.Settings.Theme = "STORM " + next;
        StormSaturnUiState.Instance.SaveSettings();
    }

    private static Border CreatePill(AuroraIconKind icon, Control textControl, Color accent)
    {
        var stack = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 5, VerticalAlignment = VerticalAlignment.Center };
        stack.Children.Add(new AuroraVectorIcon { Kind = icon, Size = 13, VerticalAlignment = VerticalAlignment.Center });
        stack.Children.Add(textControl);
        return new Border
        {
            Background = new SolidColorBrush(Color.FromArgb(35, accent.R, accent.G, accent.B)),
            BorderBrush = new SolidColorBrush(Color.FromArgb(90, accent.R, accent.G, accent.B)),
            BorderThickness = new Thickness(1),
            CornerRadius = new CornerRadius(12),
            Padding = new Thickness(8, 3),
            VerticalAlignment = VerticalAlignment.Center,
            Child = stack
        };
    }

    private static (Button Button, AuroraVectorIcon Icon) CreateWinBtn(AuroraIconKind iconKind, Action action, bool isClose)
    {
        var icon = new AuroraVectorIcon { Kind = iconKind, Size = 12 };
        var btn = new Button
        {
            Width = 46,
            Height = 42,
            VerticalAlignment = VerticalAlignment.Stretch,
            Padding = new Thickness(0),
            Background = Brushes.Transparent,
            BorderThickness = new Thickness(0),
            CornerRadius = new CornerRadius(0),
            Cursor = new Cursor(StandardCursorType.Hand),
            HorizontalContentAlignment = HorizontalAlignment.Center,
            VerticalContentAlignment = VerticalAlignment.Center,
            Content = icon
        };
        btn.PointerEntered += (_, _) => btn.Background = isClose ? new SolidColorBrush(Color.Parse("#E81123")) : new SolidColorBrush(AuroraThemeManager.Instance.CurrentTheme.IsDark ? Color.Parse("#22FFFFFF") : Color.Parse("#16000000"));
        btn.PointerExited += (_, _) => btn.Background = Brushes.Transparent;
        btn.Click += (_, _) => { AuroraTactileFeedbackService.Instance.PlayClick(); action(); };
        return (btn, icon);
    }
}
