// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using StormSaturn.Core.Localization;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Sections;

public sealed class PlayerStatsView : Grid
{
    private readonly StackPanel _body = new() { Spacing = 10 };
    private readonly TextBlock[] _tabLabels = new TextBlock[3];
    private int _tab;

    public PlayerStatsView()
    {
        Margin = new Thickness(16, 10);
        RowDefinitions = new RowDefinitions("Auto,*");
        var header = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, Margin = new Thickness(0, 0, 0, 10) };
        string[] keys = ["StatsTabOverview", "StatsTabAnalytics", "StatsTabByGame"];
        for (int i = 0; i < keys.Length; i++)
        {
            int idx = i;
            var btn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(14, 0) };
            var lbl = new TextBlock { Text = LocalizationService.T(keys[i]), FontSize = 12, FontWeight = FontWeight.SemiBold, Foreground = Brushes.White, VerticalAlignment = VerticalAlignment.Center };
            _tabLabels[i] = lbl;
            btn.Content = lbl;
            btn.Click += (_, _) => { _tab = idx; Refresh(); };
            header.Children.Add(btn);
        }
        Children.Add(header);
        var scroll = new ScrollViewer { Content = _body };
        Grid.SetRow(scroll, 1);
        Children.Add(scroll);

        StormSaturnUiState.Instance.Library.LibraryChanged += () => Dispatcher.UIThread.Post(Refresh);
        LocalizationService.LanguageChanged += _ => Dispatcher.UIThread.Post(() =>
        {
            _tabLabels[0].Text = LocalizationService.T("StatsTabOverview");
            _tabLabels[1].Text = LocalizationService.T("StatsTabAnalytics");
            _tabLabels[2].Text = LocalizationService.T("StatsTabByGame");
            Refresh();
        });
        StormThemeBrushes.BindTheme(this, Refresh);
        Refresh();
    }

    public void Refresh()
    {
        _body.Children.Clear();
        var games = StormSaturnUiState.Instance.Library.AllGames;
        long totalSec = games.Sum(g => g.PlayTimeSeconds);
        int played = games.Count(g => g.PlayTimeSeconds > 0);
        int favs = games.Count(g => g.IsFavorite);
        if (_tab == 0)
        {
            var card = new AuroraGlassCard { Padding = new Thickness(16) };
            card.Content = new TextBlock
            {
                Text = LocalizationService.F("StatsSummaryFmt", games.Count, played, favs, totalSec / 3600, (totalSec % 3600) / 60),
                FontSize = 13,
                Foreground = StormThemeBrushes.BodyText,
                TextWrapping = TextWrapping.Wrap
            };
            _body.Children.Add(card);
        }
        else if (_tab == 1)
        {
            foreach (var grp in games.GroupBy(g => g.PlatformBadgeText))
            {
                long pSec = grp.Sum(g => g.PlayTimeSeconds);
                _body.Children.Add(new Border
                {
                    Padding = new Thickness(12, 8),
                    CornerRadius = new CornerRadius(10),
                    Background = StormThemeBrushes.RowSurface,
                    BorderBrush = StormThemeBrushes.SubtleBorder,
                    BorderThickness = new Thickness(1),
                    Child = new TextBlock
                    {
                        Text = LocalizationService.F("StatsPlatformRowFmt", grp.Key, grp.Count(), pSec / 60),
                        FontSize = 12.5,
                        Foreground = StormThemeBrushes.BodyText
                    }
                });
            }
        }
        else
        {
            foreach (var g in games.OrderByDescending(x => x.PlayTimeSeconds).Take(25))
            {
                _body.Children.Add(new Border
                {
                    Padding = new Thickness(12, 8),
                    CornerRadius = new CornerRadius(10),
                    Background = StormThemeBrushes.RowSurface,
                    BorderBrush = StormThemeBrushes.SubtleBorder,
                    BorderThickness = new Thickness(1),
                    Child = new TextBlock
                    {
                        Text = $"{g.GetDisplayTitle()} - {g.GetFormattedPlayTime()}",
                        FontSize = 12,
                        Foreground = StormThemeBrushes.BodyText
                    }
                });
            }
        }
    }
}
