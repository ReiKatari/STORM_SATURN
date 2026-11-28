// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using System.Diagnostics;
using System.Reflection;
using Avalonia;
using Avalonia.Controls;
using Avalonia.Input;
using Avalonia.Layout;
using Avalonia.Media;
using Storm.AuroraFluid.Kit.Controls;
using Storm.AuroraFluid.Kit.Icons;
using Storm.AuroraFluid.Kit.Themes;
using StormSaturn.Core.Configuration;
using StormSaturn.Core.Engine;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Native;
using StormSaturn.Core.Subsystems;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Modals;

public sealed class DropImportOverlay : Border
{
    public DropImportOverlay()
    {
        IsHitTestVisible = false;
        Background = new SolidColorBrush(Color.FromArgb(200, 10, 14, 28));
        Child = new AuroraGlassCard
        {
            Width = 480,
            Padding = new Thickness(28),
            HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center,
            SpotlightEnabled = true,
            Content = new StackPanel
            {
                Spacing = 10,
                HorizontalAlignment = HorizontalAlignment.Center,
                Children =
                {
                    new AuroraVectorIcon { Kind = AuroraIconKind.ImportBox, Size = 42, HorizontalAlignment = HorizontalAlignment.Center },
                    new TextBlock { Text = LocalizationService.T("DropTitle"), FontSize = 18, FontWeight = FontWeight.Black, Foreground = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center },
                    new TextBlock { Text = ".chd / .cue / .ccd / .iso / .mds / .m3u / .zip / .7z", FontSize = 12, Foreground = new SolidColorBrush(Color.Parse("#CBD5E1")), HorizontalAlignment = HorizontalAlignment.Center }
                }
            }
        };
    }
}

public sealed class GameDetailsModal : AuroraGlassCard
{
    public event Action? CloseRequested;

    public GameDetailsModal(SaturnGameRecord game)
    {
        Width = 540;
        Padding = new Thickness(22);
        SpotlightEnabled = true;

        var s = StormSaturnUiState.Instance.Settings;
        var sp = new StackPanel { Spacing = 10 };
        sp.Children.Add(new TextBlock { Text = game.GetDisplayTitle(), FontSize = 18, FontWeight = FontWeight.Black, Foreground = StormThemeBrushes.PrimaryText, TextWrapping = TextWrapping.Wrap });
        sp.Children.Add(new TextBlock
        {
            Text = LocalizationService.F("DetailsMetaLine1Fmt", game.ProductId, game.Version, game.Region, game.Format),
            FontSize = 11.5,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap
        });
        sp.Children.Add(new TextBlock
        {
            Text = LocalizationService.F("DetailsMetaLine2Fmt", game.Maker, game.DiscNumber, game.DiscTotal, string.IsNullOrEmpty(game.RaHash) ? LocalizationService.T("DetailsHashPending") : game.RaHash),
            FontSize = 11,
            Foreground = StormThemeBrushes.SecondaryText,
            TextWrapping = TextWrapping.Wrap
        });
        sp.Children.Add(new TextBlock { Text = game.FilePath, FontSize = 10.5, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap });

        // Per-Game Core Override
        sp.Children.Add(new TextBlock { Text = LocalizationService.T("DetailsOverrideTitle"), FontSize = 12.5, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.Accent, Margin = new Thickness(0, 6, 0, 0) });
        var coreBox = new ComboBox { HorizontalAlignment = HorizontalAlignment.Stretch };
        coreBox.Items.Add(LocalizationService.F("DetailsGlobalDefaultFmt", SaturnCoreCatalog.GetDescriptor(s.PreferredCore).DisplayName));
        foreach (var c in SaturnCoreCatalog.AllCores) coreBox.Items.Add($"{c.DisplayName} - {(SaturnCoreCatalog.IsCoreAvailable(c.Id, s.YmirStandalonePath) ? LocalizationService.T("CoreStatusReady") : LocalizationService.T("CoreStatusMissing"))}");

        int selIdx = 0;
        if (s.PerGameCores.TryGetValue(game.FilePath, out int ovId))
        {
            int found = -1;
            for (int i = 0; i < SaturnCoreCatalog.AllCores.Count; i++)
            {
                if ((int)SaturnCoreCatalog.AllCores[i].Id == ovId) { found = i; break; }
            }
            if (found >= 0) selIdx = found + 1;
        }
        coreBox.SelectedIndex = selIdx;
        coreBox.SelectionChanged += (_, _) =>
        {
            if (coreBox.SelectedIndex <= 0) s.PerGameCores.Remove(game.FilePath);
            else s.PerGameCores[game.FilePath] = (int)SaturnCoreCatalog.AllCores[coreBox.SelectedIndex - 1].Id;
            StormSaturnUiState.Instance.SaveSettings(notify: true);
        };
        sp.Children.Add(coreBox);

        var row = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, HorizontalAlignment = HorizontalAlignment.Right, Margin = new Thickness(0, 8, 0, 0) };
        var playBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(16, 0) };
        playBtn.Content = new TextBlock { Text = LocalizationService.T("LaunchGame"), FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
        playBtn.Click += (_, _) => { CloseRequested?.Invoke(); StormSaturnUiState.Instance.StartEmulation(game); };
        row.Children.Add(playBtn);

        var closeBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(14, 0) };
        closeBtn.Content = new TextBlock { Text = LocalizationService.T("ActionClose"), VerticalAlignment = VerticalAlignment.Center };
        closeBtn.Click += (_, _) => CloseRequested?.Invoke();
        row.Children.Add(closeBtn);
        sp.Children.Add(row);

        Content = sp;
    }
}

public sealed class StormUpdateModal : AuroraGlassCard
{
    public enum UpdateModalMode { Checking, UpdateAvailable, UpToDate, Error }

    private readonly StackPanel _bodyHost;
    private readonly Action? _onRetry;
    private CancellationTokenSource? _cts;
    private bool _isDownloading;

    public event Action? CloseRequested;

    public StormUpdateModal(UpdateModalMode mode, StormUpdateCheckResult? result = null, Action? onRetry = null)
    {
        _onRetry = onRetry;
        Width = 560;
        MaxHeight = 640;
        Padding = new Thickness(20);
        SpotlightEnabled = true;
        _bodyHost = new StackPanel { Spacing = 12 };
        Content = _bodyHost;
        RenderState(mode, result);
    }

    public void UpdateState(UpdateModalMode mode, StormUpdateCheckResult? result = null) => RenderState(mode, result);

    public void RequestSafeClose()
    {
        if (_isDownloading) { _cts?.Cancel(); return; }
        CloseRequested?.Invoke();
    }

    private void RenderState(UpdateModalMode mode, StormUpdateCheckResult? res)
    {
        _bodyHost.Children.Clear();
        string curVer = StormUpdateService.StripVersionPrefix(
            Assembly.GetEntryAssembly()?.GetName().Version?.ToString(3) ?? LocalizationService.AppVersion);

        _bodyHost.Children.Add(new TextBlock { Text = $"STORM SATURN {curVer}", FontSize = 18, FontWeight = FontWeight.Black, Foreground = StormThemeBrushes.Accent });

        if (mode == UpdateModalMode.Checking)
        {
            _bodyHost.Children.Add(new TextBlock { Text = LocalizationService.T("UpdateChecking"), FontSize = 13, Foreground = StormThemeBrushes.PrimaryText });
        }
        else if (mode == UpdateModalMode.UpToDate)
        {
            _bodyHost.Children.Add(new TextBlock { Text = $"{LocalizationService.T("UpdateUpToDate")} ({curVer})", FontSize = 13, Foreground = StormThemeBrushes.PrimaryText });
        }
        else if (mode == UpdateModalMode.Error)
        {
            _bodyHost.Children.Add(new TextBlock { Text = res?.ErrorMessage ?? LocalizationService.T("UpdateFailed"), FontSize = 12.5, Foreground = new SolidColorBrush(Color.Parse("#FCA5A5")), TextWrapping = TextWrapping.Wrap });
        }
        else if (mode == UpdateModalMode.UpdateAvailable && res != null)
        {
            string latestClean = StormUpdateService.StripVersionPrefix(res.LatestVersion.ToString(3));
            _bodyHost.Children.Add(new TextBlock { Text = $"{LocalizationService.T("UpdateAvailable")}: {latestClean} ({res.SourceMirror})", FontSize = 14, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText });
            string localizedNotes = StormUpdateService.SelectLocalizedReleaseNotes(res.Changelog, LocalizationService.CurrentLanguage);
            _bodyHost.Children.Add(new ScrollViewer
            {
                MaxHeight = 280,
                Content = new TextBlock { Text = string.IsNullOrWhiteSpace(localizedNotes) ? LocalizationService.T("UpdatePkgReady") : localizedNotes, FontSize = 12, Foreground = StormThemeBrushes.SecondaryText, TextWrapping = TextWrapping.Wrap }
            });

            var progBar = new ProgressBar { Minimum = 0, Maximum = 100, IsVisible = false, Height = 8 };
            var statusLbl = new TextBlock { FontSize = 11, Foreground = StormThemeBrushes.SecondaryText, IsVisible = false };
            _bodyHost.Children.Add(progBar);
            _bodyHost.Children.Add(statusLbl);

            var dlBtn = new AuroraVolumetricButton { Height = 36, Padding = new Thickness(16, 0) };
            dlBtn.Content = new TextBlock { Text = LocalizationService.T("UpdateDownload"), FontWeight = FontWeight.Bold, VerticalAlignment = VerticalAlignment.Center };
            dlBtn.Click += async (_, _) =>
            {
                if (_isDownloading) return;
                _isDownloading = true;
                _cts = new CancellationTokenSource();
                progBar.IsVisible = true;
                statusLbl.IsVisible = true;
                string dest = Path.Combine(Path.GetTempPath(), string.IsNullOrWhiteSpace(res.AssetName) ? $"STORM_SATURN_{latestClean}_Setup.exe" : res.AssetName);
                var prog = new Progress<StormUpdateProgress>(p =>
                {
                    Avalonia.Threading.Dispatcher.UIThread.Post(() =>
                    {
                        if (p.TotalBytes > 0) progBar.Value = Math.Clamp(100.0 * p.DownloadedBytes / p.TotalBytes, 0, 100);
                        statusLbl.Text = $"{p.DownloadedBytes / (1024.0 * 1024.0):0.0} MB | {p.SpeedMbPerSec:0.1} MB/s";
                    });
                });
                bool ok = await StormSaturnUiState.Instance.UpdateService.DownloadAndVerifyAsync(res.DownloadUrl, dest, res.ExpectedSha256, prog, _cts.Token);
                _isDownloading = false;
                if (ok && dest.EndsWith(".exe", StringComparison.OrdinalIgnoreCase))
                {
                    try { Process.Start(new ProcessStartInfo(dest) { UseShellExecute = true }); } catch { }
                }
            };
            _bodyHost.Children.Add(dlBtn);
        }

        var btnRow = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, HorizontalAlignment = HorizontalAlignment.Right };
        if (mode == UpdateModalMode.Error && _onRetry != null)
        {
            var retryBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(12, 0) };
            retryBtn.Content = new TextBlock { Text = LocalizationService.T("ActionRetry"), VerticalAlignment = VerticalAlignment.Center };
            retryBtn.Click += (_, _) => _onRetry();
            btnRow.Children.Add(retryBtn);
        }
        var closeBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(14, 0) };
        closeBtn.Content = new TextBlock { Text = LocalizationService.T("ActionClose"), VerticalAlignment = VerticalAlignment.Center };
        closeBtn.Click += (_, _) => RequestSafeClose();
        btnRow.Children.Add(closeBtn);
        _bodyHost.Children.Add(btnRow);
    }
}
