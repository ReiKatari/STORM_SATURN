// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Mozilla Public License, Version 2.0 (MPL-2.0).

using Avalonia;
using Avalonia.Controls;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Threading;
using Storm.AuroraFluid.Kit.Controls;
using StormSaturn.Core.Localization;
using StormSaturn.Core.Subsystems;
using StormSaturn.UI.Common;

namespace StormSaturn.UI.Views.Sections;

/// <summary>
/// STORM GAMES WORLD Sega Saturn Store & Russian Translations catalog (platformId = 246).
/// </summary>
public sealed class SgwStoreView : Grid
{
    private readonly TextBlock _headerTitle = new() { FontSize = 17, FontWeight = FontWeight.Black, Foreground = StormThemeBrushes.Accent };
    private readonly TextBox _searchBox = new() { Width = 280 };
    private readonly ComboBox _filterBox = new() { Width = 230 };
    private readonly TextBlock _refreshBtnLabel = new() { FontWeight = FontWeight.SemiBold, VerticalAlignment = VerticalAlignment.Center };
    private readonly TextBlock _statusText = new() { FontSize = 11.5, Foreground = StormThemeBrushes.SecondaryText };
    private readonly StackPanel _listPanel = new() { Spacing = 8 };
    private bool _loadedOnce;
    private bool _suppressFilterEvents;

    public SgwStoreView()
    {
        Margin = new Thickness(16, 8, 16, 12);
        RowDefinitions = new RowDefinitions("Auto,*");

        _searchBox.TextChanged += (_, _) => RenderList();
        _filterBox.SelectionChanged += (_, _) => { if (!_suppressFilterEvents) RenderList(); };

        var refreshBtn = new AuroraVolumetricButton { Height = 34, Padding = new Thickness(14, 0), Content = _refreshBtnLabel };
        refreshBtn.Click += async (_, _) => await LoadAsync(force: true);

        var topCard = new AuroraGlassCard
        {
            Padding = new Thickness(14),
            Margin = new Thickness(0, 0, 0, 10),
            Content = new StackPanel
            {
                Spacing = 8,
                Children =
                {
                    _headerTitle,
                    new WrapPanel { Orientation = Orientation.Horizontal, ItemSpacing = 10, LineSpacing = 6, Children = { _searchBox, _filterBox, refreshBtn } },
                    _statusText
                }
            }
        };
        Children.Add(topCard);

        var scroll = new ScrollViewer { Content = _listPanel, Padding = new Thickness(0, 0, 10, 14) };
        Children.Add(scroll);
        Grid.SetRow(scroll, 1);

        LocalizationService.LanguageChanged += _ => Dispatcher.UIThread.Post(ApplyLocalization);
        StormThemeBrushes.BindTheme(this, () =>
        {
            _headerTitle.Foreground = StormThemeBrushes.Accent;
            _statusText.Foreground = StormThemeBrushes.SecondaryText;
            RenderList();
        });

        ApplyLocalization();
    }

    private void ApplyLocalization()
    {
        _headerTitle.Text = LocalizationService.T("SgwStoreTitle");
        _searchBox.PlaceholderText = LocalizationService.T("SgwSearchPlaceholder");
        _refreshBtnLabel.Text = LocalizationService.T("SgwRefreshBtn");

        int prevIdx = Math.Max(0, _filterBox.SelectedIndex);
        _suppressFilterEvents = true;
        _filterBox.Items.Clear();
        _filterBox.Items.Add(LocalizationService.T("SgwFilterAll"));
        _filterBox.Items.Add(LocalizationService.T("SgwFilterRus"));
        _filterBox.Items.Add(LocalizationService.T("SgwFilterUpdates"));
        _filterBox.SelectedIndex = Math.Clamp(prevIdx, 0, 2);
        _suppressFilterEvents = false;

        RenderList();
    }

    public async Task EnsureLoadedAsync()
    {
        if (!_loadedOnce) await LoadAsync(force: false);
        else RenderList();
    }

    public void RefreshList() => RenderList();

    private async Task LoadAsync(bool force)
    {
        _loadedOnce = true;
        _statusText.Text = LocalizationService.T("SgwSyncing");
        await StormSaturnUiState.Instance.RefreshStoreAndUpdatesAsync(force);
        Dispatcher.UIThread.Post(RenderList);
    }

    private void RenderList()
    {
        var items = StormSaturnUiState.Instance.StoreGames;
        var lib = StormSaturnUiState.Instance.Library.AllGames;
        var updates = StormSaturnUiState.Instance.AvailableGameUpdates;

        string q = _searchBox.Text?.Trim() ?? string.Empty;
        int f = _filterBox.SelectedIndex;

        var filtered = items.Where(item =>
        {
            if (!string.IsNullOrEmpty(q) &&
                !item.Title.Contains(q, StringComparison.OrdinalIgnoreCase) &&
                !item.OriginalTitle.Contains(q, StringComparison.OrdinalIgnoreCase))
                return false;
            if (f == 1 && !item.IsRussianTranslation) return false;
            if (f == 2 && !updates.Values.Any(u => u.RemoteGame.GameId == item.GameId)) return false;
            return true;
        }).ToList();

        _statusText.Text = LocalizationService.F("SgwCountSummary", filtered.Count, updates.Count);
        _listPanel.Children.Clear();

        if (filtered.Count == 0)
        {
            _listPanel.Children.Add(new TextBlock
            {
                Text = LocalizationService.T("SgwNoMatches"),
                FontSize = 12.5,
                Foreground = StormThemeBrushes.SecondaryText,
                Margin = new Thickness(6)
            });
            return;
        }

        foreach (var item in filtered.Take(80))
        {
            var upd = updates.Values.FirstOrDefault(u => u.RemoteGame.GameId == item.GameId);
            bool installed = StormSaturnUiState.Instance.StoreService.IsCatalogGameInstalled(item, lib);

            var actionLbl = new TextBlock
            {
                Text = upd != null
                    ? LocalizationService.T("SgwBtnUpdate")
                    : (installed ? LocalizationService.T("SgwBtnReinstall") : LocalizationService.T("SgwBtnDownload")),
                FontSize = 11.5,
                FontWeight = FontWeight.Bold,
                VerticalAlignment = VerticalAlignment.Center
            };
            var actionBtn = new AuroraVolumetricButton { Height = 32, Padding = new Thickness(14, 0), Content = actionLbl };
            var progressLbl = new TextBlock { FontSize = 10.5, Foreground = StormThemeBrushes.Accent, VerticalAlignment = VerticalAlignment.Center };

            actionBtn.Click += async (_, _) =>
            {
                actionBtn.IsEnabled = false;
                var prog = new Progress<SgwDownloadProgress>(p =>
                {
                    Dispatcher.UIThread.Post(() =>
                    {
                        string pct = p.TotalBytes > 0 ? $"{100.0 * p.DownloadedBytes / p.TotalBytes:0}%" : "...";
                        progressLbl.Text = $"{pct} | {p.SpeedMbPerSec:0.1} {LocalizationService.T("SgwSpeedUnit")}";
                    });
                });
                var res = await StormSaturnUiState.Instance.DownloadStoreGameAsync(item, upd?.LocalGame, prog);
                Dispatcher.UIThread.Post(() =>
                {
                    actionBtn.IsEnabled = true;
                    progressLbl.Text = res.Success ? LocalizationService.T("SgwStatusInstalled") : (res.ErrorMessage ?? LocalizationService.T("SgwStatusFailed"));
                });
            };

            string authorBadge = item.IsRussianTranslation
                ? LocalizationService.F("SgwRusAuthorFmt", string.IsNullOrWhiteSpace(item.TranslationAuthor) ? "STORM TEAM" : item.TranslationAuthor)
                : LocalizationService.T("SgwOriginalRelease");

            var metaParts = new List<string> { authorBadge };
            if (!string.IsNullOrWhiteSpace(item.CleanVersion)) metaParts.Add(item.CleanVersion);
            string formattedSize = LocalizationService.FormatFileSize(item.FileSizeBytes, item.SizeText);
            if (!string.IsNullOrWhiteSpace(formattedSize)) metaParts.Add(formattedSize);
            string metaLine = string.Join(" | ", metaParts);

            var badgesWrap = new WrapPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 2, 0, 2) };
            badgesWrap.Children.Add(MakeBadge("SATURN", "#3B82F6"));
            if (item.IsRussianTranslation) badgesWrap.Children.Add(MakeBadge("RUS", "#10B981"));
            if (item.HasRetroAchievements) badgesWrap.Children.Add(MakeBadge("RA", "#EAB308"));
            if (upd != null) badgesWrap.Children.Add(MakeBadge(LocalizationService.T("SgwBadgeUpdate"), "#F59E0B"));
            else if (installed) badgesWrap.Children.Add(MakeBadge(LocalizationService.T("SgwBadgeInstalled"), "#059669"));

            var row = new Grid { ColumnDefinitions = new ColumnDefinitions("*,Auto,Auto"), ColumnSpacing = 12 };
            row.Children.Add(new StackPanel
            {
                Spacing = 3,
                Children =
                {
                    new TextBlock { Text = item.Title, FontSize = 13.5, FontWeight = FontWeight.Bold, Foreground = StormThemeBrushes.PrimaryText, TextWrapping = TextWrapping.Wrap },
                    badgesWrap,
                    new TextBlock { Text = metaLine, FontSize = 11, Foreground = StormThemeBrushes.SecondaryText }
                }
            });
            row.Children.Add(progressLbl);
            Grid.SetColumn(progressLbl, 1);
            row.Children.Add(actionBtn);
            Grid.SetColumn(actionBtn, 2);

            _listPanel.Children.Add(new Border
            {
                Padding = new Thickness(14, 10),
                CornerRadius = new CornerRadius(10),
                Background = StormThemeBrushes.RowSurface,
                BorderBrush = StormThemeBrushes.SubtleBorder,
                BorderThickness = new Thickness(1),
                Child = row
            });
        }
    }

    private static Border MakeBadge(string text, string hex) => new()
    {
        Margin = new Thickness(0, 0, 5, 2),
        Padding = new Thickness(6, 2),
        CornerRadius = new CornerRadius(5),
        Background = new SolidColorBrush(Color.Parse(hex)),
        Child = new TextBlock { Text = text, FontSize = 9, FontWeight = FontWeight.Black, Foreground = Brushes.White }
    };
}
