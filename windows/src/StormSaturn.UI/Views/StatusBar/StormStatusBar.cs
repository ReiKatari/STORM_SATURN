// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Icons;
using StormSaturn.Core.Engine;
using StormSaturn.Core.Localization;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.StatusBar;

public sealed class StormStatusBar : Border
{
    private readonly TextBlock _countText;
    private readonly TextBlock _audioText;
    private readonly TextBlock _statusText;
    private readonly TextBlock _clockText;
    private readonly DispatcherTimer _timer;
    private long _lastMetricsTick;
    private long _notifUntilTick;

    public StormStatusBar()
    {
        Height = 28;
        BorderThickness = new Thickness(0, 1, 0, 0);
        Padding = new Thickness(14, 0);

        var grid = new Grid { ColumnDefinitions = new ColumnDefinitions("Auto,*,Auto") };
        var left = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 6, VerticalAlignment = VerticalAlignment.Center };
        left.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.LibraryGrid, Size = 13, VerticalAlignment = VerticalAlignment.Center });
        _countText = new TextBlock { Text = LocalizationService.FormatLibraryCount(0), FontSize = 11, VerticalAlignment = VerticalAlignment.Center };
        left.Children.Add(_countText);
        grid.Children.Add(left);

        var mid = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 16, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        var aRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 4 };
        aRow.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.AudioWaveDsp, Size = 13, VerticalAlignment = VerticalAlignment.Center });
        _audioText = new TextBlock { Text = LocalizationService.T("StatusAudioDsp"), FontSize = 10.5, VerticalAlignment = VerticalAlignment.Center };
        aRow.Children.Add(_audioText);
        mid.Children.Add(aRow);

        var sRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 4 };
        sRow.Children.Add(new AuroraVectorIcon { Kind = AuroraIconKind.ShieldVerified, Size = 13, VerticalAlignment = VerticalAlignment.Center });
        _statusText = new TextBlock { Text = LocalizationService.T("StatusEnginesReady"), FontSize = 10.5, VerticalAlignment = VerticalAlignment.Center };
        sRow.Children.Add(_statusText);
        mid.Children.Add(sRow);
        grid.Children.Add(mid);
        Grid.SetColumn(mid, 1);

        _clockText = new TextBlock { Text = $"{DateTime.Now:dd.MM.yyyy HH:mm}", FontSize = 11, VerticalAlignment = VerticalAlignment.Center };
        grid.Children.Add(_clockText);
        Grid.SetColumn(_clockText, 2);
        Child = grid;

        _timer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
        _timer.Tick += (_, _) => _clockText.Text = $"{DateTime.Now:dd.MM.yyyy HH:mm}";
        _timer.Start();

        StormSaturnUiState.Instance.Library.LibraryChanged += UpdateCount;
        StormSaturnUiState.Instance.FilterChanged += UpdateCount;
        LocalizationService.LanguageChanged += _ => Dispatcher.UIThread.Post(ApplyLocalization);
        StormSaturnUiState.Instance.StatusNotification += msg =>
        {
            if (string.IsNullOrWhiteSpace(msg)) return;
            Dispatcher.UIThread.Post(() =>
            {
                _notifUntilTick = Environment.TickCount64 + 4000;
                _statusText.Text = msg;
                DispatcherTimer.RunOnce(() =>
                {
                    if (Environment.TickCount64 >= _notifUntilTick) ResetIdleStatus();
                }, TimeSpan.FromSeconds(4));
            });
        };

        AttachedToVisualTree += (_, _) =>
        {
            StormSaturnUiState.Instance.Emulator.FrameCompleted -= OnFrame;
            StormSaturnUiState.Instance.Emulator.FrameCompleted += OnFrame;
        };
        DetachedFromVisualTree += (_, _) =>
        {
            StormSaturnUiState.Instance.Emulator.FrameCompleted -= OnFrame;
        };

        StormThemeBrushes.BindTheme(this, () =>
        {
            Background = StormThemeBrushes.ChromeSurface;
            BorderBrush = StormThemeBrushes.SubtleBorder;
            _countText.Foreground = StormThemeBrushes.BodyText;
            _audioText.Foreground = StormThemeBrushes.IsDark ? StormThemeBrushes.Accent : new SolidColorBrush(Color.Parse("#0369A1"));
            _statusText.Foreground = StormThemeBrushes.IsDark ? StormThemeBrushes.AccentSecondary : StormThemeBrushes.PrimaryText;
            _clockText.Foreground = StormThemeBrushes.SecondaryText;
        });

        UpdateCount();
    }

    private void ApplyLocalization()
    {
        _audioText.Text = LocalizationService.T("StatusAudioDsp");
        if (Environment.TickCount64 >= _notifUntilTick) ResetIdleStatus();
        UpdateCount();
    }

    private void OnFrame(SaturnFrameMetrics m)
    {
        if (Environment.TickCount64 < _notifUntilTick) return;
        long now = Environment.TickCount64;
        long prev = Interlocked.Read(ref _lastMetricsTick);
        if (now - prev < 250 || Interlocked.CompareExchange(ref _lastMetricsTick, now, prev) != prev) return;
        Dispatcher.UIThread.Post(() =>
        {
            if (StormSaturnUiState.Instance.IsEmulationActive && Environment.TickCount64 >= _notifUntilTick)
                _statusText.Text = $"{m.ActiveCore} | {m.MeasuredFps:0.0} FPS | {m.FrameTimeMs:0.1} ms";
        });
    }

    private void ResetIdleStatus()
    {
        _statusText.Text = StormSaturnUiState.Instance.IsEmulationActive
            ? StormSaturnUiState.Instance.Emulator.ActiveCoreName
            : LocalizationService.T("StatusEnginesReady");
    }

    private void UpdateCount()
    {
        if (!Dispatcher.UIThread.CheckAccess()) { Dispatcher.UIThread.Post(UpdateCount); return; }
        int count = StormSaturnUiState.Instance.GetFilteredGames().Count;
        _countText.Text = LocalizationService.FormatLibraryCount(count);
    }
}
